using Windows.UI.Core;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Common
{
    /// <summary>Page base class that maps the Windows Phone back button to Frame.GoBack.</summary>
    public class VynkPage : Page
    {
        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            SystemNavigationManager.GetForCurrentView().BackRequested += OnBackRequested;
        }

        protected override void OnNavigatedFrom(NavigationEventArgs e)
        {
            SystemNavigationManager.GetForCurrentView().BackRequested -= OnBackRequested;
            base.OnNavigatedFrom(e);
        }

        private void OnBackRequested(object sender, BackRequestedEventArgs e)
        {
            if (HandleBack()) e.Handled = true;
        }

        /// <summary>Return true when the back press was handled (default: go back in the frame).</summary>
        protected virtual bool HandleBack()
        {
            if (Frame != null && Frame.CanGoBack)
            {
                Frame.GoBack();
                return true;
            }
            return false;
        }
    }
}
