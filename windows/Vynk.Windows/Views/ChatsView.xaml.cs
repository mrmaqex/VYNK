using System;
using System.Collections.Generic;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Vynk.Windows.ViewModels;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Vynk.Windows.Pages;

namespace Vynk.Windows.Views
{
    /// <summary>Chats pivot: all conversations sorted by pinned, then latest activity.</summary>
    public partial class ChatsView : UserControl
    {
        public ChatsView()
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
            Profile own = SyncService.OwnProfile;
            List<Conversation> convs = SyncService.GetConversations();
            List<ConversationRow> rows = new List<ConversationRow>();
            foreach (Conversation c in convs)
            {
                if (c.Archived) continue;
                rows.Add(ConversationRow.From(c, own, SyncService.GetProfile));
            }
            List.ItemsSource = rows;
            bool empty = rows.Count == 0;
            EmptyPanel.Visibility = empty ? Visibility.Visible : Visibility.Collapsed;
            List.Visibility = empty ? Visibility.Collapsed : Visibility.Visible;
        }

        private void List_ItemClick(object sender, ItemClickEventArgs e)
        {
            ConversationRow row = e.ClickedItem as ConversationRow;
            if (row != null) Nav.Go(typeof(ChatPage), row.Id);
        }
    }
}
