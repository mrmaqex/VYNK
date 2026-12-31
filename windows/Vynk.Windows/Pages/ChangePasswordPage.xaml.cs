using System;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Services;
using Windows.System;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Input;

namespace Vynk.Windows.Pages
{
    /// <summary>Changes the password of the signed-in account.</summary>
    public sealed partial class ChangePasswordPage : Page
    {
        private bool _busy;

        public ChangePasswordPage()
        {
            InitializeComponent();
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async void Confirm_KeyDown(object sender, KeyRoutedEventArgs e)
        {
            if (e.Key == VirtualKey.Enter)
            {
                e.Handled = true;
                await SaveAsync();
            }
        }

        private async void Save_Click(object sender, RoutedEventArgs e)
        {
            await SaveAsync();
        }

        private async Task SaveAsync()
        {
            if (_busy) return;
            string password = NewPasswordBox.Password ?? "";
            string repeat = ConfirmPasswordBox.Password ?? "";
            if (password.Length < 6)
            {
                ShowStatus("Password must have at least 6 characters.", true);
                return;
            }
            if (password != repeat)
            {
                ShowStatus("The passwords do not match.", true);
                return;
            }
            _busy = true;
            SaveButton.IsEnabled = false;
            Busy.Visibility = Visibility.Visible;
            ShowStatus("Saving...", false);
            try
            {
                await AuthService.ChangePasswordAsync(password);
                NewPasswordBox.Password = "";
                ConfirmPasswordBox.Password = "";
                ShowStatus("Password changed.", false);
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
