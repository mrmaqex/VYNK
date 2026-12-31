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
    /// position or reload avatars while the user is looking at it. Each row has pin, mute,
    /// archive and read/unread actions; archived chats live on their own page.
    /// </summary>
    public partial class ChatsView : UserControl
    {
        private readonly ObservableCollection<ConversationRow> _rows = new ObservableCollection<ConversationRow>();
        private bool _subscribed;
        private string _query = "";
        private bool _busy;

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
            string q = (_query ?? "").Trim();
            List<ConversationRow> fresh = new List<ConversationRow>();
            foreach (Conversation c in convs)
            {
                if (c.Archived) continue;
                ConversationRow row = ConversationRow.From(c, own, SyncService.GetProfile);
                if (q.Length > 0)
                {
                    bool match = (row.Title ?? "").IndexOf(q, StringComparison.OrdinalIgnoreCase) >= 0 ||
                                 (row.Preview ?? "").IndexOf(q, StringComparison.OrdinalIgnoreCase) >= 0;
                    if (!match) continue;
                }
                fresh.Add(row);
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

            int archived = SyncService.GetArchivedConversations().Count;
            ArchivedButton.Content = archived == 0 ? "archived chats" : (archived == 1 ? "archived chats (1)" : "archived chats (" + archived + ")");

            bool empty = _rows.Count == 0;
            EmptyPanel.Visibility = empty ? Visibility.Visible : Visibility.Collapsed;
            List.Visibility = empty ? Visibility.Collapsed : Visibility.Visible;
            if (empty)
            {
                bool searching = q.Length > 0;
                EmptyTitle.Text = searching ? "no matches" : "no chats yet";
                EmptyDesc.Text = searching ? "No chat name or message preview matches your search." : "Tap the + button to find people and start a chat.";
            }
        }

        private void SearchBox_TextChanged(object sender, TextChangedEventArgs e)
        {
            _query = SearchBox.Text ?? "";
            Refresh();
        }

        private void Archived_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(ArchivedPage));
        }

        private void List_ItemClick(object sender, ItemClickEventArgs e)
        {
            ConversationRow row = e.ClickedItem as ConversationRow;
            if (row != null) Nav.Go(typeof(ChatPage), row.Id);
        }

        private void RowMore_Click(object sender, RoutedEventArgs e)
        {
            FrameworkElement el = sender as FrameworkElement;
            ConversationRow row = el != null ? el.Tag as ConversationRow : null;
            if (row == null || el == null) return;
            Conversation c = SyncService.GetConversation(row.Id) ?? row.Conv;
            if (c == null) return;
            MenuFlyout flyout = new MenuFlyout();
            string id = row.Id;

            MenuFlyoutItem pin = new MenuFlyoutItem();
            pin.Text = c.Pinned ? "unpin" : "pin to top";
            bool pinTo = !c.Pinned;
            pin.Click += (s, args) => { var ignore = RunFlagAsync(id, pinTo ? (bool?)true : false, null, null, null, "Chat action"); };
            flyout.Items.Add(pin);

            MenuFlyoutItem mute = new MenuFlyoutItem();
            mute.Text = c.Muted ? "unmute" : "mute";
            bool muteTo = !c.Muted;
            mute.Click += (s, args) => { var ignore = RunFlagAsync(id, null, muteTo, null, null, "Chat action"); };
            flyout.Items.Add(mute);

            MenuFlyoutItem archive = new MenuFlyoutItem();
            archive.Text = "archive";
            archive.Click += (s, args) => { var ignore = RunFlagAsync(id, null, null, true, null, "Chat action"); };
            flyout.Items.Add(archive);

            bool unreadNow = c.UnreadCount > 0 && !c.MarkedUnread;
            MenuFlyoutItem unread = new MenuFlyoutItem();
            unread.Text = unreadNow ? "mark as read" : "mark as unread";
            if (unreadNow)
            {
                unread.Click += async (s, args) =>
                {
                    if (_busy) return;
                    _busy = true;
                    try
                    {
                        await VynkService.AckConversationAsync(id, true);
                        SyncService.ClearUnreadLocal(id);
                        SyncService.RequestSync();
                        Refresh();
                    }
                    catch (VynkException ex)
                    {
                        await Dialogs.AlertAsync("Chat action", ex.Message, "ok");
                    }
                    catch
                    {
                        await Dialogs.AlertAsync("Chat action", "Network error. Check your connection and try again.", "ok");
                    }
                    finally
                    {
                        _busy = false;
                    }
                };
            }
            else
            {
                unread.Click += (s, args) => { var ignore = RunFlagAsync(id, null, null, null, true, "Chat action"); };
            }
            flyout.Items.Add(unread);

            flyout.ShowAt(el);
        }

        /// <summary>Sends one flag change to the server, then updates the local cache and list.</summary>
        private async System.Threading.Tasks.Task RunFlagAsync(string id, bool? mute, bool? pin, bool? archive, bool? unread, string title)
        {
            if (_busy) return;
            _busy = true;
            try
            {
                await VynkService.SetConversationFlagsAsync(id, mute, pin, archive, unread);
                SyncService.SetFlagsLocal(id, mute, pin, archive, unread);
                Refresh();
            }
            catch (VynkException ex)
            {
                await Dialogs.AlertAsync(title, ex.Message, "ok");
            }
            catch
            {
                await Dialogs.AlertAsync(title, "Network error. Check your connection and try again.", "ok");
            }
            finally
            {
                _busy = false;
            }
        }
    }
}
