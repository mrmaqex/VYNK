using System;
using Vynk.Windows.Common;
using Vynk.Windows.Services;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Main pivot host: chats, contacts, status, settings, with a round-button app bar.</summary>
    public sealed partial class ShellPage : Page, IBackHandler
    {
        public ShellPage()
        {
            InitializeComponent();
            BuildAppBar();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            SyncService.Start();
            BuildAppBar();
            // Coming back from the status composer or viewer: show the new or viewed statuses.
            if (RootPivot != null && RootPivot.SelectedIndex == 2 && StatusView != null)
            {
                var ignore = StatusView.RefreshAsync();
            }
        }

        public bool OnBackPressed()
        {
            if (RootPivot.SelectedIndex != 0)
            {
                RootPivot.SelectedIndex = 0;
                return true;
            }
            return false;
        }

        private void RootPivot_SelectionChanged(object sender, SelectionChangedEventArgs e)
        {
            BuildAppBar();
            if (RootPivot.SelectedIndex == 2 && StatusView != null)
            {
                var ignore = StatusView.RefreshAsync();
            }
        }

        private Button MakeCircleButton(string glyph, string tip, RoutedEventHandler click)
        {
            Button b = new Button();
            b.Style = (Style)Application.Current.Resources["CircleButtonStyle"];
            b.Margin = new Thickness(10, 0, 10, 0);
            ToolTipService.SetToolTip(b, tip);
            FontIcon icon = new FontIcon();
            icon.FontFamily = new FontFamily("Segoe MDL2 Assets");
            icon.Glyph = glyph;
            icon.FontSize = 17;
            icon.Foreground = Theme.Brush("VynkForegroundBrush");
            b.Content = icon;
            b.Click += click;
            return b;
        }

        private void BuildAppBar()
        {
            if (AppBarButtons == null) return;
            AppBarButtons.Children.Clear();
            int index = RootPivot != null ? RootPivot.SelectedIndex : 0;
            if (index == 0)
            {
                AppBarButtons.Children.Add(MakeCircleButton("\uE710", "New chat", (s, e) => Nav.Go(typeof(NewChatPage))));
                AppBarButtons.Children.Add(MakeCircleButton("\uE716", "New group", (s, e) => Nav.Go(typeof(NewGroupPage))));
                AppBarButtons.Children.Add(MakeCircleButton("\uE895", "Sync now", (s, e) => SyncService.RequestSync()));
            }
            else if (index == 1)
            {
                AppBarButtons.Children.Add(MakeCircleButton("\uE721", "Find people", (s, e) => Nav.Go(typeof(NewChatPage))));
                AppBarButtons.Children.Add(MakeCircleButton("\uE716", "New group", (s, e) => Nav.Go(typeof(NewGroupPage))));
                AppBarButtons.Children.Add(MakeCircleButton("\uE895", "Sync now", (s, e) => SyncService.RequestSync()));
            }
            else if (index == 2)
            {
                AppBarButtons.Children.Add(MakeCircleButton("\uE710", "Add status", (s, e) => Nav.Go(typeof(StatusComposerPage))));
                AppBarButtons.Children.Add(MakeCircleButton("\uE895", "Refresh status", (s, e) => { var ignore = StatusView.RefreshAsync(); }));
            }
            else
            {
                AppBarButtons.Children.Add(MakeCircleButton("\uE895", "Sync now", (s, e) => SyncService.RequestSync()));
            }
        }
    }
}
