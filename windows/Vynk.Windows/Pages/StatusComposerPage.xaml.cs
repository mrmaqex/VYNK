using System;
using Vynk.Windows.Common;
using Vynk.Windows.Services;
using Windows.UI;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;

namespace Vynk.Windows.Pages
{
    /// <summary>Compose a text status with a background colour. Photos and videos are supported by the server, not in this version.</summary>
    public sealed partial class StatusComposerPage : VynkPage
    {
        private static readonly string[] Palette =
        {
            "#176BFF", "#00897B", "#8E44AD", "#D35400", "#C0392B", "#1F2933"
        };

        private string _selected = "#176BFF";
        private bool _posting;

        public StatusComposerPage()
        {
            InitializeComponent();
            BuildColorButtons();
            UpdatePreview();
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private void BuildColorButtons()
        {
            ColorsPanel.Children.Clear();
            foreach (string hex in Palette)
            {
                Button b = new Button();
                b.Style = (Style)Application.Current.Resources["SwatchButtonStyle"];
                b.Width = 40;
                b.Height = 40;
                b.Padding = new Thickness(0);
                b.Margin = new Thickness(0, 0, 10, 0);
                b.MinWidth = 0;
                b.Background = new SolidColorBrush(Format.ParseHex(hex, Theme.Accent));
                b.BorderBrush = Theme.Brush("VynkForegroundBrush");
                b.BorderThickness = hex == _selected ? new Thickness(3) : new Thickness(1);
                b.Tag = hex;
                ToolTipService.SetToolTip(b, hex);
                b.Click += Color_Click;
                ColorsPanel.Children.Add(b);
            }
        }

        private void Color_Click(object sender, RoutedEventArgs e)
        {
            Button b = sender as Button;
            if (b == null) return;
            _selected = (string)b.Tag ?? "#176BFF";
            int i = 0;
            foreach (string hex in Palette)
            {
                if (i < ColorsPanel.Children.Count)
                {
                    Button cb = ColorsPanel.Children[i] as Button;
                    if (cb != null) cb.BorderThickness = hex == _selected ? new Thickness(3) : new Thickness(1);
                }
                i++;
            }
            UpdatePreview();
        }

        private void Text_Changed(object sender, TextChangedEventArgs e)
        {
            UpdatePreview();
        }

        private void UpdatePreview()
        {
            Color bg = Format.ParseHex(_selected, Theme.Accent);
            PreviewBorder.Background = new SolidColorBrush(bg);
            PreviewText.Foreground = new SolidColorBrush(ContrastFor(bg));
            string text = (TextBox.Text ?? "").Trim();
            PreviewText.Text = text.Length == 0 ? "Your status text appears here." : text;
        }

        private static Color ContrastFor(Color c)
        {
            int lum = (int)(0.299 * c.R + 0.587 * c.G + 0.114 * c.B);
            return lum > 165 ? Color.FromArgb(255, 0, 0, 0) : Color.FromArgb(255, 255, 255, 255);
        }

        private async void Post_Click(object sender, RoutedEventArgs e)
        {
            if (_posting) return;
            string body = (TextBox.Text ?? "").Trim();
            if (body.Length == 0)
            {
                ShowError("Write something for your status first.");
                return;
            }
            _posting = true;
            PostButton.IsEnabled = false;
            Busy.Visibility = Visibility.Visible;
            ShowError(null);
            try
            {
                await VynkService.CreateTextStatusAsync(body, _selected);
                Nav.Back();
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
                _posting = false;
                PostButton.IsEnabled = true;
                Busy.Visibility = Visibility.Collapsed;
            }
        }

        private void ShowError(string message)
        {
            ErrorText.Text = message ?? "";
            ErrorText.Visibility = string.IsNullOrEmpty(message) ? Visibility.Collapsed : Visibility.Visible;
        }
    }
}
