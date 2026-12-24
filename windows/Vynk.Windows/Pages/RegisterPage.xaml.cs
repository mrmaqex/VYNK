using System;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Services;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;

namespace Vynk.Windows.Pages
{
    /// <summary>Create a new VYNK account.</summary>
    public sealed partial class RegisterPage : VynkPage
    {
        private bool _busy;
        private static readonly Regex UsernamePattern = new Regex("^[a-z0-9_]{3,20}$", RegexOptions.Compiled);

        public RegisterPage()
        {
            InitializeComponent();
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private void Username_TextChanged(object sender, TextChangedEventArgs e)
        {
            string text = UsernameBox.Text ?? "";
            string lower = text.ToLowerInvariant();
            if (lower != text)
            {
                int pos = UsernameBox.SelectionStart;
                UsernameBox.Text = lower;
                UsernameBox.SelectionStart = Math.Min(pos, lower.Length);
            }
        }

        private async void Create_Click(object sender, RoutedEventArgs e)
        {
            if (_busy) return;
            string displayName = (NameBox.Text ?? "").Trim();
            string username = (UsernameBox.Text ?? "").Trim().ToLowerInvariant();
            string email = (EmailBox.Text ?? "").Trim();
            string password = PasswordBox.Password ?? "";

            if (displayName.Length == 0)
            {
                ShowError("Enter a display name.");
                return;
            }
            if (!UsernamePattern.IsMatch(username))
            {
                ShowError("Username must be 3-20 lowercase letters, numbers or _.");
                return;
            }
            if (email.Length == 0 || email.IndexOf('@') <= 0 || email.IndexOf('.') < 0)
            {
                ShowError("Enter a valid email address.");
                return;
            }
            if (password.Length < 6)
            {
                ShowError("Password must have at least 6 characters.");
                return;
            }

            SetBusy(true);
            ShowError(null);
            try
            {
                bool available = await AuthService.CheckUsernameAsync(username);
                if (!available)
                {
                    ShowError("That username is already taken.");
                    return;
                }
                SignUpResult result = await AuthService.SignUpAsync(email, username, displayName, password);
                if (result.NeedsEmailConfirmation)
                {
                    await Dialogs.AlertAsync("Check your email", "We sent a confirmation link to " + email + ". Confirm your email, then sign in.", "ok");
                    Nav.Back();
                    return;
                }
                SyncService.Reset();
                SyncService.Start();
                Nav.Replace(typeof(ShellPage));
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
                SetBusy(false);
            }
        }

        private void ShowError(string message)
        {
            ErrorText.Text = message ?? "";
            ErrorText.Visibility = string.IsNullOrEmpty(message) ? Visibility.Collapsed : Visibility.Visible;
        }

        private void SetBusy(bool busy)
        {
            _busy = busy;
            Busy.Visibility = busy ? Visibility.Visible : Visibility.Collapsed;
            CreateButton.IsEnabled = !busy;
            NameBox.IsEnabled = !busy;
            UsernameBox.IsEnabled = !busy;
            EmailBox.IsEnabled = !busy;
            PasswordBox.IsEnabled = !busy;
        }
    }
}
