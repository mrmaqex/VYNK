using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Data.Json;
using Windows.UI;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Media.Imaging;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Full-screen status viewer for one user. Tap the right half for the next status, left half for the previous one.</summary>
    public sealed partial class StatusViewerPage : VynkPage
    {
        private string _userId;
        private string _myId;
        private bool _own;
        private List<StatusItem> _items = new List<StatusItem>();
        private int _index;
        private bool _busy;

        public StatusViewerPage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            _userId = e.Parameter as string;
            _myId = AppState.Session != null ? AppState.Session.UserId : null;
            Profile me = SyncService.OwnProfile;
            if (me != null) _myId = me.Id;
            _own = !string.IsNullOrEmpty(_userId) && _userId == _myId;
            var ignore = LoadAsync();
        }

        private async Task LoadAsync()
        {
            MessageText.Text = "Loading...";
            MessageText.Visibility = Visibility.Visible;
            BodyText.Visibility = Visibility.Collapsed;
            PhotoPanel.Visibility = Visibility.Collapsed;
            CounterText.Text = "";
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
                DeleteButton.Visibility = _own ? Visibility.Visible : Visibility.Collapsed;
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
                MessageText.Text = ex.Message;
                MessageText.Visibility = Visibility.Visible;
            }
            catch
            {
                MessageText.Text = "Network error. Check your connection and try again.";
                MessageText.Visibility = Visibility.Visible;
            }
        }

        private static Color ContrastFor(Color c)
        {
            int lum = (int)(0.299 * c.R + 0.587 * c.G + 0.114 * c.B);
            return lum > 165 ? Color.FromArgb(255, 0, 0, 0) : Color.FromArgb(255, 255, 255, 255);
        }

        private async void ShowCurrent()
        {
            if (_index < 0 || _index >= _items.Count)
            {
                Nav.Back();
                return;
            }
            StatusItem s = _items[_index];
            CounterText.Text = (_index + 1) + " / " + _items.Count;
            TimeText.Text = Format.TimeAgo(s.CreatedAt);
            MessageText.Visibility = Visibility.Collapsed;
            bool isPhoto = s.Kind == "image" || s.Kind == "video";

            if (isPhoto)
            {
                RootGrid.Background = new SolidColorBrush(Color.FromArgb(255, 0, 0, 0));
                BodyText.Visibility = Visibility.Collapsed;
                PhotoPanel.Visibility = Visibility.Visible;
                CaptionText.Text = s.Caption ?? "";
                CaptionText.Visibility = string.IsNullOrEmpty(s.Caption) ? Visibility.Collapsed : Visibility.Visible;
                Photo.Source = null;
                string path = !string.IsNullOrEmpty(s.MediaPath) ? s.MediaPath : s.ThumbPath;
                string bucket = !string.IsNullOrEmpty(s.MediaPath) ? "statuses" : "statuses";
                if (!string.IsNullOrEmpty(path))
                {
                    try
                    {
                        BitmapImage bmp = await MediaCache.GetImageAsync(bucket, path, 1080);
                        if (_index >= 0 && _index < _items.Count && _items[_index] == s) Photo.Source = bmp;
                    }
                    catch
                    {
                    }
                }
            }
            else
            {
                Color bg = Format.ParseHex(s.Background, Theme.Accent);
                RootGrid.Background = new SolidColorBrush(bg);
                PhotoPanel.Visibility = Visibility.Collapsed;
                BodyText.Visibility = Visibility.Visible;
                BodyText.Foreground = new SolidColorBrush(ContrastFor(bg));
                BodyText.Text = s.Body ?? "";
            }

            if (!_own && !s.Viewed)
            {
                s.Viewed = true;
                string sid = s.Id;
                try { await VynkService.ViewStatusAsync(sid); }
                catch
                {
                }
            }
        }

        private void Prev_Click(object sender, RoutedEventArgs e)
        {
            if (_index > 0)
            {
                _index--;
                ShowCurrent();
            }
        }

        private void Next_Click(object sender, RoutedEventArgs e)
        {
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

        private void Close_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async void Delete_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _index < 0 || _index >= _items.Count) return;
            StatusItem s = _items[_index];
            bool ok = await Dialogs.ConfirmAsync("Delete status", "Delete this status now?", "delete", "cancel");
            if (!ok) return;
            _busy = true;
            try
            {
                await VynkService.DeleteStatusAsync(s.Id);
                _items.RemoveAt(_index);
                if (_items.Count == 0)
                {
                    Nav.Back();
                    return;
                }
                if (_index >= _items.Count) _index = _items.Count - 1;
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
            }
        }
    }
}
