using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Data.Json;
using Windows.Storage;
using Windows.UI;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Media.Imaging;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>
    /// Full-screen status viewer for one user. Tap the right half for the next status and the left half
    /// for the previous one. Text and photo statuses advance on their own; a video advances when it ends.
    /// The owner can see who viewed each status and delete it; other people can reply.
    /// </summary>
    public sealed partial class StatusViewerPage : Page
    {
        private const int TextMs = 7000;
        private const int ImageMs = 6000;
        private const int VideoErrorMs = 5000;
        private const int TickMs = 100;

        private string _userId;
        private string _myId;
        private bool _own;
        private List<StatusItem> _items = new List<StatusItem>();
        private int _index;
        private bool _busy;
        private bool _active;
        private bool _dialogPaused;
        private bool _videoMode;
        private bool _autoTimerActive;
        private int _elapsedMs;
        private int _durationMs;
        private int _showGen;
        private readonly DispatcherTimer _timer = new DispatcherTimer();
        private string _viewersForStatusId;
        private List<string> _currentViewers = new List<string>();

        public StatusViewerPage()
        {
            InitializeComponent();
            _timer.Interval = TimeSpan.FromMilliseconds(TickMs);
            _timer.Tick += Timer_Tick;
            VideoPlayer.MediaEnded += Video_Ended;
            VideoPlayer.MediaFailed += Video_Failed;
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            _active = true;
            _userId = e.Parameter as string;
            _myId = AppState.Session != null ? AppState.Session.UserId : null;
            Profile me = SyncService.OwnProfile;
            if (me != null) _myId = me.Id;
            _own = !string.IsNullOrEmpty(_userId) && _userId == _myId;
            var ignore = LoadAsync();
        }

        protected override void OnNavigatedFrom(NavigationEventArgs e)
        {
            _active = false;
            _showGen++;
            _dialogPaused = false;
            _busy = false;
            StopTimer();
            StopVideo();
            base.OnNavigatedFrom(e);
        }

        private async Task LoadAsync()
        {
            StopTimer();
            StopVideo();
            MessageText.Text = "Loading...";
            MessageText.Visibility = Visibility.Visible;
            BodyText.Visibility = Visibility.Collapsed;
            PhotoPanel.Visibility = Visibility.Collapsed;
            TapZones.Visibility = Visibility.Collapsed;
            CounterText.Text = "";
            AutoProgress.Visibility = Visibility.Collapsed;
            ViewersButton.Visibility = Visibility.Collapsed;
            DeleteButton.Visibility = Visibility.Collapsed;
            ReplyButton.Visibility = Visibility.Collapsed;
            try
            {
                JsonArray arr = await VynkService.GetStatusesAsync();
                List<StatusItem> list = new List<StatusItem>();
                if (arr != null)
                {
                    foreach (IJsonValue v in arr)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        StatusItem s = StatusItem.FromJson(v.GetObject());
                        if (s == null || s.IsExpired || s.UserId != _userId) continue;
                        list.Add(s);
                    }
                }
                list.Sort((a, b) => a.CreatedAt.CompareTo(b.CreatedAt));
                _items = list;
                Profile p = SyncService.GetProfile(_userId);
                if (p == null && !string.IsNullOrEmpty(_userId))
                {
                    try
                    {
                        await SyncService.EnsureProfilesAsync(new string[] { _userId });
                        p = SyncService.GetProfile(_userId);
                    }
                    catch
                    {
                    }
                }
                if (p != null)
                {
                    Avatar.DisplayName = p.Name;
                    Avatar.AvatarPath = p.AvatarUrl;
                    NameText.Text = _own ? "My status" : p.Name;
                }
                else
                {
                    Avatar.DisplayName = _own ? "Me" : "V";
                    NameText.Text = _own ? "My status" : "Vynk user";
                }
                if (!_active) return;
                if (_items.Count == 0)
                {
                    MessageText.Text = "This status is no longer available.";
                    MessageText.Visibility = Visibility.Visible;
                    return;
                }
                _index = 0;
                ShowCurrent();
            }
            catch (VynkException ex)
            {
                if (!_active) return;
                MessageText.Text = ex.Message;
                MessageText.Visibility = Visibility.Visible;
            }
            catch
            {
                if (!_active) return;
                MessageText.Text = "Network error. Check your connection and try again.";
                MessageText.Visibility = Visibility.Visible;
            }
        }

        private static Color ContrastFor(Color c)
        {
            int lum = (int)(0.299 * c.R + 0.587 * c.G + 0.114 * c.B);
            return lum > 165 ? Color.FromArgb(255, 0, 0, 0) : Color.FromArgb(255, 255, 255, 255);
        }

        // ------------------------------------------------------------------
        // Auto-advance timer and video events
        // ------------------------------------------------------------------

        private void StartAuto(int durationMs)
        {
            _autoTimerActive = true;
            _elapsedMs = 0;
            _durationMs = durationMs > 0 ? durationMs : ImageMs;
            AutoProgress.Visibility = Visibility.Visible;
            AutoProgress.IsIndeterminate = false;
            AutoProgress.Minimum = 0;
            AutoProgress.Maximum = _durationMs;
            AutoProgress.Value = 0;
            _timer.Start();
        }

        private void StopTimer()
        {
            _autoTimerActive = false;
            try { _timer.Stop(); } catch { }
        }

        private void Timer_Tick(object sender, object e)
        {
            if (!_active || _dialogPaused || !_autoTimerActive) return;
            _elapsedMs += TickMs;
            AutoProgress.Value = Math.Min(_elapsedMs, _durationMs);
            if (_elapsedMs >= _durationMs)
            {
                StopTimer();
                Advance();
            }
        }

        private void Video_Ended(object sender, RoutedEventArgs e)
        {
            if (_active && !_busy && !_dialogPaused) Advance();
        }

        private void Video_Failed(object sender, ExceptionRoutedEventArgs e)
        {
            if (!_active || !_videoMode) return;
            ShowVideoMessage("Could not play this video.");
        }

        private void Advance()
        {
            if (!_active || _busy || _dialogPaused) return;
            if (_index + 1 < _items.Count)
            {
                _index++;
                ShowCurrent();
            }
            else
            {
                Nav.Back();
            }
        }

        private void PauseForDialog()
        {
            _dialogPaused = true;
            try { if (_timer.IsEnabled) _timer.Stop(); } catch { }
            try
            {
                if (_videoMode && VideoPlayer.CurrentState == MediaElementState.Playing) VideoPlayer.Pause();
            }
            catch
            {
            }
        }

        private void ResumeAfterDialog()
        {
            if (!_dialogPaused) return;
            _dialogPaused = false;
            if (!_active) return;
            if (_videoMode)
            {
                try
                {
                    if (VideoPlayer.CurrentState == MediaElementState.Paused) VideoPlayer.Play();
                }
                catch
                {
                }
            }
            else if (_autoTimerActive)
            {
                _timer.Start();
            }
        }

        // ------------------------------------------------------------------
        // Showing statuses
        // ------------------------------------------------------------------

        private void StopVideo()
        {
            _videoMode = false;
            try
            {
                VideoPlayer.Stop();
                VideoPlayer.Source = null;
            }
            catch
            {
            }
            if (VideoPanel != null) VideoPanel.Visibility = Visibility.Collapsed;
            if (VideoCaptionText != null) VideoCaptionText.Visibility = Visibility.Collapsed;
        }

        private void ShowVideoMessage(string message)
        {
            StopTimer();
            _videoMode = false;
            try
            {
                VideoPlayer.Stop();
                VideoPlayer.Source = null;
            }
            catch
            {
            }
            BodyText.Visibility = Visibility.Collapsed;
            PhotoPanel.Visibility = Visibility.Collapsed;
            VideoPanel.Visibility = Visibility.Collapsed;
            TapZones.Visibility = Visibility.Visible;
            MessageText.Text = message;
            MessageText.Visibility = Visibility.Visible;
            StartAuto(VideoErrorMs);
        }

        private async void ShowCurrent()
        {
            int gen = ++_showGen;
            StopTimer();
            StopVideo();
            _elapsedMs = 0;
            _durationMs = 0;
            if (_index < 0 || _index >= _items.Count)
            {
                Nav.Back();
                return;
            }
            StatusItem s = _items[_index];
            CounterText.Text = (_index + 1) + " / " + _items.Count;
            TimeText.Text = Format.TimeAgo(s.CreatedAt);
            MessageText.Visibility = Visibility.Collapsed;
            AutoProgress.Visibility = Visibility.Visible;
            AutoProgress.IsIndeterminate = false;
            AutoProgress.Minimum = 0;
            AutoProgress.Maximum = 1;
            AutoProgress.Value = 0;
            DeleteButton.Visibility = _own ? Visibility.Visible : Visibility.Collapsed;
            ViewersButton.Visibility = _own ? Visibility.Visible : Visibility.Collapsed;
            ReplyButton.Visibility = _own ? Visibility.Collapsed : Visibility.Visible;
            _viewersForStatusId = null;
            _currentViewers = new List<string>();
            ViewersText.Text = "views";
            if (_own)
            {
                var ignore = LoadViewersAsync(s, gen);
            }

            if (s.Kind == "image" || s.Kind == "video")
            {
                RootGrid.Background = new SolidColorBrush(Color.FromArgb(255, 0, 0, 0));
                BodyText.Visibility = Visibility.Collapsed;
                TapZones.Visibility = Visibility.Collapsed;
                if (s.Kind == "video")
                {
                    PhotoPanel.Visibility = Visibility.Collapsed;
                    Photo.Source = null;
                    CaptionText.Visibility = Visibility.Collapsed;
                    VideoPanel.Visibility = Visibility.Visible;
                    VideoCaptionText.Text = s.Caption ?? "";
                    VideoCaptionText.Visibility = string.IsNullOrEmpty(s.Caption) ? Visibility.Collapsed : Visibility.Visible;
                    _videoMode = true;
                    AutoProgress.IsIndeterminate = true;
                    var ignoreViewed = MarkViewedAsync(s);
                    if (string.IsNullOrEmpty(s.MediaPath))
                    {
                        ShowVideoMessage("This video is not available.");
                        return;
                    }
                    try
                    {
                        StorageFile file = await MediaCache.GetMediaFileAsync("statuses", s.MediaPath);
                        if (gen != _showGen || !_active) return;
                        if (file == null)
                        {
                            ShowVideoMessage("This video is not available.");
                            return;
                        }
                        VideoPlayer.Source = MediaCache.LocalUri(file);
                        VideoPlayer.Play();
                    }
                    catch
                    {
                        if (gen != _showGen || !_active) return;
                        ShowVideoMessage("Could not load this video. Check your connection and try again.");
                    }
                    return;
                }

                VideoPanel.Visibility = Visibility.Collapsed;
                VideoCaptionText.Visibility = Visibility.Collapsed;
                PhotoPanel.Visibility = Visibility.Visible;
                CaptionText.Text = s.Caption ?? "";
                CaptionText.Visibility = string.IsNullOrEmpty(s.Caption) ? Visibility.Collapsed : Visibility.Visible;
                Photo.Source = null;
                string path = !string.IsNullOrEmpty(s.MediaPath) ? s.MediaPath : s.ThumbPath;
                if (!string.IsNullOrEmpty(path))
                {
                    try
                    {
                        BitmapImage bmp = await MediaCache.GetImageAsync("statuses", path, 1080);
                        if (gen == _showGen && _active) Photo.Source = bmp;
                    }
                    catch
                    {
                    }
                }
                if (gen != _showGen || !_active) return;
                StartAuto(ImageMs);
            }
            else
            {
                VideoPanel.Visibility = Visibility.Collapsed;
                PhotoPanel.Visibility = Visibility.Collapsed;
                Photo.Source = null;
                TapZones.Visibility = Visibility.Visible;
                Color bg = Format.ParseHex(s.Background, Theme.Accent);
                RootGrid.Background = new SolidColorBrush(bg);
                BodyText.Visibility = Visibility.Visible;
                BodyText.Foreground = new SolidColorBrush(ContrastFor(bg));
                BodyText.Text = s.Body ?? "";
                StartAuto(TextMs);
            }
            var ignoreView = MarkViewedAsync(s);
        }

        private async Task MarkViewedAsync(StatusItem s)
        {
            if (_own || s.Viewed) return;
            s.Viewed = true;
            try { await VynkService.ViewStatusAsync(s.Id); }
            catch
            {
            }
        }

        // ------------------------------------------------------------------
        // Viewers
        // ------------------------------------------------------------------

        private async Task<List<string>> FetchViewerIdsAsync(string statusId)
        {
            List<string> ids = new List<string>();
            JsonArray arr = await VynkService.GetStatusViewersAsync(statusId);
            if (arr == null) return ids;
            foreach (IJsonValue v in arr)
            {
                if (v == null || v.ValueType != JsonValueType.Object) continue;
                string uid = JsonX.Str(v.GetObject(), "viewer_id");
                if (!string.IsNullOrEmpty(uid) && !ids.Contains(uid)) ids.Add(uid);
            }
            return ids;
        }

        private async Task LoadViewersAsync(StatusItem s, int gen)
        {
            try
            {
                List<string> ids = await FetchViewerIdsAsync(s.Id);
                if (gen != _showGen || !_active || _index < 0 || _index >= _items.Count || _items[_index] != s) return;
                if (ids.Count > 0)
                {
                    try { await SyncService.EnsureProfilesAsync(ids); }
                    catch
                    {
                    }
                }
                if (gen != _showGen || !_active) return;
                _viewersForStatusId = s.Id;
                _currentViewers = ids;
                ViewersText.Text = ids.Count == 1 ? "1 view" : ids.Count + " views";
            }
            catch
            {
                // The button still works: tapping it loads the viewers again.
            }
        }

        private async void Viewers_Click(object sender, RoutedEventArgs e)
        {
            if (!_own || _busy || _index < 0 || _index >= _items.Count) return;
            StatusItem s = _items[_index];
            _busy = true;
            PauseForDialog();
            try
            {
                List<string> ids = _viewersForStatusId == s.Id && _currentViewers.Count > 0
                    ? new List<string>(_currentViewers)
                    : await FetchViewerIdsAsync(s.Id);
                if (ids.Count > 0)
                {
                    try { await SyncService.EnsureProfilesAsync(ids); }
                    catch
                    {
                    }
                }
                List<string> names = new List<string>();
                foreach (string id in ids)
                {
                    Profile p = SyncService.GetProfile(id);
                    names.Add(p != null ? p.Name : "Vynk user");
                }
                if (_index >= 0 && _index < _items.Count && _items[_index] == s)
                {
                    _viewersForStatusId = s.Id;
                    _currentViewers = ids;
                    ViewersText.Text = ids.Count == 1 ? "1 view" : ids.Count + " views";
                }
                if (names.Count == 0)
                {
                    await Dialogs.AlertAsync("Views", "No views yet.", "ok");
                }
                else
                {
                    string title = names.Count == 1 ? "Seen by 1 person" : "Seen by " + names.Count + " people";
                    await Dialogs.ShowListAsync(title, names, "close");
                }
            }
            catch (VynkException ex)
            {
                await Dialogs.AlertAsync("Could not load views", ex.Message, "ok");
            }
            catch
            {
                await Dialogs.AlertAsync("Could not load views", "Network error. Check your connection and try again.", "ok");
            }
            finally
            {
                _busy = false;
                ResumeAfterDialog();
            }
        }

        // ------------------------------------------------------------------
        // Reply
        // ------------------------------------------------------------------

        private async void Reply_Click(object sender, RoutedEventArgs e)
        {
            if (_own || _busy || _index < 0 || _index >= _items.Count) return;
            StatusItem s = _items[_index];
            _busy = true;
            PauseForDialog();
            try
            {
                string text = await Dialogs.PromptAsync("Reply to status", "Write a reply...", "", "send");
                if (string.IsNullOrEmpty(text)) return;
                Profile me = SyncService.OwnProfile;
                string myId = me != null ? me.Id : (AppState.Session != null ? AppState.Session.UserId : null);
                if (string.IsNullOrEmpty(myId)) throw new VynkException("Sign in again to reply.");
                if (string.IsNullOrEmpty(s.UserId)) throw new VynkException("Could not open a chat with this person.");
                string convId = await VynkService.GetOrCreateDirectAsync(s.UserId);
                if (string.IsNullOrEmpty(convId)) throw new VynkException("Could not open a chat with this person.");
                JsonObject row = new JsonObject();
                row["conversation_id"] = JsonValue.CreateStringValue(convId);
                row["sender_id"] = JsonValue.CreateStringValue(myId);
                row["client_uuid"] = JsonValue.CreateStringValue(Guid.NewGuid().ToString());
                row["kind"] = JsonValue.CreateStringValue("text");
                row["body"] = JsonValue.CreateStringValue("Replied to your status: " + text);
                JsonObject saved = await VynkService.InsertMessageAsync(row);
                ChatMessage m = ChatMessage.FromJson(saved);
                if (m != null) SyncService.UpsertMessage(m);
                SyncService.RequestSync();
                await Dialogs.AlertAsync("Reply sent", "Your reply was sent in a chat.", "ok");
            }
            catch (VynkException ex)
            {
                await Dialogs.AlertAsync("Could not send reply", ex.Message, "ok");
            }
            catch
            {
                await Dialogs.AlertAsync("Could not send reply", "Network error. Check your connection and try again.", "ok");
            }
            finally
            {
                _busy = false;
                ResumeAfterDialog();
            }
        }

        // ------------------------------------------------------------------
        // Taps and delete
        // ------------------------------------------------------------------

        private void Prev_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _dialogPaused) return;
            if (_index > 0)
            {
                _index--;
                ShowCurrent();
            }
            else
            {
                // Restart the current status instead of stopping at the first one.
                ShowCurrent();
            }
        }

        private void Next_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _dialogPaused) return;
            Advance();
        }

        private void Close_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async void Delete_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _index < 0 || _index >= _items.Count) return;
            StatusItem s = _items[_index];
            _busy = true;
            PauseForDialog();
            try
            {
                bool ok = await Dialogs.ConfirmAsync("Delete status", "Delete this status now? This removes it for everyone.", "delete", "cancel");
                if (!ok) return;
                await VynkService.DeleteStatusAsync(s.Id);
                _items.RemoveAt(_index);
                if (_items.Count == 0)
                {
                    _dialogPaused = false;
                    Nav.Back();
                    return;
                }
                if (_index >= _items.Count) _index = _items.Count - 1;
                _dialogPaused = false;
                _busy = false;
                ShowCurrent();
            }
            catch (VynkException ex)
            {
                await Dialogs.AlertAsync("Could not delete", ex.Message, "ok");
            }
            catch
            {
                await Dialogs.AlertAsync("Could not delete", "Network error. Check your connection and try again.", "ok");
            }
            finally
            {
                _busy = false;
                ResumeAfterDialog();
            }
        }
    }
}
