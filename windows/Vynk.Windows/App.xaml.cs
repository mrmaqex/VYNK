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
using Vynk.Windows.Pages;

namespace Vynk.Windows
{
    public sealed partial class App : Application
    {
        public App()
        {
            UnhandledException += OnUnhandledException;
            InitializeComponent();
            Suspending += OnSuspending;
            Resuming += OnResuming;
        }

        /// <summary>Show and save the error text instead of closing without a message.</summary>
        private async void OnUnhandledException(object sender, UnhandledExceptionEventArgs e)
        {
            e.Handled = true;
            string text = "Unknown error";
            try
            {
                Exception ex = e.Exception;
                if (ex != null)
                {
                    text = ex.GetType().FullName + ": " + ex.Message;
                    Exception inner = ex.InnerException;
                    while (inner != null)
                    {
                        text += "\n-- " + inner.GetType().FullName + ": " + inner.Message;
                        inner = inner.InnerException;
                    }
                    if (!string.IsNullOrEmpty(ex.StackTrace)) text += "\n" + ex.StackTrace;
                }
                if (!string.IsNullOrEmpty(e.Message)) text += "\n" + e.Message;
            }
            catch
            {
            }
            try
            {
                StorageFile file = await ApplicationData.Current.LocalFolder.CreateFileAsync("crash.log", CreationCollisionOption.ReplaceExisting);
                await FileIO.WriteTextAsync(file, DateTimeOffset.Now.ToString() + "\n" + text);
            }
            catch
            {
            }
            try
            {
                string shown = text.Length > 700 ? text.Substring(0, 700) + "..." : text;
                await Dialogs.AlertAsync("VYNK stopped with an error", shown, "ok");
            }
            catch
            {
            }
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
