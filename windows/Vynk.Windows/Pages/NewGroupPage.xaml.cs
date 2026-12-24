using System;
using System.Collections.Generic;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Create a group chat: pick a name and one or more contacts.</summary>
    public sealed partial class NewGroupPage : Page
    {
        private bool _creating;

        public NewGroupPage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            List<Profile> contacts = SyncService.GetContacts();
            ContactsList.ItemsSource = contacts;
            EmptyText.Visibility = contacts.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async void Create_Click(object sender, RoutedEventArgs e)
        {
            if (_creating) return;
            string name = (NameBox.Text ?? "").Trim();
            if (name.Length < 1)
            {
                ShowError("Type a name for the group.");
                return;
            }
            List<string> ids = new List<string>();
            foreach (object o in ContactsList.SelectedItems)
            {
                Profile p = o as Profile;
                if (p != null && !string.IsNullOrEmpty(p.Id)) ids.Add(p.Id);
            }
            _creating = true;
            CreateButton.IsEnabled = false;
            Busy.Visibility = Visibility.Visible;
            ShowError(null);
            try
            {
                string convId = await VynkService.CreateGroupAsync(name, ids);
                if (string.IsNullOrEmpty(convId)) throw new VynkException("The group was not created.");
                try { await SyncService.SyncNowAsync(); }
                catch { }
                Nav.Go(typeof(ChatPage), convId);
                // Back from the new chat goes to the chats list, not to this form again.
                Frame f = Nav.Frame;
                if (f != null && f.CanGoBack && f.BackStack.Count > 0 &&
                    f.BackStack[f.BackStack.Count - 1].SourcePageType == typeof(NewGroupPage))
                {
                    f.BackStack.RemoveAt(f.BackStack.Count - 1);
                }
            }
            catch (VynkException ex)
            {
                ShowError(ex.Message);
            }
            catch
            {
                ShowError("Network error. Check your connection and try again.");
            }
            finally
            {
                _creating = false;
                CreateButton.IsEnabled = true;
                Busy.Visibility = Visibility.Collapsed;
            }
        }

        private void ShowError(string message)
        {
            ErrorText.Text = message ?? "";
            ErrorText.Visibility = string.IsNullOrEmpty(message) ? Visibility.Collapsed : Visibility.Visible;
        }
    }
}
