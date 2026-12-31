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
    /// <summary>Sign in with email and password.</summary>
    public sealed partial class LoginPage : Page, IBackHandler
    {
        private bool _busy;

        public LoginPage()
        {
            InitializeComponent();
            VersionText.Text = "VYNK " + AppState.AppVersion + " · Windows 10 Mobile";
        }

        // The login page is the root: a back press should not return to the shell.
        public bool OnBackPressed()
        {
            return true;
        }

        private async void SignIn_Click(object sender, RoutedEventArgs e)
        {
            await SignInAsync();
        }

        private async void Password_KeyDown(object sender, KeyRoutedEventArgs e)
        {
            if (e.Key == VirtualKey.Enter)
            {
                e.Handled = true;
                await SignInAsync();
            }
        }

        private async Task SignInAsync()
        {
            if (_busy) return;
            string email = (EmailBox.Text ?? "").Trim();
            string password = PasswordBox.Password ?? "";
            if (email.Length == 0 || email.IndexOf('@') <= 0)
            {
                ShowError("Enter your email address.");
                return;
            }
            if (password.Length == 0)
            {
                ShowError("Enter your password.");
                return;
            }
            SetBusy(true);
            ShowError(null);
            try
            {
                await AuthService.LoginAsync(email, password);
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

        private void Create_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(RegisterPage));
        }

        private void Forgot_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(ForgotPasswordPage));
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
            SignInButton.IsEnabled = !busy;
            EmailBox.IsEnabled = !busy;
            PasswordBox.IsEnabled = !busy;
        }
    }
}
