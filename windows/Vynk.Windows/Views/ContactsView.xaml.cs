using System;
using System.Collections.Generic;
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
        public ContactsView()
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
            List<Profile> contacts = SyncService.GetContacts();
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
