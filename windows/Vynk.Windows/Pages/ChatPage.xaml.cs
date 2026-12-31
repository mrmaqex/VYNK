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
using Windows.ApplicationModel.DataTransfer;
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

        // message actions: reply, edit, delete, forward
        private MessageVM _replyTo;
        private MessageVM _editVm;
        private bool _editingInFlight;
        private string _outboxConvId;

        // Set while this page is on screen, so SyncService does not toast the chat the user is reading.
        public static string ActiveConversationId { get; private set; }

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
            ActiveConversationId = _convId;
            if (!string.IsNullOrEmpty(_convId) && !_subscribed)
            {
                _subscribed = true;
                SyncService.Synced += OnSynced;
            }
            RefreshAll(true);
            if (!string.IsNullOrEmpty(_convId))
            {
                string draft = AppState.GetDraft(_convId);
                if (draft.Length > 0) InputBox.Text = draft;
            }
            var ignore = LoadOutboxAsync();
        }

        protected override void OnNavigatedFrom(NavigationEventArgs e)
        {
            if (_subscribed)
            {
                _subscribed = false;
                SyncService.Synced -= OnSynced;
            }
            if (!string.IsNullOrEmpty(_convId) && _editVm == null) AppState.SetDraft(_convId, InputBox.Text ?? "");
            if (ActiveConversationId == _convId) ActiveConversationId = null;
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
            if (SearchPanel.Visibility == Visibility.Visible)
            {
                CloseSearch();
                return true;
            }
            if (_recording)
            {
                CancelRecording();
                return true;
            }
            if (_editVm != null)
            {
                ExitEditMode();
                return true;
            }
            if (_replyTo != null)
            {
                _replyTo = null;
                UpdateReplyBar();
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
            var ignore = SyncOutboxStatesAsync();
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
                   v.SenderId != m.SenderId || v.ReplyToId != m.ReplyToId || v.EditedAt != m.EditedAt ||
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
                        if (!string.IsNullOrEmpty(pending.ClientUuid))
                        {
                            var ignoreOutbox = Outbox.RemoveAsync(pending.ClientUuid);
                        }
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
            UpdateReplyPreviews();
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
            if (_isGroup)
            {
                if (!string.IsNullOrEmpty(_convId)) Nav.Go(typeof(GroupInfoPage), _convId);
            }
            else if (!string.IsNullOrEmpty(_peerId))
            {
                Nav.Go(typeof(ProfilePage), _peerId);
            }
        }

        // ------------------------------------------------------------------
        // In-chat search
        // ------------------------------------------------------------------

        private void Search_Click(object sender, RoutedEventArgs e)
        {
            if (SearchPanel.Visibility == Visibility.Visible) CloseSearch();
            else OpenSearch();
        }

        private void OpenSearch()
        {
            SearchPanel.Visibility = Visibility.Visible;
            SearchBox.Text = "";
            SearchResults.ItemsSource = null;
            SearchHint.Text = "Type a word to find messages in this chat.";
            try { SearchBox.Focus(FocusState.Programmatic); } catch { }
        }

        private void CloseSearch()
        {
            SearchPanel.Visibility = Visibility.Collapsed;
            SearchResults.ItemsSource = null;
        }

        private void SearchClose_Click(object sender, RoutedEventArgs e)
        {
            CloseSearch();
        }

        private void SearchBox_TextChanged(object sender, TextChangedEventArgs e)
        {
            RunSearch();
        }

        private void RunSearch()
        {
            if (string.IsNullOrEmpty(_convId)) return;
            string q = (SearchBox.Text ?? "").Trim();
            if (q.Length == 0)
            {
                SearchResults.ItemsSource = null;
                SearchHint.Text = "Type a word to find messages in this chat.";
                return;
            }
            List<ChatMessage> all = SyncService.GetMessages(_convId);
            List<SearchResultVM> results = new List<SearchResultVM>();
            for (int i = all.Count - 1; i >= 0 && results.Count < 60; i--)
            {
                ChatMessage m = all[i];
                if (m.Kind == "system") continue;
                string haystack = m.IsDeleted ? "This message was deleted" : ((m.Body ?? "") + " " + (m.MediaName ?? "") + " " + m.Kind);
                if (haystack.IndexOf(q, StringComparison.OrdinalIgnoreCase) < 0) continue;
                string author;
                if (m.SenderId == _myId) author = "You";
                else
                {
                    Profile p = SyncService.GetProfile(m.SenderId);
                    author = p != null ? p.Name : "Vynk user";
                }
                string snippet;
                if (m.IsDeleted) snippet = "This message was deleted";
                else if (!string.IsNullOrEmpty(m.Body)) snippet = m.Body;
                else if (m.Kind == "image") snippet = "Photo";
                else if (m.Kind == "video") snippet = "Video";
                else if (m.Kind == "voice" || m.Kind == "audio") snippet = "Voice message";
                else if (m.Kind == "file") snippet = "Document: " + (string.IsNullOrEmpty(m.MediaName) ? "file" : m.MediaName);
                else snippet = "";
                snippet = snippet.Replace("\r", " ").Replace("\n", " ").Trim();
                string when = m.CreatedAt > DateTimeOffset.MinValue.AddYears(1)
                    ? m.CreatedAt.ToLocalTime().ToString("dd MMM HH:mm", CultureInfo.InvariantCulture)
                    : "";
                SearchResultVM row = new SearchResultVM();
                row.Title = when.Length > 0 ? author + " \u00b7 " + when : author;
                row.Snippet = snippet;
                row.MessageId = m.Id;
                row.CreatedAt = m.CreatedAt;
                results.Add(row);
            }
            SearchResults.ItemsSource = results;
            SearchHint.Text = results.Count == 0
                ? "No messages match \u201c" + q + "\u201d. Load older messages to search further back."
                : results.Count + (results.Count == 1 ? " result" : " results") + " (newest first)";
        }

        private void SearchResults_ItemClick(object sender, ItemClickEventArgs e)
        {
            SearchResultVM row = e.ClickedItem as SearchResultVM;
            if (row == null) return;
            MessageVM vm;
            if (!string.IsNullOrEmpty(row.MessageId) && _byId.TryGetValue(row.MessageId, out vm))
            {
                CloseSearch();
                MessagesList.ScrollIntoView(vm);
            }
        }

        private async void Retry_Tapped(object sender, TappedRoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            MessageVM vm = el != null ? el.Tag as MessageVM : null;
            if (vm == null || vm.Status != "failed") return;
            vm.MarkPending();
            try { await Outbox.MarkPendingAsync(vm.ClientUuid); }
            catch { }
            await DeliverAsync(vm);
        }

        // ------------------------------------------------------------------
        // Sending text, photos and voice notes
        // ------------------------------------------------------------------

        private void Input_TextChanged(object sender, TextChangedEventArgs e)
        {
            UpdateComposerState();
            if (_recording) return;
            if (_convId != null && _editVm == null) AppState.SetDraft(_convId, InputBox.Text ?? "");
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
            MessageVM editVm = _editVm;
            if (editVm != null)
            {
                if (text.Length == 0)
                {
                    await Dialogs.AlertAsync("Edit message", "Type the new message, or close editing.", "ok");
                    return;
                }
                if (text == (editVm.Body ?? ""))
                {
                    ExitEditMode();
                    return;
                }
                await EditMessageAsync(editVm, text);
                return;
            }
            if (text.Length == 0) return;
            InputBox.Text = "";
            AppState.SetDraft(_convId, "");
            StopTyping();
            MessageVM vm = NewLocalMessage("text");
            vm.Body = text;
            ApplyReplyTarget(vm);
            _local.Add(vm);
            InsertSorted(vm, vm.CreatedAt);
            ScrollToBottom();
            await EnqueueAndDeliverAsync(vm, null);
        }

        // ------------------------------------------------------------------
        // Outbox, delivery and message actions (reply, edit, delete, forward)
        // ------------------------------------------------------------------

        private static OutboxEntry EntryFor(MessageVM vm)
        {
            OutboxEntry e = new OutboxEntry();
            e.ClientUuid = vm.ClientUuid;
            e.ConversationId = vm.ConversationId;
            e.SenderId = vm.SenderId;
            e.Kind = vm.Kind;
            e.Body = vm.Body;
            e.ReplyToId = vm.ReplyToId;
            e.CreatedAt = vm.CreatedAt;
            e.PendingFileName = vm.PendingFileName;
            e.PendingMime = vm.PendingMime;
            e.PendingDurationMs = vm.PendingDurationMs;
            return e;
        }

        private MessageVM VmFor(OutboxEntry e)
        {
            MessageVM vm = new MessageVM();
            vm.ClientUuid = e.ClientUuid;
            vm.ConversationId = e.ConversationId;
            vm.SenderId = e.SenderId;
            vm.Kind = string.IsNullOrEmpty(e.Kind) ? "text" : e.Kind;
            vm.Body = e.Body;
            vm.ReplyToId = e.ReplyToId;
            vm.CreatedAt = e.CreatedAt > DateTimeOffset.MinValue.AddYears(1) ? e.CreatedAt : DateTimeOffset.UtcNow;
            vm.Status = e.Failed ? "failed" : "pending";
            vm.PendingFileName = e.PendingFileName;
            vm.PendingMime = e.PendingMime;
            vm.PendingDurationMs = e.PendingDurationMs;
            if (vm.Kind == "voice" || vm.Kind == "audio") vm.MediaDurationMs = e.PendingDurationMs;
            vm.SetSelf(true);
            vm.SenderName = SenderNameFor(vm);
            return vm;
        }

        /// <summary>Shows unsent messages of this chat that were kept on disk across app restarts.</summary>
        private async Task LoadOutboxAsync()
        {
            if (string.IsNullOrEmpty(_convId) || string.IsNullOrEmpty(_myId)) return;
            if (_outboxConvId == _convId) return;
            _outboxConvId = _convId;
            List<OutboxEntry> list;
            try { list = await Outbox.GetForConversationAsync(_convId, _myId); }
            catch { return; }
            if (_convId != _outboxConvId) return;
            bool added = false;
            foreach (OutboxEntry e in list)
            {
                if (e.SenderId != _myId || e.ConversationId != _convId) continue;
                bool onScreen = false;
                foreach (MessageVM v in _items)
                {
                    if (!string.IsNullOrEmpty(v.ClientUuid) && v.ClientUuid == e.ClientUuid) { onScreen = true; break; }
                }
                if (onScreen)
                {
                    // The server already has this message: drop the stale outbox copy.
                    var ignoreRemove = Outbox.RemoveAsync(e.ClientUuid);
                    continue;
                }
                MessageVM vm = VmFor(e);
                if (vm.IsImage)
                {
                    try
                    {
                        byte[] bytes = await Outbox.GetBytesAsync(e.ClientUuid);
                        if (bytes != null && bytes.Length > 0)
                        {
                            vm.PendingBytes = bytes;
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
                    }
                    catch
                    {
                    }
                }
                _local.Add(vm);
                InsertSorted(vm, vm.CreatedAt);
                added = true;
            }
            if (added) ScrollToBottom();
        }

        /// <summary>Updates 'Sending...' and 'Not sent' bubbles from the saved outbox state.</summary>
        private async Task SyncOutboxStatesAsync()
        {
            if (string.IsNullOrEmpty(_convId) || _local.Count == 0) return;
            List<OutboxEntry> list;
            try { list = await Outbox.GetForConversationAsync(_convId, _myId); }
            catch { return; }
            if (list.Count == 0) return;
            Dictionary<string, OutboxEntry> byUuid = new Dictionary<string, OutboxEntry>();
            foreach (OutboxEntry e in list) byUuid[e.ClientUuid] = e;
            foreach (MessageVM vm in _local)
            {
                if (vm.Id != null || string.IsNullOrEmpty(vm.ClientUuid)) continue;
                OutboxEntry e;
                if (!byUuid.TryGetValue(vm.ClientUuid, out e)) continue;
                if (e.Failed && vm.Status != "failed") vm.MarkFailed();
                else if (!e.Failed && vm.Status == "failed") vm.MarkPending();
            }
        }

        private async Task EnqueueAndDeliverAsync(MessageVM vm, byte[] bytes)
        {
            try { await Outbox.AddAsync(EntryFor(vm), bytes); }
            catch { }
            await DeliverAsync(vm);
        }

        private async Task DeliverAsync(MessageVM vm)
        {
            try
            {
                byte[] bytes = vm.PendingBytes;
                if (vm.Kind != "text" && (bytes == null || bytes.Length == 0))
                {
                    bytes = await Outbox.GetBytesAsync(vm.ClientUuid);
                }
                ChatMessage m = await Outbox.SendAsync(EntryFor(vm), bytes);
                vm.ApplyServer(m, _myId);
                vm.SenderName = SenderNameFor(vm);
                ResolveReplyPreview(vm);
                _local.Remove(vm);
                if (!_byId.ContainsKey(m.Id)) _byId[m.Id] = vm;
                var ignore = Outbox.RemoveAsync(vm.ClientUuid);
                SyncService.RequestSync();
                if (vm.IsImage) EnsureImage(vm);
            }
            catch (VynkException ex)
            {
                vm.MarkFailed();
                var ignore = Outbox.MarkFailedAsync(vm.ClientUuid, ex.Message);
            }
            catch
            {
                vm.MarkFailed();
                var ignore = Outbox.MarkFailedAsync(vm.ClientUuid, "Network error. Check your connection and try again.");
            }
        }

        private string ReplyAuthorFor(MessageVM target)
        {
            if (target == null) return "";
            if (target.IsSelf) return "You";
            Profile p = SyncService.GetProfile(target.SenderId);
            if (p != null) return p.Name;
            if (!_isGroup) return string.IsNullOrEmpty(TitleText.Text) ? "Contact" : TitleText.Text;
            return "Vynk user";
        }

        private static string ReplySnippetFor(MessageVM target)
        {
            if (target == null) return "";
            if (target.IsDeleted) return "This message was deleted";
            if (!string.IsNullOrEmpty(target.Body)) return target.Body;
            if (target.Kind == "image") return "Photo";
            if (target.Kind == "voice" || target.Kind == "audio") return "Voice message " + Format.Duration(target.MediaDurationMs);
            if (target.Kind == "video") return "Video";
            if (target.Kind == "file") return "Document";
            return "";
        }

        private void ResolveReplyPreview(MessageVM v)
        {
            if (v == null || string.IsNullOrEmpty(v.ReplyToId)) return;
            MessageVM target;
            if (_byId.TryGetValue(v.ReplyToId, out target)) v.SetReply(ReplyAuthorFor(target), ReplySnippetFor(target));
            else v.SetReply("", "Replied to a message");
        }

        private void UpdateReplyPreviews()
        {
            foreach (MessageVM v in _items)
            {
                if (v.IsDeleted || string.IsNullOrEmpty(v.ReplyToId)) continue;
                ResolveReplyPreview(v);
            }
        }

        /// <summary>Copies the reply target onto a new message and closes the reply bar.</summary>
        private void ApplyReplyTarget(MessageVM vm)
        {
            MessageVM target = _replyTo;
            if (vm == null || target == null || string.IsNullOrEmpty(target.Id)) return;
            vm.ReplyToId = target.Id;
            vm.SetReply(ReplyAuthorFor(target), ReplySnippetFor(target));
            _replyTo = null;
            UpdateReplyBar();
        }

        private void UpdateReplyBar()
        {
            if (ReplyBar == null) return;
            if (_editVm != null)
            {
                ReplyTitle.Text = "edit message";
                ReplyText.Text = _editVm.Body ?? "";
                ReplyBar.Visibility = Visibility.Visible;
            }
            else if (_replyTo != null)
            {
                ReplyTitle.Text = "reply to " + ReplyAuthorFor(_replyTo);
                ReplyText.Text = ReplySnippetFor(_replyTo);
                ReplyBar.Visibility = Visibility.Visible;
            }
            else
            {
                ReplyBar.Visibility = Visibility.Collapsed;
            }
        }

        private void ReplyClose_Click(object sender, RoutedEventArgs e)
        {
            if (_editVm != null)
            {
                ExitEditMode();
                return;
            }
            _replyTo = null;
            UpdateReplyBar();
        }

        private void ExitEditMode()
        {
            _editVm = null;
            if (InputBox != null) InputBox.Text = "";
            UpdateReplyBar();
            UpdateComposerState();
        }

        private void StartReply(MessageVM vm)
        {
            if (_editVm != null) ExitEditMode();
            _replyTo = vm;
            UpdateReplyBar();
            try { InputBox.Focus(FocusState.Programmatic); } catch { }
        }

        private void StartEdit(MessageVM vm)
        {
            _replyTo = null;
            _editVm = vm;
            InputBox.Text = vm.Body ?? "";
            try { InputBox.SelectionStart = InputBox.Text.Length; } catch { }
            UpdateReplyBar();
            UpdateComposerState();
            try { InputBox.Focus(FocusState.Programmatic); } catch { }
        }

        private async Task EditMessageAsync(MessageVM vm, string text)
        {
            if (_editingInFlight || vm == null || string.IsNullOrEmpty(vm.Id)) return;
            _editingInFlight = true;
            try
            {
                JsonObject row = await VynkService.EditMessageAsync(vm.Id, text);
                ChatMessage m = ChatMessage.FromJson(row);
                if (m == null) throw new VynkException("Message was not saved.");
                SyncService.UpsertMessage(m);
                if (_editVm == vm) ExitEditMode();
                MergeServerMessages(false);
                SyncService.RequestSync();
            }
            catch (VynkException ex)
            {
                await Dialogs.AlertAsync("Edit message", "The message was not changed. " + ex.Message, "ok");
            }
            catch
            {
                await Dialogs.AlertAsync("Edit message", "The message was not changed. Check your connection and try again.", "ok");
            }
            finally
            {
                _editingInFlight = false;
            }
        }

        private async Task DeleteMessageAsync(MessageVM vm)
        {
            if (vm == null || string.IsNullOrEmpty(vm.Id)) return;
            // Let the menu close first; a dialog cannot open on top of it.
            await Task.Delay(200);
            bool ok = await Dialogs.ConfirmAsync("Delete message", "Delete this message for everyone in the chat?", "delete", "cancel");
            if (!ok) return;
            try
            {
                JsonObject row = await VynkService.DeleteMessageAsync(vm.Id);
                ChatMessage m = ChatMessage.FromJson(row);
                if (m != null)
                {
                    SyncService.UpsertMessage(m);
                    MergeServerMessages(false);
                }
                if (_editVm == vm) ExitEditMode();
                if (_replyTo == vm)
                {
                    _replyTo = null;
                    UpdateReplyBar();
                }
                SyncService.RequestSync();
            }
            catch (VynkException ex)
            {
                await Dialogs.AlertAsync("Delete message", ex.Message, "ok");
            }
            catch
            {
                await Dialogs.AlertAsync("Delete message", "Network error. Check your connection and try again.", "ok");
            }
        }

        private async Task CopyTextAsync(string text)
        {
            try
            {
                DataPackage dp = new DataPackage();
                dp.SetText(text ?? "");
                Clipboard.SetContent(dp);
                await Task.Delay(200);
                await Dialogs.AlertAsync("Copied", "Text copied to the clipboard.", "ok");
            }
            catch
            {
                await Dialogs.AlertAsync("Copy text", "The text could not be copied on this phone.", "ok");
            }
        }

        private static bool CanForward(MessageVM vm)
        {
            if (vm == null || vm.IsDeleted || string.IsNullOrEmpty(vm.Id)) return false;
            return vm.Kind == "text" || vm.Kind == "image" || vm.Kind == "voice" || vm.Kind == "audio" || vm.Kind == "video" || vm.Kind == "file";
        }

        private void More_Click(object sender, RoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            MessageVM vm = el != null ? el.Tag as MessageVM : null;
            if (vm != null) ShowMessageMenu(vm, el);
        }

        private void Bubble_Tapped(object sender, TappedRoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            MessageVM vm = el != null ? el.Tag as MessageVM : null;
            // Photos and voice notes already use their own tap (open photo / play voice).
            if (vm == null || vm.IsSystem || vm.IsDeleted || vm.IsImage || vm.IsVoice) return;
            if (vm.Kind == "video" && vm.Status == "sent" && !string.IsNullOrEmpty(vm.MediaPath))
            {
                e.Handled = true;
                var ignoreVideo = OpenVideoAsync(vm);
                return;
            }
            if (vm.Kind == "file" && vm.Status == "sent" && !string.IsNullOrEmpty(vm.MediaPath))
            {
                e.Handled = true;
                var ignoreFile = OpenFileAsync(vm);
                return;
            }
            ShowMessageMenu(vm, el);
            e.Handled = true;
        }

        private void ShowMessageMenu(MessageVM vm, FrameworkElement target)
        {
            if (vm == null || vm.IsSystem || vm.IsDeleted || target == null) return;
            bool server = vm.Status == "sent" && !string.IsNullOrEmpty(vm.Id);
            MenuFlyout flyout = new MenuFlyout();
            if (!string.IsNullOrEmpty(vm.Body))
            {
                string body = vm.Body;
                MenuFlyoutItem copy = new MenuFlyoutItem();
                copy.Text = "copy text";
                copy.Click += (s, e) => { var ignore = CopyTextAsync(body); };
                flyout.Items.Add(copy);
            }
            if (server)
            {
                MenuFlyoutItem reply = new MenuFlyoutItem();
                reply.Text = "reply";
                reply.Click += (s, e) => StartReply(vm);
                flyout.Items.Add(reply);
                if (vm.IsSelf && vm.Kind == "text")
                {
                    MenuFlyoutItem edit = new MenuFlyoutItem();
                    edit.Text = "edit message";
                    edit.Click += (s, e) => StartEdit(vm);
                    flyout.Items.Add(edit);
                }
                if (CanForward(vm))
                {
                    MenuFlyoutItem fwd = new MenuFlyoutItem();
                    fwd.Text = "forward";
                    string id = vm.Id;
                    fwd.Click += (s, e) => Nav.Go(typeof(ForwardPage), id);
                    flyout.Items.Add(fwd);
                }
                if (vm.IsSelf)
                {
                    MenuFlyoutItem del = new MenuFlyoutItem();
                    del.Text = "delete for everyone";
                    del.Click += (s, e) => { var ignore = DeleteMessageAsync(vm); };
                    flyout.Items.Add(del);
                }
            }
            if (flyout.Items.Count == 0) return;
            flyout.ShowAt(target);
        }

        // ------------------------------------------------------------------
        // Photos
        // ------------------------------------------------------------------

        private static string MimeFor(string ext, string kind)
        {
            switch (ext)
            {
                case ".jpg":
                case ".jpeg": return "image/jpeg";
                case ".png": return "image/png";
                case ".gif": return "image/gif";
                case ".webp": return "image/webp";
                case ".mp4":
                case ".m4v": return "video/mp4";
                case ".mov": return "video/quicktime";
                case ".3gp": return "video/3gpp";
                case ".webm": return "video/webm";
                case ".mkv": return "video/x-matroska";
                case ".mp3": return "audio/mpeg";
                case ".m4a": return "audio/mp4";
                case ".aac": return "audio/aac";
                case ".wav": return "audio/wav";
                case ".ogg": return "audio/ogg";
                case ".flac": return "audio/flac";
                case ".opus": return "audio/opus";
                case ".pdf": return "application/pdf";
                case ".txt": return "text/plain";
                case ".zip": return "application/zip";
                case ".rar": return "application/vnd.rar";
                case ".7z": return "application/x-7z-compressed";
                case ".csv": return "text/csv";
                case ".json": return "application/json";
                case ".xml": return "application/xml";
                case ".doc": return "application/msword";
                case ".docx": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
                case ".xls": return "application/vnd.ms-excel";
                case ".xlsx": return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                case ".ppt": return "application/vnd.ms-powerpoint";
                case ".pptx": return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
                default: return kind == "image" ? "image/jpeg" : "application/octet-stream";
            }
        }

        private async void Photo_Click(object sender, RoutedEventArgs e)
        {
            if (_recording || _pickingPhoto || string.IsNullOrEmpty(_convId) || string.IsNullOrEmpty(_myId)) return;
            int choice = await Dialogs.ChooseAsync("Attach", new List<string> { "Photo", "Video", "Document", "Audio" });
            if (choice < 0) return;
            _pickingPhoto = true;
            try
            {
                string kind = choice == 0 ? "image" : choice == 1 ? "video" : choice == 2 ? "file" : "audio";
                FileOpenPicker picker = new FileOpenPicker();
                if (kind == "image")
                {
                    picker.SuggestedStartLocation = PickerLocationId.PicturesLibrary;
                    picker.FileTypeFilter.Add(".jpg");
                    picker.FileTypeFilter.Add(".jpeg");
                    picker.FileTypeFilter.Add(".png");
                    picker.FileTypeFilter.Add(".gif");
                    picker.FileTypeFilter.Add(".webp");
                }
                else if (kind == "video")
                {
                    picker.SuggestedStartLocation = PickerLocationId.VideosLibrary;
                    picker.FileTypeFilter.Add(".mp4");
                    picker.FileTypeFilter.Add(".m4v");
                    picker.FileTypeFilter.Add(".mov");
                    picker.FileTypeFilter.Add(".3gp");
                    picker.FileTypeFilter.Add(".webm");
                    picker.FileTypeFilter.Add(".mkv");
                }
                else if (kind == "audio")
                {
                    picker.SuggestedStartLocation = PickerLocationId.MusicLibrary;
                    picker.FileTypeFilter.Add(".mp3");
                    picker.FileTypeFilter.Add(".m4a");
                    picker.FileTypeFilter.Add(".aac");
                    picker.FileTypeFilter.Add(".wav");
                    picker.FileTypeFilter.Add(".ogg");
                    picker.FileTypeFilter.Add(".flac");
                    picker.FileTypeFilter.Add(".opus");
                }
                else
                {
                    picker.SuggestedStartLocation = PickerLocationId.DocumentsLibrary;
                    string[] exts = { ".pdf", ".txt", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx", ".zip", ".rar", ".7z", ".csv", ".json", ".xml" };
                    foreach (string x in exts) picker.FileTypeFilter.Add(x);
                }
                StorageFile file = await picker.PickSingleFileAsync();
                if (file == null) return;
                IBuffer buffer = await FileIO.ReadBufferAsync(file);
                if (buffer.Length == 0)
                {
                    await Dialogs.AlertAsync("Attachment problem", "That file is empty. Choose another one.", "ok");
                    return;
                }
                long limit = kind == "image" ? 15L * 1024L * 1024L : 20L * 1024L * 1024L;
                if (buffer.Length > limit)
                {
                    await Dialogs.AlertAsync("File too large", kind == "image" ? "Choose a photo smaller than 15 MB." : "Choose a file smaller than 20 MB.", "ok");
                    return;
                }
                byte[] bytes = new byte[(int)buffer.Length];
                using (DataReader reader = DataReader.FromBuffer(buffer))
                {
                    reader.ReadBytes(bytes);
                }
                string ext = Path.GetExtension(file.Name ?? "").ToLowerInvariant();
                string mime = MimeFor(ext, kind);
                string stamp = DateTimeOffset.Now.ToString("yyyyMMdd_HHmmss", CultureInfo.InvariantCulture);

                MessageVM vm;
                if (kind == "image")
                {
                    if (ext != ".jpg" && ext != ".jpeg" && ext != ".png" && ext != ".gif" && ext != ".webp")
                    {
                        ext = ".jpg";
                        mime = "image/jpeg";
                    }
                    string name = "photo_" + stamp + ext;
                    vm = NewLocalMessage("image");
                    vm.PendingBytes = bytes;
                    vm.PendingFileName = name;
                    vm.PendingMime = mime;
                    vm.MediaName = name;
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
                }
                else
                {
                    string displayName = string.IsNullOrEmpty(file.Name) ? ("attachment" + ext) : file.Name;
                    string safeName = Format.SanitizeFileName(file.Name);
                    if (safeName == "file" || safeName.Length < 2) safeName = kind + "_" + stamp + ext;
                    string msgKind = kind == "video" ? "video" : kind == "audio" ? "audio" : "file";
                    vm = NewLocalMessage(msgKind);
                    vm.PendingBytes = bytes;
                    vm.PendingFileName = safeName;
                    vm.PendingMime = mime;
                    vm.MediaName = displayName;
                    vm.MediaSize = bytes.Length;
                }
                ApplyReplyTarget(vm);
                _local.Add(vm);
                InsertSorted(vm, vm.CreatedAt);
                ScrollToBottom();
                await EnqueueAndDeliverAsync(vm, bytes);
            }
            catch (Exception)
            {
                await Dialogs.AlertAsync("Attachment problem", "The file could not be read. Try another one.", "ok");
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
            try
            {
                VideoOverlayPlayer.Stop();
                VideoOverlayPlayer.Source = null;
                VideoOverlayPlayer.Visibility = Visibility.Collapsed;
            }
            catch { }
            OverlayImage.Visibility = Visibility.Visible;
            OverlayImage.Source = vm.ImageSource as ImageSource;
            ImageOverlay.Visibility = Visibility.Visible;
        }

        private void ClearImageOverlay()
        {
            _overlayVm = null;
            OverlayImage.Source = null;
            try
            {
                if (VideoOverlayPlayer != null)
                {
                    VideoOverlayPlayer.Stop();
                    VideoOverlayPlayer.Source = null;
                    VideoOverlayPlayer.Visibility = Visibility.Collapsed;
                }
                if (OverlayImage != null) OverlayImage.Visibility = Visibility.Visible;
                if (ImageOverlay != null) ImageOverlay.Visibility = Visibility.Collapsed;
            }
            catch { }
        }

        private void OverlayClose_Click(object sender, RoutedEventArgs e)
        {
            ClearImageOverlay();
        }

        private void Overlay_Tapped(object sender, TappedRoutedEventArgs e)
        {
            // Taps on the photo or on the video controls must not close the viewer.
            if (e.OriginalSource != ImageOverlay) return;
            ClearImageOverlay();
        }

        private void VideoOverlay_Ended(object sender, RoutedEventArgs e)
        {
            // Keep the last frame and the transport controls visible so the video can be replayed.
        }

        private async void VideoOverlay_Failed(object sender, ExceptionRoutedEventArgs e)
        {
            ClearImageOverlay();
            await Dialogs.AlertAsync("Video", "The video could not be played on this phone.", "ok");
        }

        private bool _openingVideo;

        private async Task OpenVideoAsync(MessageVM vm)
        {
            if (_openingVideo || vm == null || string.IsNullOrEmpty(vm.MediaPath)) return;
            _openingVideo = true;
            try
            {
                _overlayVm = vm;
                OverlayImage.Source = null;
                OverlayImage.Visibility = Visibility.Collapsed;
                ImageOverlay.Visibility = Visibility.Visible;
                StorageFile file = await MediaCache.GetMediaFileAsync("media", vm.MediaPath);
                if (_overlayVm != vm) return;
                VideoOverlayPlayer.Source = MediaCache.LocalUri(file);
                VideoOverlayPlayer.Visibility = Visibility.Visible;
                VideoOverlayPlayer.Play();
            }
            catch
            {
                ClearImageOverlay();
                await Dialogs.AlertAsync("Video", "The video could not be loaded. Check your connection and try again.", "ok");
            }
            finally
            {
                _openingVideo = false;
            }
        }

        private async Task OpenFileAsync(MessageVM vm)
        {
            if (vm == null || string.IsNullOrEmpty(vm.MediaPath)) return;
            try
            {
                StorageFile file = await MediaCache.GetMediaFileAsync("media", vm.MediaPath);
                bool opened = await Launcher.LaunchFileAsync(file);
                if (!opened)
                {
                    await Dialogs.AlertAsync("Document", "No app on this phone can open " + (string.IsNullOrEmpty(vm.MediaName) ? "this file" : vm.MediaName) + ".", "ok");
                }
            }
            catch
            {
                await Dialogs.AlertAsync("Document", "The file could not be downloaded. Check your connection and try again.", "ok");
            }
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
                RecordText.Text = "Recording... tap stop to send";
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
            RecordText.Text = "Recording " + Format.Clock(ms) + " \u00b7 tap stop to send";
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
            ApplyReplyTarget(vm);
            _local.Add(vm);
            InsertSorted(vm, vm.CreatedAt);
            ScrollToBottom();
            await EnqueueAndDeliverAsync(vm, bytes);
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
