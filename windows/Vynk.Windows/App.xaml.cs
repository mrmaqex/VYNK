using System;
using Vynk.Windows.Common;
using Vynk.Windows.Services;
using Windows.ApplicationModel;
using Windows.ApplicationModel.Activation;
using Windows.ApplicationModel.Core;
using Windows.UI.Core;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Vynk.Windows.Pages;

namespace Vynk.Windows
{
    public sealed partial class App : Application
    {
        public App()
        {
            InitializeComponent();
            Suspending += OnSuspending;
            Resuming += OnResuming;
        }

        protected override void OnLaunched(LaunchActivatedEventArgs e)
        {
            AppState.RestoreSession();
            Theme.Apply(Resources);
            AppState.SessionExpired += OnSessionExpired;

            Frame rootFrame = Window.Current.Content as Frame;
            if (rootFrame == null)
            {
                rootFrame = new Frame();
                Window.Current.Content = rootFrame;
            }
            if (rootFrame.Content == null)
            {
                if (AppState.IsLoggedIn)
                {
                    SyncService.Start();
                    rootFrame.Navigate(typeof(ShellPage));
                }
                else
                {
                    rootFrame.Navigate(typeof(LoginPage));
                }
            }
            Window.Current.Activate();
        }

        private void OnSessionExpired(object sender, EventArgs e)
        {
            try
            {
                var ignore = CoreApplication.MainView.CoreWindow.Dispatcher.RunAsync(CoreDispatcherPriority.Normal, () =>
                {
                    try
                    {
                        SyncService.Reset();
                        Frame frame = Window.Current.Content as Frame;
                        if (frame != null && !(frame.Content is LoginPage))
                        {
                            frame.Navigate(typeof(LoginPage));
                            frame.BackStack.Clear();
                        }
                    }
                    catch
                    {
                    }
                });
            }
            catch
            {
            }
        }

        private void OnSuspending(object sender, SuspendingEventArgs e)
        {
            SyncService.Stop();
        }

        private void OnResuming(object sender, object e)
        {
            if (AppState.IsLoggedIn) SyncService.Start();
        }
    }
}
