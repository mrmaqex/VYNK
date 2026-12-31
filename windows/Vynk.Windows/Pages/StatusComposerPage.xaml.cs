using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices.WindowsRuntime;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Storage;
using Windows.Storage.FileProperties;
using Windows.Storage.Pickers;
using Windows.Storage.Streams;
using Windows.UI;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Media.Imaging;

namespace Vynk.Windows.Pages
{
    /// <summary>
    /// Compose a text, photo or video status. The status stays visible for 24 hours to all contacts,
    /// only selected contacts, or all contacts except selected ones.
    /// </summary>
    public sealed partial class StatusComposerPage : Page
    {
        private static readonly string[] Palette =
        {
            "#176BFF", "#00897B", "#8E44AD", "#D35400", "#C0392B", "#1F2933"
        };

        private const long MaxMediaBytes = 15L * 1024L * 1024L;

        private string _selected = "#176BFF";
        private bool _posting;
        private bool _picking;
        private byte[] _photoBytes;
        private string _photoMime = "image/jpeg";
        private string _photoExt = ".jpg";
        private StorageFile _videoFile;
        private string _videoMime = "video/mp4";
        private string _videoExt = ".mp4";
        private int _privacyIndex;
        private bool _audienceBuilt;
        private readonly HashSet<string> _audience = new HashSet<string>();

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

        private bool HasVideo
        {
            get { return _videoFile != null; }
        }

        private bool HasMedia
        {
            get { return HasPhoto || HasVideo; }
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

        // ------------------------------------------------------------------
        // Privacy / audience
        // ------------------------------------------------------------------

        private void Privacy_Changed(object sender, SelectionChangedEventArgs e)
        {
            if (AudiencePanel == null || AudienceNote == null) return;
            int idx = PrivacyBox != null && PrivacyBox.SelectedIndex > 0 ? PrivacyBox.SelectedIndex : 0;
            _privacyIndex = idx;
            bool needsList = idx != 0;
            AudiencePanel.Visibility = needsList ? Visibility.Visible : Visibility.Collapsed;
            if (idx == 1) AudienceNote.Text = "Only the selected contacts can see your status for 24 hours.";
            else if (idx == 2) AudienceNote.Text = "All your contacts except the selected ones can see your status for 24 hours.";
            else AudienceNote.Text = "Your status is visible to all your contacts for 24 hours.";
            if (needsList) BuildAudienceList();
        }

        private void BuildAudienceList()
        {
            if (AudienceList == null) return;
            if (_audienceBuilt) return;
            _audienceBuilt = true;
            AudienceList.Children.Clear();
            List<Profile> contacts = SyncService.GetContacts();
            if (contacts.Count == 0)
            {
                AudienceHint.Text = "No contacts yet. Add contacts before you choose who can see a status.";
                return;
            }
            AudienceHint.Text = "Tick the contacts for this status.";
            foreach (Profile p in contacts)
            {
                CheckBox cb = new CheckBox();
                cb.Content = p.Name + (string.IsNullOrEmpty(p.Username) ? "" : "  @" + p.Username);
                cb.Tag = p.Id;
                cb.IsChecked = _audience.Contains(p.Id);
                cb.Margin = new Thickness(0, 2, 0, 2);
                cb.Checked += Audience_Check;
                cb.Unchecked += Audience_Check;
                AudienceList.Children.Add(cb);
            }
        }

        private void Audience_Check(object sender, RoutedEventArgs e)
        {
            CheckBox cb = sender as CheckBox;
            if (cb == null) return;
            string id = cb.Tag as string;
            if (string.IsNullOrEmpty(id)) return;
            if (cb.IsChecked == true) _audience.Add(id);
            else _audience.Remove(id);
        }

        // ------------------------------------------------------------------
        // Media selection and preview
        // ------------------------------------------------------------------

        private void UpdatePhotoUi()
        {
            bool photo = HasPhoto;
            bool video = HasVideo;
            bool media = photo || video;
            if (PreviewPhoto != null) PreviewPhoto.Visibility = photo ? Visibility.Visible : Visibility.Collapsed;
            if (PreviewText != null) PreviewText.Visibility = media ? Visibility.Collapsed : Visibility.Visible;
            if (PreviewVideoPanel != null) PreviewVideoPanel.Visibility = video ? Visibility.Visible : Visibility.Collapsed;
            if (RemovePhotoButton != null) RemovePhotoButton.Visibility = media ? Visibility.Visible : Visibility.Collapsed;
            if (PhotoButton != null) PhotoButton.IsEnabled = !media && !_posting && !_picking;
            if (VideoButton != null) VideoButton.IsEnabled = !media && !_posting && !_picking;
            bool showColors = !media;
            if (ColorsLabel != null) ColorsLabel.Visibility = showColors ? Visibility.Visible : Visibility.Collapsed;
            if (ColorsPanel != null) ColorsPanel.Visibility = showColors ? Visibility.Visible : Visibility.Collapsed;
            if (InputLabel != null) InputLabel.Text = media ? "caption (optional)" : "status text";
            if (TextBox != null)
            {
                TextBox.PlaceholderText = media ? "Add a caption (optional)" : "What is on your mind?";
                int max = media ? 300 : 700;
                if (TextBox.MaxLength != max) TextBox.MaxLength = max;
            }
            if (PreviewBorder != null && media) PreviewBorder.Background = new SolidColorBrush(Color.FromArgb(255, 0, 0, 0));
            UpdatePreview();
            UpdateCounter();
        }

        private void UpdateCounter()
        {
            if (CounterText == null) return;
            int max = HasMedia ? 300 : 700;
            int len = (TextBox.Text ?? "").Trim().Length;
            CounterText.Text = len + " / " + max;
            CounterText.Foreground = Theme.Brush(len > max ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }

        private void UpdatePreview()
        {
            if (PreviewBorder == null) return;
            if (HasMedia)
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
            UpdatePhotoUi();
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
                if (buffer.Length > MaxMediaBytes)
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
                _videoFile = null;
                _photoBytes = bytes;
                _photoExt = ext;
                _photoMime = ext == ".png" ? "image/png" : "image/jpeg";
                PreviewVideoText.Text = "";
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
                UpdatePhotoUi();
            }
        }

        private async void Video_Click(object sender, RoutedEventArgs e)
        {
            if (_posting || _picking) return;
            _picking = true;
            UpdatePhotoUi();
            try
            {
                FileOpenPicker picker = new FileOpenPicker();
                picker.SuggestedStartLocation = PickerLocationId.VideosLibrary;
                picker.FileTypeFilter.Add(".mp4");
                picker.FileTypeFilter.Add(".m4v");
                picker.FileTypeFilter.Add(".3gp");
                picker.FileTypeFilter.Add(".3g2");
                StorageFile file = await picker.PickSingleFileAsync();
                if (file == null) return;
                BasicProperties props = await file.GetBasicPropertiesAsync();
                if (props.Size == 0)
                {
                    ShowError("That file is empty. Choose another video.");
                    return;
                }
                if (props.Size > (ulong)MaxMediaBytes)
                {
                    ShowError("Choose a video smaller than 15 MB.");
                    return;
                }
                string ext = Path.GetExtension(file.Name ?? "").ToLowerInvariant();
                // The statuses bucket accepts video/mp4 and video/3gpp only.
                if (ext == ".3gp" || ext == ".3g2")
                {
                    _videoMime = "video/3gpp";
                    _videoExt = ".3gp";
                }
                else
                {
                    _videoMime = "video/mp4";
                    _videoExt = ".mp4";
                }
                _photoBytes = null;
                PreviewPhoto.Source = null;
                _videoFile = file;
                PreviewVideoText.Text = "Video ready: " + (string.IsNullOrEmpty(file.Name) ? "video" : file.Name);
                ShowError(null);
                UpdatePhotoUi();
            }
            catch
            {
                ShowError("The video could not be read. Try another one.");
            }
            finally
            {
                _picking = false;
                UpdatePhotoUi();
            }
        }

        private void RemovePhoto_Click(object sender, RoutedEventArgs e)
        {
            if (_posting) return;
            _photoBytes = null;
            PreviewPhoto.Source = null;
            _videoFile = null;
            PreviewVideoText.Text = "";
            ShowError(null);
            UpdatePhotoUi();
        }

        // ------------------------------------------------------------------
        // Posting
        // ------------------------------------------------------------------

        private static async System.Threading.Tasks.Task<byte[]> ReadAllBytesAsync(StorageFile file)
        {
            IBuffer buffer = await FileIO.ReadBufferAsync(file);
            if (buffer == null || buffer.Length == 0) return null;
            byte[] bytes = new byte[(int)buffer.Length];
            using (DataReader reader = DataReader.FromBuffer(buffer))
            {
                reader.ReadBytes(bytes);
            }
            return bytes;
        }

        private async void Post_Click(object sender, RoutedEventArgs e)
        {
            if (_posting) return;
            string caption = (TextBox.Text ?? "").Trim();
            bool photo = HasPhoto;
            bool video = HasVideo;
            bool media = photo || video;
            if (!media)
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

            string privacy = _privacyIndex == 1 ? "selected" : (_privacyIndex == 2 ? "excluded" : "contacts");
            List<string> audienceIds = new List<string>(_audience);
            if (privacy == "selected" && audienceIds.Count == 0)
            {
                ShowError("Select at least one contact for this status.");
                return;
            }
            if (privacy == "excluded" && audienceIds.Count == 0) privacy = "contacts";

            _posting = true;
            PostButton.IsEnabled = false;
            PhotoButton.IsEnabled = false;
            VideoButton.IsEnabled = false;
            Busy.Visibility = Visibility.Visible;
            ShowError(null);
            try
            {
                if (media)
                {
                    Profile me = SyncService.OwnProfile;
                    string myId = me != null ? me.Id : (AppState.Session != null ? AppState.Session.UserId : null);
                    if (string.IsNullOrEmpty(myId)) throw new VynkException("Sign in again to post a status.");
                    string folder = myId + "/" + Guid.NewGuid().ToString();
                    if (photo)
                    {
                        string path = folder + "/status" + _photoExt;
                        await VynkService.UploadMediaAsync("statuses", path, _photoBytes, _photoMime);
                        await VynkService.CreatePhotoStatusAsync(path, _photoMime, caption, privacy, audienceIds);
                    }
                    else
                    {
                        byte[] videoBytes = await ReadAllBytesAsync(_videoFile);
                        if (videoBytes == null || videoBytes.Length == 0) throw new VynkException("Could not read the video.");
                        if (videoBytes.Length > MaxMediaBytes) throw new VynkException("Choose a video smaller than 15 MB.");
                        string path = folder + "/status" + _videoExt;
                        await VynkService.UploadMediaAsync("statuses", path, videoBytes, _videoMime);
                        await VynkService.CreateVideoStatusAsync(path, _videoMime, caption, null, privacy, audienceIds);
                    }
                }
                else
                {
                    await VynkService.CreateTextStatusAsync(caption, _selected, privacy, audienceIds);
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
                Busy.Visibility = Visibility.Collapsed;
                UpdatePhotoUi();
            }
        }

        private void ShowError(string message)
        {
            ErrorText.Text = message ?? "";
            ErrorText.Visibility = string.IsNullOrEmpty(message) ? Visibility.Collapsed : Visibility.Visible;
        }
    }
}
