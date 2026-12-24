using System;
using Windows.UI.Core;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;

namespace Vynk.Windows.Common
{
    /// <summary>Pages can implement this to handle the hardware back button before the frame does.</summary>
    public interface IBackHandler
    {
        /// <summary>Return true when the back press is handled (do not navigate back).</summary>
        bool OnBackPressed();
    }

    /// <summary>
    /// Maps the Windows Phone back button to Frame.GoBack. The handler is attached once in
    /// App.OnLaunched, so pages are plain Page classes with no custom base class.
    /// </summary>
    public static class BackButton
    {
        private static bool _attached;

        public static void Attach()
        {
            if (_attached) return;
            SystemNavigationManager manager = SystemNavigationManager.GetForCurrentView();
            if (manager == null) return;
            manager.BackRequested += OnBackRequested;
            _attached = true;
        }

        private static void OnBackRequested(object sender, BackRequestedEventArgs e)
        {
            try
            {
                Frame frame = Window.Current != null ? Window.Current.Content as Frame : null;
                if (frame == null) return;
                IBackHandler handler = frame.Content as IBackHandler;
                if (handler != null && handler.OnBackPressed())
                {
                    e.Handled = true;
                    return;
                }
                if (frame.CanGoBack)
                {
                    frame.GoBack();
                    e.Handled = true;
                }
            }
            catch
            {
            }
        }
    }
}
