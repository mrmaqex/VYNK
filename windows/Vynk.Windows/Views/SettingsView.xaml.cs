using System;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Vynk.Windows.Pages;

namespace Vynk.Windows.Views
{
    /// <summary>Settings pivot: account, sync state, notifications, privacy, storage, sign out and about.</summary>
    public partial class SettingsView : UserControl
    {
        private bool _signingOut;
        private bool _loadingSettings;
        private bool _clearing;

        public SettingsView()
        {
            InitializeComponent();
            Loaded += OnLoaded;
            Unloaded += OnUnloaded;
        }

        private void OnLoaded(object sender, RoutedEventArgs e)
        {
            SyncService.Synced += OnSynced;
            Refresh();
        }

        private void OnUnloaded(object sender, RoutedEventArgs e)
        {
            SyncService.Synced -= OnSynced;
        }

        private void OnSynced(object sender, EventArgs e)
        {
            Refresh();
        }

        public void Refresh()
        {
            Profile me = SyncService.OwnProfile;
            SessionData s = AppState.Session;
            string name = me != null ? me.Name : (s != null && !string.IsNullOrEmpty(s.DisplayName) ? s.DisplayName : "Vynk user");
            string handle = me != null && !string.IsNullOrEmpty(me.Username) ? me.Handle : (s != null && !string.IsNullOrEmpty(s.Username) ? "@" + s.Username : "");
            MeAvatar.DisplayName = name;
            MeAvatar.AvatarPath = me != null ? me.AvatarUrl : null;
            MeName.Text = name;
            MeHandle.Text = handle;
            MeEmail.Text = s != null ? s.Email : "";

            DateTimeOffset last = SyncService.LastSyncAt;
            if (last > DateTimeOffset.MinValue.AddYears(1))
            {
                SyncText.Text = "Last sync " + Format.TimeAgo(last) + ".";
            }
            else if (SyncService.IsSyncing)
            {
                SyncText.Text = "Syncing...";
            }
            else
            {
                SyncText.Text = "Not synced yet.";
            }
            string err = SyncService.LastError;
            SyncErrorText.Text = err ?? "";
            SyncErrorText.Visibility = string.IsNullOrEmpty(err) ? Visibility.Collapsed : Visibility.Visible;

            VersionText.Text = "VYNK " + AppState.AppVersion + " for Windows 10 Mobile";
            LoadNotificationSwitches();
        }

        private void LoadNotificationSwitches()
        {
            _loadingSettings = true;
            try
            {
                SetSwitch(ToastsSwitch, AppState.GetBool("notif_toasts", true));
                SetSwitch(SoundSwitch, AppState.GetBool("notif_sound", true));
                SetSwitch(PreviewSwitch, AppState.GetBool("notif_preview", true));
            }
            finally
            {
                _loadingSettings = false;
            }
        }

        private static void SetSwitch(ToggleSwitch sw, bool value)
        {
            if (sw.IsOn != value) sw.IsOn = value;
        }

        private void Notif_Toggled(object sender, RoutedEventArgs e)
        {
            if (_loadingSettings) return;
            ToggleSwitch sw = sender as ToggleSwitch;
            if (sw == null) return;
            string key = sw.Tag as string;
            if (string.IsNullOrEmpty(key)) return;
            AppState.SetBool(key, sw.IsOn);
        }

        private void EditProfile_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(EditProfilePage));
        }

        private void Privacy_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(PrivacyPage));
        }

        private void Blocked_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(BlockedPage));
        }

        private void ChangePassword_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(ChangePasswordPage));
        }

        private async void ClearCache_Click(object sender, RoutedEventArgs e)
        {
            if (_clearing) return;
            bool ok = await Dialogs.ConfirmAsync("Clear cached media", "Delete cached photos, videos, voice notes and status media from this phone? They download again when you open them.", "clear", "cancel");
            if (!ok) return;
            _clearing = true;
            ClearCacheButton.IsEnabled = false;
            try
            {
                await MediaCache.ClearAsync();
                await Dialogs.AlertAsync("Media cleared", "Cached media cleared.");
            }
            catch
            {
                await Dialogs.AlertAsync("Media", "Some cached files could not be removed. Try again.");
            }
            finally
            {
                _clearing = false;
                ClearCacheButton.IsEnabled = true;
            }
        }

        private async void SyncNow_Click(object sender, RoutedEventArgs e)
        {
            SyncText.Text = "Syncing...";
            await SyncService.SyncNowAsync();
            Refresh();
        }

        private async void SignOut_Click(object sender, RoutedEventArgs e)
        {
            if (_signingOut) return;
            bool ok = await Dialogs.ConfirmAsync("Sign out", "Sign out of VYNK on this phone?", "sign out", "cancel");
            if (!ok) return;
            _signingOut = true;
            try
            {
                SyncService.Stop();
                await AuthService.LogoutAsync();
                SyncService.Reset();
                Nav.Replace(typeof(LoginPage));
            }
            catch
            {
                SyncService.Reset();
                Nav.Replace(typeof(LoginPage));
            }
            finally
            {
                _signingOut = false;
            }
        }
    }
}
