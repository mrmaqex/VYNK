using System;
using Vynk.Windows.Common;
using Vynk.Windows.Services;
using Windows.ApplicationModel;
using Windows.ApplicationModel.Activation;
using Windows.ApplicationModel.Core;
using Windows.Storage;
using Windows.UI.Core;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Navigation;
using Vynk.Windows.Pages;

namespace Vynk.Windows
{
    public sealed partial class App : Application
    {
        public App()
        {
            Boot.Step("App: start");
            UnhandledException += OnUnhandledException;
            InitializeComponent();
            Boot.Step("App: App.xaml loaded");
            Suspending += OnSuspending;
            Resuming += OnResuming;
        }

        protected override void OnLaunched(LaunchActivatedEventArgs e)
        {
            Boot.Step("App: OnLaunched");
            try
            {
                AppState.RestoreSession();
                Theme.Apply(Resources);
                Boot.Step("App: theme applied");
                BackButton.Attach();
                AppState.SessionExpired += OnSessionExpired;

                Frame rootFrame = Window.Current.Content as Frame;
                if (rootFrame == null)
                {
                    rootFrame = new Frame();
                    rootFrame.NavigationFailed += OnNavigationFailed;
                    Window.Current.Content = rootFrame;
                }
                if (rootFrame.Content == null)
                {
                    if (AppState.IsLoggedIn)
                    {
                        SyncService.Start();
                        Boot.Step("App: open ShellPage");
                        rootFrame.Navigate(typeof(ShellPage));
                    }
                    else
                    {
                        Boot.Step("App: open LoginPage");
                        rootFrame.Navigate(typeof(LoginPage));
                    }
                }
                Window.Current.Activate();
                string content = rootFrame.Content != null ? rootFrame.Content.GetType().Name : "null";
                Boot.Step("App: window active, content=" + content);
            }
            catch (Exception ex)
            {
                Boot.Error("OnLaunched", ex);
                Boot.ShowError("VYNK could not start", Boot.Describe(ex));
            }
        }

        private void OnNavigationFailed(object sender, NavigationFailedEventArgs e)
        {
            string page = e.SourcePageType != null ? e.SourcePageType.FullName : "?";
            Boot.Error("Navigation to " + page + " failed", e.Exception);
            Boot.ShowError("VYNK could not open a page", "Page: " + page + "\n" + Boot.Describe(e.Exception));
        }

        /// <summary>Show and save the error text instead of closing without a message.</summary>
        private async void OnUnhandledException(object sender, UnhandledExceptionEventArgs e)
        {
            e.Handled = true;
            string text = Boot.Describe(e.Exception);
            if (!string.IsNullOrEmpty(e.Message)) text = e.Message + "\n" + text;
            Boot.Error("unhandled exception", e.Exception);
            try
            {
                StorageFile file = await ApplicationData.Current.LocalFolder.CreateFileAsync("crash.log", CreationCollisionOption.ReplaceExisting);
                await FileIO.WriteTextAsync(file, DateTimeOffset.Now.ToString() + "\n" + text);
            }
            catch
            {
            }
            Boot.ShowError("VYNK stopped with an error", text);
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
