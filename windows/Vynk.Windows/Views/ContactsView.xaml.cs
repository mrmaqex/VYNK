using System;
using System.Collections.Generic;
using System.Text;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Vynk.Windows.Pages;

namespace Vynk.Windows.Views
{
    /// <summary>Contacts pivot: people saved as contacts, sorted by name.</summary>
    public partial class ContactsView : UserControl
    {
        private bool _subscribed;
        private string _signature = "";

        public ContactsView()
        {
            InitializeComponent();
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
            List<Profile> contacts = SyncService.GetContacts();
            StringBuilder sb = new StringBuilder();
            foreach (Profile p in contacts)
            {
                sb.Append(p.Id).Append('|').Append(p.Name).Append('|').Append(p.Username).Append('|')
                  .Append(p.AvatarUrl).Append('|').Append(p.IsOnline == true ? '1' : '0')
                  .Append(p.IsContact ? '1' : '0').Append(p.IsFavorite ? '1' : '0').Append('\n');
            }
            // The 4-second sync usually returns the same contacts; keep the list stable then.
            string signature = sb.ToString();
            if (signature == _signature) return;
            _signature = signature;
            List.ItemsSource = contacts;
            bool empty = contacts.Count == 0;
            EmptyPanel.Visibility = empty ? Visibility.Visible : Visibility.Collapsed;
            List.Visibility = empty ? Visibility.Collapsed : Visibility.Visible;
        }

        private void List_ItemClick(object sender, ItemClickEventArgs e)
        {
            Profile p = e.ClickedItem as Profile;
            if (p != null) Nav.Go(typeof(ProfilePage), p.Id);
        }
    }
}
