using System;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Controls;
using Vynk.Windows.Services;
using Windows.Data.Json;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Lists blocked accounts and lets the user unblock them.</summary>
    public sealed partial class BlockedPage : Page
    {
        private bool _busy;

        public BlockedPage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            var ignore = LoadAsync();
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async Task LoadAsync()
        {
            if (_busy) return;
            _busy = true;
            Busy.Visibility = Visibility.Visible;
            ShowStatus(null, false);
            try
            {
                JsonArray arr = await VynkService.ListBlockedUsersAsync();
                BlockedList.Children.Clear();
                int count = 0;
                if (arr != null)
                {
                    foreach (IJsonValue v in arr)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        JsonObject o = v.GetObject();
                        string userId = JsonX.Str(o, "user_id");
                        if (string.IsNullOrEmpty(userId)) continue;
                        string username = JsonX.Str(o, "username");
                        string displayName = JsonX.Str(o, "display_name");
                        string avatarUrl = JsonX.Str(o, "avatar_url");
                        string name = !string.IsNullOrEmpty(displayName) ? displayName : (!string.IsNullOrEmpty(username) ? username : "VYNK user");
                        BlockedList.Children.Add(BuildRow(userId, name, string.IsNullOrEmpty(username) ? "" : "@" + username, avatarUrl));
                        count++;
                    }
                }
                EmptyText.Visibility = count == 0 ? Visibility.Visible : Visibility.Collapsed;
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
                _busy = false;
                Busy.Visibility = Visibility.Collapsed;
            }
        }

        private FrameworkElement BuildRow(string userId, string name, string handle, string avatarUrl)
        {
            Border card = new Border();
            card.Background = Theme.Brush("VynkPanelBrush");
            card.CornerRadius = new CornerRadius(6);
            card.Padding = new Thickness(12, 10, 12, 10);
            card.Margin = new Thickness(0, 0, 0, 8);

            Grid grid = new Grid();
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            AvatarControl avatar = new AvatarControl();
            avatar.Size = 44;
            avatar.DisplayName = name;
            avatar.AvatarPath = avatarUrl;
            avatar.VerticalAlignment = VerticalAlignment.Center;
            avatar.Margin = new Thickness(0, 0, 10, 0);
            Grid.SetColumn(avatar, 0);
            grid.Children.Add(avatar);

            StackPanel texts = new StackPanel();
            texts.VerticalAlignment = VerticalAlignment.Center;
            TextBlock nameText = new TextBlock();
            nameText.Text = name;
            nameText.FontSize = 15;
            nameText.FontWeight = global::Windows.UI.Text.FontWeights.SemiBold;
            nameText.Foreground = Theme.Brush("VynkForegroundBrush");
            nameText.TextTrimming = TextTrimming.CharacterEllipsis;
            nameText.MaxLines = 1;
            texts.Children.Add(nameText);
            if (!string.IsNullOrEmpty(handle))
            {
                TextBlock handleText = new TextBlock();
                handleText.Text = handle;
                handleText.FontSize = 12;
                handleText.Foreground = Theme.Brush("VynkSecondaryBrush");
                handleText.TextTrimming = TextTrimming.CharacterEllipsis;
                handleText.MaxLines = 1;
                texts.Children.Add(handleText);
            }
            Grid.SetColumn(texts, 1);
            grid.Children.Add(texts);

            Button unblock = new Button();
            unblock.Content = "unblock";
            unblock.Tag = userId;
            unblock.Padding = new Thickness(12, 8, 12, 8);
            unblock.VerticalAlignment = VerticalAlignment.Center;
            unblock.Margin = new Thickness(8, 0, 0, 0);
            unblock.Click += Unblock_Click;
            Grid.SetColumn(unblock, 2);
            grid.Children.Add(unblock);

            card.Child = grid;
            return card;
        }

        private async void Unblock_Click(object sender, RoutedEventArgs e)
        {
            Button button = sender as Button;
            if (button == null) return;
            string userId = button.Tag as string;
            if (string.IsNullOrEmpty(userId) || _busy) return;
            _busy = true;
            Busy.Visibility = Visibility.Visible;
            ShowStatus(null, false);
            try
            {
                await VynkService.BlockUserAsync(userId, false);
                SyncService.SetBlockedLocal(userId, false);
                SyncService.RequestSync();
                _busy = false;
                await LoadAsync();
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
                _busy = false;
                Busy.Visibility = Visibility.Collapsed;
            }
        }

        private void ShowStatus(string text, bool error)
        {
            StatusText.Text = text ?? "";
            StatusText.Visibility = string.IsNullOrEmpty(text) ? Visibility.Collapsed : Visibility.Visible;
            StatusText.Foreground = Theme.Brush(error ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }
    }
}
