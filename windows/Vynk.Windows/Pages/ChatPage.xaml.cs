using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Vynk.Windows.ViewModels;
using Windows.ApplicationModel.Core;
using Windows.Data.Json;
using Windows.Media.Core;
using Windows.Storage;
using Windows.Storage.Pickers;
using Windows.Storage.Streams;
using Windows.System;
using Windows.UI.Core;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Input;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Media.Imaging;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>
    /// One conversation: text, photo and voice messages, receipts, typing, load older messages.
    /// Everything is in memory; messages are sent directly and retried by tapping a failed bubble.
    /// </summary>
    public sealed partial class ChatPage : Page, IBackHandler
    {
        private string _convId;
        private string _myId;
        private string _peerId;
        private bool _isGroup;
        private bool _subscribed;
        private bool _firstScrollDone;

        private readonly ObservableCollection<MessageVM> _items = new ObservableCollection<MessageVM>();
        private readonly List<MessageVM> _local = new List<MessageVM>();
        private readonly Dictionary<string, MessageVM> _byId = new Dictionary<string, MessageVM>();

        // receipts
        private int _lastAckCount = -1;

        // older messages
        private bool _loadingOlder;
        private bool _noMoreOlder;

        // typing
        private DateTimeOffset _lastTypingSent = DateTimeOffset.MinValue;
        private bool _typingActive;
        private string _typingLine = "";
        private DispatcherTimer _typingIdle;

        // recording
        private VoiceRecorder _recorder;
        private Stopwatch _recordWatch;
        private bool _recording;
        private bool _startingRecord;
        private DispatcherTimer _recordTimer;

        // photo picker
        private bool _pickingPhoto;

        // voice playback
        private MessageVM _playingVm;
        private DispatcherTimer _voiceTimer;

        // photo overlay
        private MessageVM _overlayVm;

        public ChatPage()
        {
            InitializeComponent();
            VoicePlayer.AutoPlay = false;
            _voiceTimer = new DispatcherTimer();
            _voiceTimer.Interval = TimeSpan.FromMilliseconds(250);
            _voiceTimer.Tick += VoiceTimer_Tick;
            MessagesList.ItemsSource = _items;
            Loaded += (s, e) =>
            {
                if (_firstScrollDone) return;
                _firstScrollDone = true;
                ScrollToBottom();
            };
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            _convId = e.Parameter as string;
            _myId = CurrentUserId();
            if (!string.IsNullOrEmpty(_convId) && !_subscribed)
            {
                _subscribed = true;
                SyncService.Synced += OnSynced;
            }
            RefreshAll(true);
        }

        protected override void OnNavigatedFrom(NavigationEventArgs e)
        {
            if (_subscribed)
            {
                _subscribed = false;
                SyncService.Synced -= OnSynced;
            }
            _voiceTimer.Stop();
            StopVoiceInternal();
            CancelRecording();
            StopTyping();
            ClearImageOverlay();
            base.OnNavigatedFrom(e);
        }

        public bool OnBackPressed()
        {
            if (ImageOverlay.Visibility == Visibility.Visible)
            {
                ClearImageOverlay();
                return true;
            }
            if (_recording)
            {
                CancelRecording();
                return true;
            }
            return false;
        }

        private static string CurrentUserId()
        {
            Profile me = SyncService.OwnProfile;
            if (me != null && !string.IsNullOrEmpty(me.Id)) return me.Id;
            return AppState.Session != null ? AppState.Session.UserId : null;
        }

        private void OnSynced(object sender, EventArgs e)
        {
            RefreshAll(false);
        }

        // ------------------------------------------------------------------
        // Refresh and merge
        // ------------------------------------------------------------------

        private void RefreshAll(bool scrollToEnd)
        {
            if (string.IsNullOrEmpty(_convId)) return;
            if (string.IsNullOrEmpty(_myId)) _myId = CurrentUserId();
            // Header first: it sets _isGroup, which decides if sender names are shown.
            UpdateHeader();
            MergeServerMessages(scrollToEnd);
            UpdateTypingLine();
            UpdateOlderButton();
            AckIfNeeded();
        }

        private static bool Differs(MessageVM v, ChatMessage m)
        {
            return v.Status != "sent" || v.IsDeleted != m.IsDeleted || v.Body != m.Body ||
                   v.SenderId != m.SenderId ||
                   v.ReceiptDelivered != m.ReceiptDelivered || v.ReceiptRead != m.ReceiptRead ||
                   v.CreatedAt != m.CreatedAt || v.MediaDurationMs != m.MediaDurationMs ||
                   v.Kind != m.Kind || v.MediaPath != m.MediaPath;
        }

        private void MergeServerMessages(bool scrollToEnd)
        {
            List<ChatMessage> server = SyncService.GetMessages(_convId);
            bool nearBottom = IsNearBottom();
            bool inserted = false;
            foreach (ChatMessage m in server)
            {
                MessageVM vm;
                if (_byId.TryGetValue(m.Id, out vm))
                {
                    if (Differs(vm, m)) vm.ApplyServer(m, _myId);
                }
                else
                {
                    MessageVM pending = null;
                    if (!string.IsNullOrEmpty(m.ClientUuid))
                    {
                        foreach (MessageVM p in _local)
                        {
                            if (p.Id == null && p.ClientUuid == m.ClientUuid)
                            {
                                pending = p;
                                break;
                            }
                        }
                    }
                    if (pending != null)
                    {
                        pending.ApplyServer(m, _myId);
                        pending.SenderName = SenderNameFor(pending);
                        _byId[m.Id] = pending;
                        _local.Remove(pending);
                        EnsureImage(pending);
                    }
                    else
                    {
                        vm = MessageVM.FromServer(m, m.SenderId == _myId);
                        vm.SenderName = SenderNameFor(vm);
                        InsertSorted(vm, m.CreatedAt);
                        _byId[m.Id] = vm;
                        EnsureImage(vm);
                        inserted = true;
                    }
                }
            }
            foreach (MessageVM v in _items)
            {
                string name = SenderNameFor(v);
                if (name != v.SenderName) v.SenderName = name;
            }
            // Scroll for a new message only when the view is near the bottom, or when asked.
            // Loading older messages must not jump back to the end.
            if (scrollToEnd || (inserted && !_loadingOlder && nearBottom)) ScrollToBottom();
        }

        private void InsertSorted(MessageVM vm, DateTimeOffset createdAt)
        {
            int index = _items.Count;
            for (int i = 0; i < _items.Count; i++)
            {
                if (_items[i].CreatedAt > createdAt)
                {
                    index = i;
                    break;
                }
            }
            _items.Insert(index, vm);
        }

        private void ScrollToBottom()
        {
            var ignore = Dispatcher.RunAsync(CoreDispatcherPriority.Low, () =>
            {
                try
                {
                    if (_items.Count > 0) MessagesList.ScrollIntoView(_items[_items.Count - 1]);
                }
                catch
                {
                }
            });
        }

        private static T FindChild<T>(DependencyObject parent) where T : DependencyObject
        {
            if (parent == null) return null;
            int count = VisualTreeHelper.GetChildrenCount(parent);
            for (int i = 0; i < count; i++)
            {
                DependencyObject child = VisualTreeHelper.GetChild(parent, i);
                T match = child as T;
                if (match != null) return match;
                T deeper = FindChild<T>(child);
                if (deeper != null) return deeper;
            }
            return null;
        }

        private bool IsNearBottom()
        {
            try
            {
                ScrollViewer sv = FindChild<ScrollViewer>(MessagesList);
                if (sv == null || sv.ScrollableHeight <= 0) return true;
                return sv.ScrollableHeight - sv.VerticalOffset < 120;
            }
            catch
            {
                return true;
            }
        }

        private string SenderNameFor(MessageVM vm)
        {
            if (vm == null || vm.IsSelf || vm.IsSystem || !_isGroup) return "";
            Profile p = SyncService.GetProfile(vm.SenderId);
            return p != null ? p.Name : (string.IsNullOrEmpty(vm.SenderId) ? "" : "Vynk user");
        }

        private void UpdateHeader()
        {
            Conversation c = SyncService.GetConversation(_convId);
            if (c == null)
            {
                _isGroup = false;
                _peerId = null;
                TitleText.Text = "Chat";
                PresenceText.Text = "";
                HeaderAvatar.DisplayName = "V";
                HeaderAvatar.AvatarPath = null;
                HeaderAvatar.ShowOnline = false;
                HeaderAvatar.IsOnline = false;
                return;
            }
            _isGroup = c.IsGroup;
            if (_isGroup)
            {
                _peerId = null;
                string name = string.IsNullOrEmpty(c.Name) ? "Group" : c.Name;
                TitleText.Text = name;
                PresenceText.Text = c.MembersCount > 0 ? c.MembersCount + " members" : "";
                HeaderAvatar.DisplayName = name;
                HeaderAvatar.AvatarPath = c.AvatarUrl;
                HeaderAvatar.ShowOnline = false;
                HeaderAvatar.IsOnline = false;
            }
            else
            {
                _peerId = c.PeerId;
                Profile peer = SyncService.GetProfile(c.PeerId);
                if (peer != null)
                {
                    TitleText.Text = peer.Name;
                    HeaderAvatar.DisplayName = peer.Name;
                    HeaderAvatar.AvatarPath = peer.AvatarUrl;
                    HeaderAvatar.ShowOnline = true;
                    HeaderAvatar.IsOnline = peer.IsOnline == true;
                }
                else
                {
                    TitleText.Text = "Chat";
                    HeaderAvatar.DisplayName = "V";
                    HeaderAvatar.AvatarPath = null;
                    HeaderAvatar.ShowOnline = false;
                    HeaderAvatar.IsOnline = false;
                }
                UpdatePresence();
            }
        }

        private void UpdatePresence()
        {
            if (_isGroup) return;
            List<string> typing = string.IsNullOrEmpty(_myId) ? new List<string>() : SyncService.GetTypingUsers(_convId, _myId);
            if (typing.Count > 0)
            {
                PresenceText.Text = "typing...";
                return;
            }
            Profile peer = !string.IsNullOrEmpty(_peerId) ? SyncService.GetProfile(_peerId) : null;
            if (peer == null)
            {
                PresenceText.Text = "";
            }
            else
            {
                PresenceText.Text = peer.IsOnline == true ? "online" : Format.LastSeen(peer);
            }
        }

        private void UpdateTypingLine()
        {
            string line = "";
            if (!string.IsNullOrEmpty(_myId) && !string.IsNullOrEmpty(_convId))
            {
                List<string> users = SyncService.GetTypingUsers(_convId, _myId);
                if (users.Count > 0)
                {
                    List<string> names = new List<string>();
                    foreach (string uid in users)
                    {
                        Profile p = SyncService.GetProfile(uid);
                        names.Add(p != null ? p.Name : "Someone");
                    }
                    line = string.Join(", ", names) + (names.Count == 1 ? " is typing..." : " are typing...");
                }
            }
            _typingLine = line;
            TypingText.Text = line;
            TypingText.Visibility = (!_recording && line.Length > 0) ? Visibility.Visible : Visibility.Collapsed;
            UpdatePresence();
        }

        private void UpdateOlderButton()
        {
            bool hasServer = false;
            foreach (MessageVM v in _items)
            {
                if (!string.IsNullOrEmpty(v.Id)) { hasServer = true; break; }
            }
            OlderButton.Visibility = (hasServer && !_noMoreOlder) ? Visibility.Visible : Visibility.Collapsed;
        }

        // ------------------------------------------------------------------
        // Receipts
        // ------------------------------------------------------------------

        private void AckIfNeeded()
        {
            int count = SyncService.GetMessages(_convId).Count;
            Conversation conv = SyncService.GetConversation(_convId);
            bool hasUnread = conv != null && (conv.UnreadCount > 0 || conv.MarkedUnread);
            if (count == _lastAckCount && !hasUnread) return;
            _lastAckCount = count;
            SyncService.ClearUnreadLocal(_convId);
            var ignore = AckAsync();
        }

        private async Task AckAsync()
        {
            if (string.IsNullOrEmpty(_convId)) return;
            try
            {
                await VynkService.AckConversationAsync(_convId, true);
                SyncService.RequestSync();
            }
            catch
            {
            }
        }

        // ------------------------------------------------------------------
        // Header / navigation
        // ------------------------------------------------------------------

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private void Header_Click(object sender, RoutedEventArgs e)
        {
            if (!_isGroup && !string.IsNullOrEmpty(_peerId)) Nav.Go(typeof(ProfilePage), _peerId);
        }

        private void Retry_Tapped(object sender, TappedRoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            MessageVM vm = el != null ? el.Tag as MessageVM : null;
            if (vm == null || vm.Status != "failed") return;
            vm.MarkPending();
            var ignore = DeliverAsync(vm);
        }

        // ------------------------------------------------------------------
        // Sending text, photos and voice notes
        // ------------------------------------------------------------------

        private void Input_TextChanged(object sender, TextChangedEventArgs e)
        {
            UpdateComposerState();
            if (_recording) return;
            string text = (InputBox.Text ?? "").Trim();
            if (text.Length > 0) TouchTyping();
            else StopTyping();
        }

        private void Input_GotFocus(object sender, RoutedEventArgs e)
        {
            // Keep the newest messages in view when the keyboard opens.
            ScrollToBottom();
        }

        private async void Input_KeyDown(object sender, KeyRoutedEventArgs e)
        {
            if (e.Key == VirtualKey.Enter)
            {
                e.Handled = true;
                await SendTextAsync();
            }
        }

        private async void Send_Click(object sender, RoutedEventArgs e)
        {
            await SendTextAsync();
        }

        /// <summary>New bubble that belongs to me from the first moment, so it shows on the right side.</summary>
        private MessageVM NewLocalMessage(string kind)
        {
            MessageVM vm = new MessageVM();
            vm.ClientUuid = Guid.NewGuid().ToString();
            vm.ConversationId = _convId;
            vm.SenderId = _myId;
            vm.Kind = kind;
            vm.Status = "pending";
            vm.CreatedAt = DateTimeOffset.UtcNow;
            vm.SetSelf(vm.SenderId == _myId);
            vm.SenderName = SenderNameFor(vm);
            return vm;
        }

        private async Task SendTextAsync()
        {
            if (_recording || string.IsNullOrEmpty(_convId) || string.IsNullOrEmpty(_myId)) return;
            string text = (InputBox.Text ?? "").Trim();
            if (text.Length == 0) return;
            InputBox.Text = "";
            StopTyping();
            MessageVM vm = NewLocalMessage("text");
            vm.Body = text;
            _local.Add(vm);
            InsertSorted(vm, vm.CreatedAt);
            ScrollToBottom();
            await DeliverAsync(vm);
        }

        private async Task DeliverAsync(MessageVM vm)
        {
            try
            {
                string mediaPath = vm.MediaPath;
                string mediaMime = vm.MediaMime;
                string mediaName = vm.MediaName;
                long mediaSize = vm.MediaSize;
                if (vm.Kind != "text")
                {
                    if (vm.PendingBytes == null || vm.PendingBytes.Length == 0) throw new VynkException("Attachment is missing.");
                    string name = Format.SanitizeFileName(string.IsNullOrEmpty(vm.PendingFileName) ? ("media_" + vm.ClientUuid) : vm.PendingFileName);
                    mediaPath = _convId + "/" + vm.ClientUuid + "/" + name;
                    mediaMime = string.IsNullOrEmpty(vm.PendingMime) ? "application/octet-stream" : vm.PendingMime;
                    mediaName = name;
                    await VynkService.UploadMediaAsync(mediaPath, vm.PendingBytes, mediaMime);
                    mediaSize = vm.PendingBytes.Length;
                }

                JsonObject row = new JsonObject();
                row["conversation_id"] = JsonValue.CreateStringValue(_convId);
                row["sender_id"] = JsonValue.CreateStringValue(_myId);
                row["client_uuid"] = JsonValue.CreateStringValue(vm.ClientUuid);
                row["kind"] = JsonValue.CreateStringValue(vm.Kind);
                if (!string.IsNullOrEmpty(vm.Body)) row["body"] = JsonValue.CreateStringValue(vm.Body);
                if (vm.Kind != "text")
                {
                    row["media_path"] = JsonValue.CreateStringValue(mediaPath);
                    row["media_mime"] = JsonValue.CreateStringValue(mediaMime);
                    row["media_size"] = JsonValue.CreateNumberValue(mediaSize);
                    row["media_name"] = JsonValue.CreateStringValue(mediaName);
                    if (vm.PendingDurationMs > 0) row["media_duration_ms"] = JsonValue.CreateNumberValue(vm.PendingDurationMs);
                }

                JsonObject saved = await VynkService.InsertMessageAsync(row);
                ChatMessage m = ChatMessage.FromJson(saved);
                if (m == null) throw new VynkException("Message was not saved.");
                vm.MediaPath = mediaPath;
                vm.MediaMime = mediaMime;
                vm.MediaName = mediaName;
                vm.MediaSize = mediaSize;
                vm.MediaDurationMs = vm.PendingDurationMs;
                vm.ApplyServer(m, _myId);
                vm.SenderName = SenderNameFor(vm);
                _local.Remove(vm);
                if (!_byId.ContainsKey(m.Id)) _byId[m.Id] = vm;
                SyncService.UpsertMessage(m);
                SyncService.RequestSync();
                if (vm.IsImage) EnsureImage(vm);
            }
            catch (VynkException)
            {
                vm.MarkFailed();
            }
            catch
            {
                vm.MarkFailed();
            }
        }

        // ------------------------------------------------------------------
        // Photos
        // ------------------------------------------------------------------

        private async void Photo_Click(object sender, RoutedEventArgs e)
        {
            if (_recording || _pickingPhoto || string.IsNullOrEmpty(_convId) || string.IsNullOrEmpty(_myId)) return;
            _pickingPhoto = true;
            try
            {
                FileOpenPicker picker = new FileOpenPicker();
                picker.SuggestedStartLocation = PickerLocationId.PicturesLibrary;
                picker.FileTypeFilter.Add(".jpg");
                picker.FileTypeFilter.Add(".jpeg");
                picker.FileTypeFilter.Add(".png");
                picker.FileTypeFilter.Add(".gif");
                picker.FileTypeFilter.Add(".webp");
                StorageFile file = await picker.PickSingleFileAsync();
                if (file == null) return;
                IBuffer buffer = await FileIO.ReadBufferAsync(file);
                if (buffer.Length == 0)
                {
                    await Dialogs.AlertAsync("Photo problem", "That file is empty. Choose another photo.", "ok");
                    return;
                }
                if (buffer.Length > 15L * 1024L * 1024L)
                {
                    await Dialogs.AlertAsync("Photo too large", "Choose a photo smaller than 15 MB.", "ok");
                    return;
                }
                byte[] bytes = new byte[(int)buffer.Length];
                using (DataReader reader = DataReader.FromBuffer(buffer))
                {
                    reader.ReadBytes(bytes);
                }
                string ext = Path.GetExtension(file.Name ?? "").ToLowerInvariant();
                if (ext != ".jpg" && ext != ".jpeg" && ext != ".png" && ext != ".gif" && ext != ".webp") ext = ".jpg";
                string mime = ext == ".png" ? "image/png" : ext == ".gif" ? "image/gif" : ext == ".webp" ? "image/webp" : "image/jpeg";
                string name = "photo_" + DateTimeOffset.Now.ToString("yyyyMMdd_HHmmss", CultureInfo.InvariantCulture) + ext;

                MessageVM vm = NewLocalMessage("image");
                vm.PendingBytes = bytes;
                vm.PendingFileName = name;
                vm.PendingMime = mime;
                vm.MediaSize = bytes.Length;
                // Show the chosen photo right away while it uploads.
                try
                {
                    BitmapImage preview = new BitmapImage();
                    preview.DecodePixelWidth = 720;
                    using (InMemoryRandomAccessStream stream = new InMemoryRandomAccessStream())
                    {
                        await stream.WriteAsync(bytes.AsBuffer());
                        stream.Seek(0);
                        await preview.SetSourceAsync(stream);
                    }
                    vm.SetImage(preview);
                }
                catch
                {
                    // The placeholder stays until the upload finishes.
                }
                _local.Add(vm);
                InsertSorted(vm, vm.CreatedAt);
                ScrollToBottom();
                await DeliverAsync(vm);
            }
            catch (Exception)
            {
                await Dialogs.AlertAsync("Photo problem", "The photo could not be read. Try another one.", "ok");
            }
            finally
            {
                _pickingPhoto = false;
            }
        }

        // ------------------------------------------------------------------
        // Image loading and full-screen viewer
        // ------------------------------------------------------------------

        private void EnsureImage(MessageVM vm)
        {
            if (vm == null || !vm.IsImage || vm.ImageSource != null || vm.ImageLoading || vm.ImageFailed) return;
            if (string.IsNullOrEmpty(vm.MediaPath)) return;
            vm.ImageLoading = true;
            vm.Refresh();
            var ignore = LoadImageAsync(vm);
        }

        private async Task LoadImageAsync(MessageVM vm)
        {
            try
            {
                BitmapImage bmp = await MediaCache.GetImageAsync("media", vm.MediaPath, 720);
                vm.SetImage(bmp);
                if (_overlayVm == vm) OverlayImage.Source = bmp;
            }
            catch
            {
                vm.SetImageFailed();
            }
        }

        private void Image_Tapped(object sender, TappedRoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            MessageVM vm = el != null ? el.Tag as MessageVM : null;
            if (vm == null || !vm.IsImage) return;
            if (vm.ImageSource == null)
            {
                if (vm.ImageFailed)
                {
                    vm.ImageFailed = false;
                    vm.ImageLoading = false;
                }
                EnsureImage(vm);
                return;
            }
            ShowImageOverlay(vm);
        }

        private void ShowImageOverlay(MessageVM vm)
        {
            _overlayVm = vm;
            OverlayImage.Source = vm.ImageSource as ImageSource;
            ImageOverlay.Visibility = Visibility.Visible;
        }

        private void ClearImageOverlay()
        {
            _overlayVm = null;
            OverlayImage.Source = null;
            if (ImageOverlay != null) ImageOverlay.Visibility = Visibility.Collapsed;
        }

        private void OverlayClose_Click(object sender, RoutedEventArgs e)
        {
            ClearImageOverlay();
        }

        private void Overlay_Tapped(object sender, TappedRoutedEventArgs e)
        {
            if (e.OriginalSource == OverlayImage) return;
            ClearImageOverlay();
        }

        // ------------------------------------------------------------------
        // Voice recording
        // ------------------------------------------------------------------

        private void UpdateComposerState()
        {
            string text = (InputBox.Text ?? "").Trim();
            bool has = text.Length > 0;
            if (_recording)
            {
                PhotoButton.Visibility = Visibility.Collapsed;
                CancelButton.Visibility = Visibility.Visible;
                SendButton.Visibility = Visibility.Collapsed;
                MicButton.Visibility = Visibility.Visible;
                MicIcon.Glyph = "\uE71A";
                InputBox.IsEnabled = false;
                RecordText.Text = "Recording... tap the stop button to send";
                RecordText.Visibility = Visibility.Visible;
            }
            else
            {
                PhotoButton.Visibility = Visibility.Visible;
                CancelButton.Visibility = Visibility.Collapsed;
                SendButton.Visibility = has ? Visibility.Visible : Visibility.Collapsed;
                MicButton.Visibility = has ? Visibility.Collapsed : Visibility.Visible;
                MicIcon.Glyph = "\uE720";
                InputBox.IsEnabled = true;
                RecordText.Visibility = Visibility.Collapsed;
            }
            TypingText.Visibility = (!_recording && _typingLine.Length > 0) ? Visibility.Visible : Visibility.Collapsed;
        }

        private async void Mic_Click(object sender, RoutedEventArgs e)
        {
            if (string.IsNullOrEmpty(_convId) || string.IsNullOrEmpty(_myId)) return;
            if (_recording)
            {
                await StopRecordingAndSendAsync();
                return;
            }
            if (_startingRecord) return;
            _startingRecord = true;
            try
            {
                await StartRecordingAsync();
            }
            finally
            {
                _startingRecord = false;
            }
        }

        private async Task StartRecordingAsync()
        {
            VoiceRecorder r = null;
            try
            {
                r = new VoiceRecorder();
                _recorder = r;
                await r.StartAsync();
                if (_recorder != r)
                {
                    // The page was left or the recording was cancelled while starting.
                    try { await r.StopAsync(); }
                    catch { }
                    return;
                }
                _recordWatch = Stopwatch.StartNew();
                _recording = true;
                UpdateComposerState();
                if (_recordTimer == null)
                {
                    _recordTimer = new DispatcherTimer();
                    _recordTimer.Interval = TimeSpan.FromMilliseconds(250);
                    _recordTimer.Tick += RecordTimer_Tick;
                }
                _recordTimer.Start();
            }
            catch
            {
                if (_recorder == r) _recorder = null;
                _recordWatch = null;
                _recording = false;
                UpdateComposerState();
                await Dialogs.AlertAsync("Microphone", "VYNK could not start the microphone. Check that the microphone is allowed for this app and not in use.", "ok");
            }
        }

        private async void RecordTimer_Tick(object sender, object e)
        {
            if (!_recording || _recordWatch == null)
            {
                if (_recordTimer != null) _recordTimer.Stop();
                return;
            }
            long ms = _recordWatch.ElapsedMilliseconds;
            RecordText.Text = "Recording " + Format.Clock(ms) + " \u00b7 tap the stop button to send";
            RecordText.Visibility = Visibility.Visible;
            if (ms >= 60000)
            {
                // One minute is the limit for a voice message.
                await StopRecordingAndSendAsync();
            }
        }

        private void CancelRecording()
        {
            if (_recordTimer != null) _recordTimer.Stop();
            if (!_recording && _recorder == null) return;
            VoiceRecorder r = _recorder;
            _recorder = null;
            _recordWatch = null;
            _recording = false;
            if (r != null)
            {
                var ignore = DiscardRecorderAsync(r);
            }
            if (InputBox != null) UpdateComposerState();
        }

        private static async Task DiscardRecorderAsync(VoiceRecorder r)
        {
            try { await r.StopAsync(); }
            catch { }
        }

        private void CancelRecord_Click(object sender, RoutedEventArgs e)
        {
            CancelRecording();
        }

        private async Task StopRecordingAndSendAsync()
        {
            VoiceRecorder r = _recorder;
            long ms = _recordWatch != null ? _recordWatch.ElapsedMilliseconds : 0;
            if (_recordTimer != null) _recordTimer.Stop();
            _recorder = null;
            _recordWatch = null;
            _recording = false;
            UpdateComposerState();
            if (r == null) return;
            byte[] bytes = null;
            try { bytes = await r.StopAsync(); }
            catch { bytes = null; }
            if (bytes == null || bytes.Length < 100)
            {
                await Dialogs.AlertAsync("Voice message", "The recording failed. Check the microphone and try again.", "ok");
                return;
            }
            if (ms < 600)
            {
                await Dialogs.AlertAsync("Too short", "Hold on a little longer, then tap stop to send.", "ok");
                return;
            }
            if (bytes.Length > 12 * 1024 * 1024)
            {
                await Dialogs.AlertAsync("Voice message too long", "Keep voice messages under one minute.", "ok");
                return;
            }
            MessageVM vm = NewLocalMessage("voice");
            vm.PendingBytes = bytes;
            vm.PendingMime = "audio/x-wav";
            vm.PendingFileName = "voice_" + DateTimeOffset.Now.ToString("yyyyMMdd_HHmmss", CultureInfo.InvariantCulture) + ".wav";
            vm.PendingDurationMs = (int)Math.Min(ms, int.MaxValue);
            vm.MediaDurationMs = vm.PendingDurationMs;
            vm.MediaSize = bytes.Length;
            _local.Add(vm);
            InsertSorted(vm, vm.CreatedAt);
            ScrollToBottom();
            await DeliverAsync(vm);
        }

        // ------------------------------------------------------------------
        // Voice playback
        // ------------------------------------------------------------------

        private async void Voice_Click(object sender, RoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            MessageVM vm = el != null ? el.Tag as MessageVM : null;
            if (vm == null || !vm.IsVoice || string.IsNullOrEmpty(vm.MediaPath)) return;
            if (_playingVm == vm)
            {
                if (VoicePlayer.CurrentState == MediaElementState.Playing) VoicePlayer.Pause();
                else VoicePlayer.Play();
                return;
            }
            StopVoiceInternal();
            _playingVm = vm;
            if (vm.VoiceDurMs <= 0) vm.VoiceDurMs = vm.MediaDurationMs;
            vm.VoicePosMs = 0;
            vm.VoicePlaying = true;
            vm.NotifyVoice();
            try
            {
                StorageFile file = await MediaCache.GetMediaFileAsync("media", vm.MediaPath);
                if (_playingVm != vm) return;
                VoicePlayer.AutoPlay = true;
                VoicePlayer.Source = MediaCache.LocalUri(file);
                _voiceTimer.Start();
            }
            catch
            {
                if (_playingVm == vm) StopVoiceInternal();
                await Dialogs.AlertAsync("Voice message", "The voice note could not be loaded. Check your connection and try again.", "ok");
            }
        }

        private void StopVoiceInternal()
        {
            if (_voiceTimer != null) _voiceTimer.Stop();
            try
            {
                VoicePlayer.AutoPlay = false;
                VoicePlayer.Stop();
                VoicePlayer.Source = null;
            }
            catch
            {
            }
            if (_playingVm != null)
            {
                _playingVm.VoicePlaying = false;
                _playingVm.VoicePosMs = 0;
                _playingVm.NotifyVoice();
                _playingVm = null;
            }
        }

        private void VoicePlayer_StateChanged(object sender, RoutedEventArgs e)
        {
            if (_playingVm == null) return;
            MediaElementState st = VoicePlayer.CurrentState;
            if (st == MediaElementState.Playing)
            {
                _playingVm.VoicePlaying = true;
                _playingVm.NotifyVoice();
            }
            else if (st == MediaElementState.Paused)
            {
                _playingVm.VoicePlaying = false;
                _playingVm.NotifyVoice();
            }
        }

        private void VoicePlayer_MediaEnded(object sender, RoutedEventArgs e)
        {
            StopVoiceInternal();
        }

        private async void VoicePlayer_MediaFailed(object sender, ExceptionRoutedEventArgs e)
        {
            bool hadOne = _playingVm != null;
            StopVoiceInternal();
            if (hadOne)
            {
                await Dialogs.AlertAsync("Voice message", "This voice note could not be played on this phone.", "ok");
            }
        }

        private void VoiceTimer_Tick(object sender, object e)
        {
            if (_playingVm == null) return;
            try
            {
                _playingVm.VoicePosMs = (long)VoicePlayer.Position.TotalMilliseconds;
                _playingVm.NotifyVoice();
            }
            catch
            {
            }
        }

        // ------------------------------------------------------------------
        // Typing status
        // ------------------------------------------------------------------

        private void TypingPing()
        {
            if (string.IsNullOrEmpty(_convId) || string.IsNullOrEmpty(_myId)) return;
            DateTimeOffset now = DateTimeOffset.UtcNow;
            if ((now - _lastTypingSent).TotalSeconds < 3 && _typingActive) return;
            _lastTypingSent = now;
            _typingActive = true;
            var ignore = VynkService.UpsertTypingAsync(_convId, _myId);
        }

        /// <summary>Sends (or refreshes) the typing state and clears it after a short pause.</summary>
        private void TouchTyping()
        {
            TypingPing();
            if (_typingIdle == null)
            {
                _typingIdle = new DispatcherTimer();
                _typingIdle.Interval = TimeSpan.FromSeconds(3.5);
                _typingIdle.Tick += (s, e) => StopTyping();
            }
            _typingIdle.Stop();
            _typingIdle.Start();
        }

        private void StopTyping()
        {
            if (_typingIdle != null) _typingIdle.Stop();
            if (!_typingActive) return;
            _typingActive = false;
            if (string.IsNullOrEmpty(_convId) || string.IsNullOrEmpty(_myId)) return;
            var ignore = VynkService.DeleteTypingAsync(_convId, _myId);
        }

        // ------------------------------------------------------------------
        // Older messages
        // ------------------------------------------------------------------

        private async void Older_Click(object sender, RoutedEventArgs e)
        {
            if (_loadingOlder || _noMoreOlder) return;
            DateTimeOffset oldest = DateTimeOffset.MaxValue;
            bool has = false;
            foreach (ChatMessage m in SyncService.GetMessages(_convId))
            {
                if (m.CreatedAt > DateTimeOffset.MinValue.AddYears(1) && m.CreatedAt < oldest)
                {
                    oldest = m.CreatedAt;
                    has = true;
                }
            }
            if (!has) return;
            _loadingOlder = true;
            OlderButton.IsEnabled = false;
            TopBusy.Visibility = Visibility.Visible;
            try
            {
                JsonArray rows = await VynkService.GetMessagesBeforeAsync(_convId, oldest);
                if (rows == null || rows.Count == 0)
                {
                    _noMoreOlder = true;
                }
                else
                {
                    SyncService.AddOlderMessages(_convId, rows);
                    MergeServerMessages(false);
                }
            }
            catch
            {
                await Dialogs.AlertAsync("Older messages", "Could not load older messages. Check your connection and try again.", "ok");
            }
            finally
            {
                _loadingOlder = false;
                OlderButton.IsEnabled = true;
                TopBusy.Visibility = Visibility.Collapsed;
                UpdateOlderButton();
            }
        }
    }
}
