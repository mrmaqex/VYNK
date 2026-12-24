using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Vynk.Windows.ViewModels;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Vynk.Windows.Pages;

namespace Vynk.Windows.Views
{
    /// <summary>
    /// Chats pivot: all conversations sorted by pinned, then latest activity.
    /// Rows update in place, so the 4-second sync does not rebuild the list, reset the scroll
    /// position or reload avatars while the user is looking at it.
    /// </summary>
    public partial class ChatsView : UserControl
    {
        private readonly ObservableCollection<ConversationRow> _rows = new ObservableCollection<ConversationRow>();
        private bool _subscribed;

        public ChatsView()
        {
            InitializeComponent();
            List.ItemsSource = _rows;
            Loaded += OnLoaded;
            Unloaded += OnUnloaded;
        }

        private void OnLoaded(object sender, RoutedEventArgs e)
        {
            if (!_subscribed)
            {
                _subscribed = true;
                SyncService.Synced += OnSynced;
            }
            Refresh();
        }

        private void OnUnloaded(object sender, RoutedEventArgs e)
        {
            if (_subscribed)
            {
                _subscribed = false;
                SyncService.Synced -= OnSynced;
            }
        }

        private void OnSynced(object sender, EventArgs e)
        {
            Refresh();
        }

        public void Refresh()
        {
            Profile own = SyncService.OwnProfile;
            List<Conversation> convs = SyncService.GetConversations();
            List<ConversationRow> fresh = new List<ConversationRow>();
            foreach (Conversation c in convs)
            {
                if (c.Archived) continue;
                fresh.Add(ConversationRow.From(c, own, SyncService.GetProfile));
            }

            // Remove rows that are no longer in the list.
            for (int i = _rows.Count - 1; i >= 0; i--)
            {
                bool found = false;
                foreach (ConversationRow r in fresh)
                {
                    if (r.Id == _rows[i].Id) { found = true; break; }
                }
                if (!found) _rows.RemoveAt(i);
            }

            // Update existing rows in place and insert new ones at the right position.
            for (int i = 0; i < fresh.Count; i++)
            {
                int existing = -1;
                for (int k = 0; k < _rows.Count; k++)
                {
                    if (_rows[k].Id == fresh[i].Id) { existing = k; break; }
                }
                if (existing < 0)
                {
                    _rows.Insert(i, fresh[i]);
                }
                else
                {
                    _rows[existing].UpdateFrom(fresh[i]);
                    if (existing != i) _rows.Move(existing, i);
                }
            }

            bool empty = _rows.Count == 0;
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
