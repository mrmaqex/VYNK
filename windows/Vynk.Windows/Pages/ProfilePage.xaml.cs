using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Data.Json;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Public profile of another user: message, contact, favorite, block, unblock or report.</summary>
    public sealed partial class ProfilePage : Page
    {
        private string _userId;
        private Profile _profile;
        private bool _busy;
        private bool _contact;
        private bool _favorite;
        private bool _blocked;
        private static readonly string[] ReportCategories = { "spam", "abuse", "impersonation", "harassment", "other" };

        public ProfilePage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            _userId = e.Parameter as string;
            Show(SyncService.GetProfile(_userId));
            var ignore = LoadAsync();
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async Task LoadAsync()
        {
            if (string.IsNullOrEmpty(_userId))
            {
                ShowStatus("Profile not found.", true);
                return;
            }
            SetBusy(true);
            try
            {
                JsonObject o = await VynkService.GetPublicProfileAsync(_userId);
                Profile p = Profile.FromJson(o);
                if (p != null)
                {
                    SyncService.UpsertProfile(p);
                    Show(p);
                }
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
                SetBusy(false);
            }
        }

        private void Show(Profile p)
        {
            if (p == null) return;
            _profile = p;
            Avatar.DisplayName = p.Name;
            Avatar.AvatarPath = p.AvatarUrl;
            NameText.Text = p.Name;
            HandleText.Text = p.Handle;
            BioText.Text = string.IsNullOrEmpty(p.Bio) ? "No bio yet." : p.Bio;
            PresenceText.Text = p.IsOnline == true ? "online" : Format.LastSeen(p);

            bool self = p.IsSelf || (AppState.Session != null && p.Id == AppState.Session.UserId);
            _blocked = SyncService.IsBlocked(p.Id) || (!p.CanMessage && !self);
            _contact = SyncService.IsContact(p.Id) || p.IsContact;
            _favorite = SyncService.IsFavorite(p.Id) || p.IsFavorite;

            MessageButton.Visibility = (!self && !_blocked) ? Visibility.Visible : Visibility.Collapsed;
            ContactButton.Visibility = self ? Visibility.Collapsed : Visibility.Visible;
            FavoriteButton.Visibility = self ? Visibility.Collapsed : Visibility.Visible;
            BlockButton.Visibility = self ? Visibility.Collapsed : Visibility.Visible;
            ReportButton.Visibility = self ? Visibility.Collapsed : Visibility.Visible;
            BlockedText.Visibility = _blocked ? Visibility.Visible : Visibility.Collapsed;
            ContactButton.Content = _contact ? "remove contact" : "add contact";
            FavoriteButton.Content = _favorite ? "remove from favorites" : "add to favorites";
            BlockButton.Content = _blocked ? "unblock user" : "block user";
        }

        private async void Message_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _profile == null) return;
            SetBusy(true);
            ShowStatus(null, false);
            try
            {
                string convId = await VynkService.GetOrCreateDirectAsync(_profile.Id);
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
                SetBusy(false);
            }
        }

        private async void Contact_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _profile == null) return;
            bool add = !_contact;
            SetBusy(true);
            ShowStatus(null, false);
            try
            {
                await VynkService.SetContactAsync(_profile.Id, add);
                SyncService.SetContactLocal(_profile.Id, add);
                _contact = add;
                if (!add)
                {
                    SyncService.SetFavoriteLocal(_profile.Id, false);
                    _favorite = false;
                    FavoriteButton.Content = "add to favorites";
                }
                ContactButton.Content = _contact ? "remove contact" : "add contact";
                SyncService.RequestSync();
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
                SetBusy(false);
            }
        }

        private async void Favorite_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _profile == null) return;
            bool favorite = !_favorite;
            SetBusy(true);
            ShowStatus(null, false);
            try
            {
                // Adding a favorite also adds the user to contacts, which the backend requires.
                await VynkService.SetContactAsync(_profile.Id, true, favorite);
                SyncService.SetContactLocal(_profile.Id, true);
                SyncService.SetFavoriteLocal(_profile.Id, favorite);
                SyncService.RequestSync();
                Show(_profile);
                ShowStatus(favorite ? "Added to favorites." : "Removed from favorites.", false);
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
                SetBusy(false);
            }
        }

        private async void Block_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _profile == null) return;
            bool block = !_blocked;
            if (block)
            {
                bool ok = await Dialogs.ConfirmAsync("Block user", "Block " + _profile.Name + "? They cannot message you and you cannot message them.", "block", "cancel");
                if (!ok) return;
            }
            SetBusy(true);
            ShowStatus(null, false);
            try
            {
                await VynkService.BlockUserAsync(_profile.Id, block);
                SyncService.SetBlockedLocal(_profile.Id, block);
                if (block)
                {
                    SyncService.SetContactLocal(_profile.Id, false);
                    SyncService.SetFavoriteLocal(_profile.Id, false);
                }
                _blocked = block;
                _contact = SyncService.IsContact(_profile.Id);
                Show(_profile);
                SyncService.RequestSync();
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
                SetBusy(false);
            }
        }

        private async void Report_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || _profile == null) return;
            List<string> options = new List<string>(ReportCategories);
            int index = await Dialogs.ChooseAsync("Report " + _profile.Name, options);
            if (index < 0 || index >= ReportCategories.Length) return;
            string details = await Dialogs.PromptAsync("Report details", "Tell us what happened (optional)", "", "send");
            SetBusy(true);
            ShowStatus(null, false);
            try
            {
                await VynkService.ReportUserAsync(_profile.Id, ReportCategories[index], details ?? "");
                await Dialogs.AlertAsync("Report sent", "Thank you. We will review this report.");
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
                SetBusy(false);
            }
        }

        private void ShowStatus(string text, bool error)
        {
            StatusText.Text = text ?? "";
            StatusText.Visibility = string.IsNullOrEmpty(text) ? Visibility.Collapsed : Visibility.Visible;
            StatusText.Foreground = Theme.Brush(error ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }

        private void SetBusy(bool busy)
        {
            _busy = busy;
            Busy.Visibility = busy ? Visibility.Visible : Visibility.Collapsed;
            MessageButton.IsEnabled = !busy;
            ContactButton.IsEnabled = !busy;
            FavoriteButton.IsEnabled = !busy;
            BlockButton.IsEnabled = !busy;
            ReportButton.IsEnabled = !busy;
        }
    }
}
