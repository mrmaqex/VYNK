using System;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;

namespace Vynk.Windows.Common
{
    /// <summary>Frame navigation helpers for pages and user controls.</summary>
    public static class Nav
    {
        public static Frame Frame
        {
            get { return Window.Current.Content as Frame; }
        }

        public static bool Go(Type pageType, object parameter = null)
        {
            Frame f = Frame;
            if (f == null) return false;
            return f.Navigate(pageType, parameter);
        }

        public static void Replace(Type pageType)
        {
            Frame f = Frame;
            if (f == null) return;
            f.Navigate(pageType);
            f.BackStack.Clear();
        }

        public static void Back()
        {
            Frame f = Frame;
            if (f != null && f.CanGoBack) f.GoBack();
        }
    }
}
