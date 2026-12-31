using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Vynk.Windows.ViewModels;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Archived chats. Unarchive a chat to bring it back to the chats list.</summary>
    public sealed partial class ArchivedPage : Page, IBackHandler
    {
        private bool _subscribed;
        private bool _busy;

        public ArchivedPage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            if (!_subscribed)
            {
                _subscribed = true;
                SyncService.Synced += OnSynced;
            }
            Load();
        }

        protected override void OnNavigatedFrom(NavigationEventArgs e)
        {
            if (_subscribed)
            {
                _subscribed = false;
                SyncService.Synced -= OnSynced;
            }
            base.OnNavigatedFrom(e);
        }

        public bool OnBackPressed()
        {
            return false;
        }

        private void OnSynced(object sender, EventArgs e)
        {
            if (!_busy) Load();
        }

        private void Load()
        {
            Profile own = SyncService.OwnProfile;
            List<ConversationRow> rows = new List<ConversationRow>();
            foreach (Conversation c in SyncService.GetArchivedConversations())
            {
                rows.Add(ConversationRow.From(c, own, SyncService.GetProfile));
            }
            List.ItemsSource = rows;
            bool empty = rows.Count == 0;
            EmptyText.Visibility = empty ? Visibility.Visible : Visibility.Collapsed;
            List.Visibility = empty ? Visibility.Collapsed : Visibility.Visible;
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private void List_ItemClick(object sender, ItemClickEventArgs e)
        {
            ConversationRow row = e.ClickedItem as ConversationRow;
            if (row != null) Nav.Go(typeof(ChatPage), row.Id);
        }

        private async void Unarchive_Click(object sender, RoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            ConversationRow row = el != null ? el.Tag as ConversationRow : null;
            if (row == null || _busy) return;
            _busy = true;
            Busy.Visibility = Visibility.Visible;
            ShowStatus("Unarchiving...", false);
            try
            {
                await VynkService.SetConversationFlagsAsync(row.Id, null, null, false, null);
                SyncService.SetFlagsLocal(row.Id, null, null, false, null);
                ShowStatus("", false);
                Load();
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
