using System;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Vynk.Windows.Pages;

namespace Vynk.Windows.Views
{
    /// <summary>Settings pivot: account, sync state, sign out and about.</summary>
    public partial class SettingsView : UserControl
    {
        private bool _signingOut;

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
        }

        private void EditProfile_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(EditProfilePage));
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
