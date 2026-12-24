using System;
using System.Threading.Tasks;
using Windows.UI.Xaml.Controls;

namespace Vynk.Windows.Common
{
    /// <summary>Simple ContentDialog helpers. Must be called on the UI thread.</summary>
    public static class Dialogs
    {
        public static async Task AlertAsync(string title, string message, string closeText = "ok")
        {
            try
            {
                ContentDialog d = new ContentDialog();
                d.Title = title;
                d.Content = message;
                d.PrimaryButtonText = closeText;
                await d.ShowAsync();
            }
            catch
            {
            }
        }

        public static async Task<bool> ConfirmAsync(string title, string message, string okText = "ok", string cancelText = "cancel")
        {
            try
            {
                ContentDialog d = new ContentDialog();
                d.Title = title;
                d.Content = message;
                d.PrimaryButtonText = okText;
                d.SecondaryButtonText = cancelText;
                ContentDialogResult r = await d.ShowAsync();
                return r == ContentDialogResult.Primary;
            }
            catch
            {
                return false;
            }
        }
    }
}
