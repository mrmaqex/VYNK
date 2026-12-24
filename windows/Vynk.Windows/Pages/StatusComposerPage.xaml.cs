using System;
using System.IO;
using System.Runtime.InteropServices.WindowsRuntime;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Storage;
using Windows.Storage.Pickers;
using Windows.Storage.Streams;
using Windows.UI;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Media.Imaging;

namespace Vynk.Windows.Pages
{
    /// <summary>Compose a text or photo status. It stays visible to contacts for 24 hours.</summary>
    public sealed partial class StatusComposerPage : Page
    {
        private static readonly string[] Palette =
        {
            "#176BFF", "#00897B", "#8E44AD", "#D35400", "#C0392B", "#1F2933"
        };

        private const long MaxPhotoBytes = 15L * 1024L * 1024L;

        private string _selected = "#176BFF";
        private bool _posting;
        private bool _picking;
        private byte[] _photoBytes;
        private string _photoMime = "image/jpeg";
        private string _photoExt = ".jpg";

        public StatusComposerPage()
        {
            InitializeComponent();
            BuildColorButtons();
            UpdatePhotoUi();
        }

        private bool HasPhoto
        {
            get { return _photoBytes != null && _photoBytes.Length > 0; }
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
            UpdateCounter();
        }

        private void UpdatePhotoUi()
        {
            bool photo = HasPhoto;
            PreviewPhoto.Visibility = photo ? Visibility.Visible : Visibility.Collapsed;
            PreviewText.Visibility = photo ? Visibility.Collapsed : Visibility.Visible;
            RemovePhotoButton.Visibility = photo ? Visibility.Visible : Visibility.Collapsed;
            PhotoButton.IsEnabled = !photo && !_posting;
            ColorsLabel.Visibility = photo ? Visibility.Collapsed : Visibility.Visible;
            ColorsPanel.Visibility = photo ? Visibility.Collapsed : Visibility.Visible;
            InputLabel.Text = photo ? "caption (optional)" : "status text";
            TextBox.PlaceholderText = photo ? "Add a caption (optional)" : "What is on your mind?";
            TextBox.MaxLength = photo ? 300 : 700;
            if (photo) PreviewBorder.Background = new SolidColorBrush(Color.FromArgb(255, 0, 0, 0));
            UpdatePreview();
            UpdateCounter();
        }

        private void UpdateCounter()
        {
            int max = HasPhoto ? 300 : 700;
            int len = (TextBox.Text ?? "").Trim().Length;
            CounterText.Text = len + " / " + max;
            CounterText.Foreground = Theme.Brush(len > max ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }

        private void UpdatePreview()
        {
            if (HasPhoto)
            {
                PreviewBorder.Background = new SolidColorBrush(Color.FromArgb(255, 0, 0, 0));
                return;
            }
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

        private async void Photo_Click(object sender, RoutedEventArgs e)
        {
            if (_posting || _picking) return;
            _picking = true;
            try
            {
                FileOpenPicker picker = new FileOpenPicker();
                picker.SuggestedStartLocation = PickerLocationId.PicturesLibrary;
                picker.FileTypeFilter.Add(".jpg");
                picker.FileTypeFilter.Add(".jpeg");
                picker.FileTypeFilter.Add(".png");
                StorageFile file = await picker.PickSingleFileAsync();
                if (file == null) return;
                IBuffer buffer = await FileIO.ReadBufferAsync(file);
                if (buffer.Length == 0)
                {
                    ShowError("That file is empty. Choose another photo.");
                    return;
                }
                if (buffer.Length > MaxPhotoBytes)
                {
                    ShowError("Choose a photo smaller than 15 MB.");
                    return;
                }
                byte[] bytes = new byte[(int)buffer.Length];
                using (DataReader reader = DataReader.FromBuffer(buffer))
                {
                    reader.ReadBytes(bytes);
                }
                string ext = Path.GetExtension(file.Name ?? "").ToLowerInvariant();
                if (ext != ".png") ext = ".jpg";
                BitmapImage bmp = new BitmapImage();
                bmp.DecodePixelWidth = 900;
                using (InMemoryRandomAccessStream stream = new InMemoryRandomAccessStream())
                {
                    await stream.WriteAsync(bytes.AsBuffer());
                    stream.Seek(0);
                    await bmp.SetSourceAsync(stream);
                }
                _photoBytes = bytes;
                _photoExt = ext;
                _photoMime = ext == ".png" ? "image/png" : "image/jpeg";
                PreviewPhoto.Source = bmp;
                ShowError(null);
                UpdatePhotoUi();
            }
            catch
            {
                ShowError("The photo could not be read. Try another one.");
            }
            finally
            {
                _picking = false;
            }
        }

        private void RemovePhoto_Click(object sender, RoutedEventArgs e)
        {
            if (_posting) return;
            _photoBytes = null;
            PreviewPhoto.Source = null;
            ShowError(null);
            UpdatePhotoUi();
        }

        private async void Post_Click(object sender, RoutedEventArgs e)
        {
            if (_posting) return;
            string caption = (TextBox.Text ?? "").Trim();
            bool photo = HasPhoto;
            if (!photo)
            {
                if (caption.Length == 0)
                {
                    ShowError("Write something for your status first.");
                    return;
                }
                if (caption.Length > 700)
                {
                    ShowError("Text statuses can have up to 700 characters.");
                    return;
                }
            }
            else if (caption.Length > 300)
            {
                ShowError("Captions can have up to 300 characters.");
                return;
            }
            _posting = true;
            PostButton.IsEnabled = false;
            PhotoButton.IsEnabled = false;
            Busy.Visibility = Visibility.Visible;
            ShowError(null);
            try
            {
                if (photo)
                {
                    Profile me = SyncService.OwnProfile;
                    string myId = me != null ? me.Id : (AppState.Session != null ? AppState.Session.UserId : null);
                    if (string.IsNullOrEmpty(myId)) throw new VynkException("Sign in again to post a status.");
                    string path = myId + "/" + Guid.NewGuid().ToString() + "/status" + _photoExt;
                    await VynkService.UploadMediaAsync("statuses", path, _photoBytes, _photoMime);
                    await VynkService.CreatePhotoStatusAsync(path, _photoMime, caption);
                }
                else
                {
                    await VynkService.CreateTextStatusAsync(caption, _selected);
                }
                try { await SyncService.SyncNowAsync(); }
                catch { }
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
                PhotoButton.IsEnabled = !HasPhoto;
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
