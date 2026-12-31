using System;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Services;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;

namespace Vynk.Windows.Pages
{
    /// <summary>Forgotten password: ask for a code by email, then set a new password.</summary>
    public sealed partial class ForgotPasswordPage : Page
    {
        private bool _busy;

        public ForgotPasswordPage()
        {
            InitializeComponent();
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async void SendCode_Click(object sender, RoutedEventArgs e)
        {
            if (_busy) return;
            string email = (EmailBox.Text ?? "").Trim();
            if (email.Length == 0 || email.IndexOf('@') <= 0)
            {
                ShowStatus("Enter your email address.", true);
                return;
            }
            SetBusy(true);
            ShowStatus("Sending...", false);
            try
            {
                await AuthService.RecoverAsync(email);
                ShowStatus("Code sent. Check your email.", false);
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
                SetBusy(false);
            }
        }

        private async void Reset_Click(object sender, RoutedEventArgs e)
        {
            await ResetAsync();
        }

        private async Task ResetAsync()
        {
            if (_busy) return;
            string email = (EmailBox.Text ?? "").Trim();
            string code = (CodeBox.Text ?? "").Trim();
            string password = NewPasswordBox.Password ?? "";
            string repeat = ConfirmPasswordBox.Password ?? "";
            if (email.Length == 0 || email.IndexOf('@') <= 0)
            {
                ShowStatus("Enter your email address.", true);
                return;
            }
            if (code.Length == 0)
            {
                ShowStatus("Enter the recovery code from your email.", true);
                return;
            }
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
            SetBusy(true);
            ShowStatus("Resetting...", false);
            try
            {
                await AuthService.CompleteRecoveryAsync(email, code, password);
                SyncService.Reset();
                SyncService.Start();
                Nav.Replace(typeof(ShellPage));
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
                SetBusy(false);
            }
        }

        private void ShowStatus(string text, bool error)
        {
            StatusText.Text = text ?? "";
            StatusText.Visibility = string.IsNullOrEmpty(text) ? Visibility.Collapsed : Visibility.Visible;
            StatusText.Foreground = Theme.Brush(error ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }

        private void SetBusy(bool busy)
        {
            _busy = busy;
            Busy.Visibility = busy ? Visibility.Visible : Visibility.Collapsed;
            SendCodeButton.IsEnabled = !busy;
            ResetButton.IsEnabled = !busy;
            EmailBox.IsEnabled = !busy;
            CodeBox.IsEnabled = !busy;
            NewPasswordBox.IsEnabled = !busy;
            ConfirmPasswordBox.IsEnabled = !busy;
        }
    }
}
