using System;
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
    /// <summary>Who can see my last seen, online status, profile details and read receipts.</summary>
    public sealed partial class PrivacyPage : Page
    {
        private bool _busy;

        public PrivacyPage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            Profile me = SyncService.OwnProfile;
            SetChoice(
                Normalize(me != null ? me.PrivacyLastSeen : null),
                LastSeenEveryone, LastSeenContacts, LastSeenNobody);
            SetChoice(
                Normalize(me != null ? me.PrivacyOnline : null),
                OnlineEveryone, OnlineContacts, OnlineNobody);
            SetChoice(
                Normalize(me != null ? me.PrivacyProfile : null),
                ProfileEveryone, ProfileContacts, ProfileNobody);
            bool receipts = me == null || !me.PrivacyReadReceipts.HasValue || me.PrivacyReadReceipts.Value;
            ReceiptsSwitch.IsOn = receipts;
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private static string Normalize(string value)
        {
            if (value == "everyone" || value == "nobody") return value;
            return "contacts";
        }

        private static void SetChoice(string value, RadioButton everyone, RadioButton contacts, RadioButton nobody)
        {
            everyone.IsChecked = value == "everyone";
            contacts.IsChecked = value == "contacts";
            nobody.IsChecked = value == "nobody";
        }

        private static string Picked(RadioButton everyone, RadioButton contacts, RadioButton nobody)
        {
            if (everyone.IsChecked == true) return "everyone";
            if (nobody.IsChecked == true) return "nobody";
            return "contacts";
        }

        private async void Save_Click(object sender, RoutedEventArgs e)
        {
            await SaveAsync();
        }

        private async Task SaveAsync()
        {
            if (_busy) return;
            string lastSeen = Picked(LastSeenEveryone, LastSeenContacts, LastSeenNobody);
            string online = Picked(OnlineEveryone, OnlineContacts, OnlineNobody);
            string profile = Picked(ProfileEveryone, ProfileContacts, ProfileNobody);
            bool receipts = ReceiptsSwitch.IsOn;

            _busy = true;
            SaveButton.IsEnabled = false;
            Busy.Visibility = Visibility.Visible;
            ShowStatus("Saving...", false);
            try
            {
                JsonObject row = await VynkService.UpdatePrivacyAsync(lastSeen, online, profile, receipts);
                Profile fresh = Profile.FromJson(row);
                if (fresh != null)
                {
                    // The RPC returns the whole profile row. Keep the values we just saved even if
                    // the server response leaves a privacy field out.
                    fresh.PrivacyLastSeen = lastSeen;
                    fresh.PrivacyOnline = online;
                    fresh.PrivacyProfile = profile;
                    fresh.PrivacyReadReceipts = receipts;
                    SyncService.ApplyOwnProfile(fresh);
                }
                else
                {
                    SyncService.RequestSync();
                }
                ShowStatus("Privacy saved.", false);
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
                _busy = false;
                SaveButton.IsEnabled = true;
                Busy.Visibility = Visibility.Collapsed;
            }
        }

        private void ShowStatus(string text, bool error)
        {
            StatusText.Text = text ?? "";
            StatusText.Visibility = string.IsNullOrEmpty(text) ? Visibility.Collapsed : Visibility.Visible;
            StatusText.Foreground = Theme.Brush(error ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }
    }
}
