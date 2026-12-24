using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Data.Json;
using Windows.System;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Input;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Search people by name or username, then open a chat or a profile.</summary>
    public sealed partial class NewChatPage : VynkPage
    {
        private bool _searching;
        private bool _opening;

        public NewChatPage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            string q = e.Parameter as string;
            if (!string.IsNullOrEmpty(q))
            {
                QueryBox.Text = q;
                var ignore = SearchAsync(q);
            }
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async void Search_Click(object sender, RoutedEventArgs e)
        {
            await SearchAsync(QueryBox.Text);
        }

        private async void Query_KeyDown(object sender, KeyRoutedEventArgs e)
        {
            if (e.Key == VirtualKey.Enter)
            {
                e.Handled = true;
                await SearchAsync(QueryBox.Text);
            }
        }

        private async Task SearchAsync(string raw)
        {
            string q = (raw ?? "").Trim();
            if (q.StartsWith("@", StringComparison.Ordinal)) q = q.Substring(1);
            if (q.Length == 0)
            {
                Results.ItemsSource = null;
                ShowStatus("Type a name or username to find people.", false);
                return;
            }
            if (_searching) return;
            _searching = true;
            Busy.Visibility = Visibility.Visible;
            ShowStatus("Searching...", false);
            try
            {
                JsonArray arr = await VynkService.SearchUsersAsync(q);
                string myId = AppState.Session != null ? AppState.Session.UserId : null;
                List<Profile> list = new List<Profile>();
                if (arr != null)
                {
                    foreach (IJsonValue v in arr)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        JsonObject o = v.GetObject();
                        Profile p = Profile.FromJson(o);
                        if (p == null || p.Id == myId) continue;
                        if (JsonX.Str(o, "relation") == "contact") p.IsContact = true;
                        SyncService.UpsertProfile(p);
                        list.Add(p);
                    }
                }
                Results.ItemsSource = list;
                if (list.Count == 0) ShowStatus("No users found for \"" + q + "\".", false);
                else ShowStatus("", false);
            }
            catch (VynkException ex)
            {
                ShowStatus(ex.Message, true);
            }
            catch
            {
                ShowStatus("Network error. Check your connection and try again.", true);
            }
            finally
            {
                _searching = false;
                Busy.Visibility = Visibility.Collapsed;
            }
        }

        private async void Chat_Click(object sender, RoutedEventArgs e)
        {
            if (_opening) return;
            FrameworkElement el = sender as FrameworkElement;
            Profile p = el != null ? el.DataContext as Profile : null;
            if (p == null) return;
            _opening = true;
            Busy.Visibility = Visibility.Visible;
            try
            {
                string convId = await VynkService.GetOrCreateDirectAsync(p.Id);
                await SyncService.SyncNowAsync();
                Nav.Go(typeof(ChatPage), convId);
            }
            catch (VynkException ex)
            {
                ShowStatus(ex.Message, true);
            }
            catch
            {
                ShowStatus("Network error. Check your connection and try again.", true);
            }
            finally
            {
                _opening = false;
                Busy.Visibility = Visibility.Collapsed;
            }
        }

        private void Profile_Click(object sender, RoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            Profile p = el != null ? el.DataContext as Profile : null;
            if (p != null) Nav.Go(typeof(ProfilePage), p.Id);
        }

        private void ShowStatus(string text, bool error)
        {
            StatusText.Text = text ?? "";
            StatusText.Visibility = string.IsNullOrEmpty(text) ? Visibility.Collapsed : Visibility.Visible;
            StatusText.Foreground = Theme.Brush(error ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }
    }
}
