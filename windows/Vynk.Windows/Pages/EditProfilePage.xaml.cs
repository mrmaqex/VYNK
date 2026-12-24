using System;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices.WindowsRuntime;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Storage;
using Windows.Storage.Pickers;
using Windows.Storage.Streams;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media.Imaging;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Change my display name, bio and profile photo.</summary>
    public sealed partial class EditProfilePage : Page
    {
        private const long MaxAvatarBytes = 2L * 1024L * 1024L;

        private byte[] _avatarBytes;
        private string _avatarMime;
        private string _avatarExt;
        private bool _picking;
        private bool _saving;

        public EditProfilePage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            Profile me = SyncService.OwnProfile;
            if (me != null)
            {
                NameBox.Text = string.IsNullOrEmpty(me.DisplayName) ? (me.Username ?? "") : me.DisplayName;
                BioBox.Text = me.Bio ?? "";
                Avatar.DisplayName = me.Name;
                Avatar.AvatarPath = me.AvatarUrl;
            }
            else
            {
                SessionData s = AppState.Session;
                NameBox.Text = s != null && s.DisplayName != null ? s.DisplayName : "";
                Avatar.DisplayName = NameBox.Text.Length > 0 ? NameBox.Text : "Me";
                Avatar.AvatarPath = null;
            }
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private async void Photo_Click(object sender, RoutedEventArgs e)
        {
            if (_picking || _saving) return;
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
                if (buffer.Length > MaxAvatarBytes)
                {
                    ShowError("Choose a photo smaller than 2 MB.");
                    return;
                }
                byte[] bytes = new byte[(int)buffer.Length];
                using (DataReader reader = DataReader.FromBuffer(buffer))
                {
                    reader.ReadBytes(bytes);
                }
                string ext = Path.GetExtension(file.Name ?? "").ToLowerInvariant();
                if (ext != ".png") ext = ".jpg";
                BitmapImage preview = new BitmapImage();
                preview.DecodePixelWidth = 240;
                using (InMemoryRandomAccessStream stream = new InMemoryRandomAccessStream())
                {
                    await stream.WriteAsync(bytes.AsBuffer());
                    stream.Seek(0);
                    await preview.SetSourceAsync(stream);
                }
                _avatarBytes = bytes;
                _avatarExt = ext;
                _avatarMime = ext == ".png" ? "image/png" : "image/jpeg";
                PhotoPreview.Source = preview;
                PhotoPreview.Visibility = Visibility.Visible;
                Avatar.Visibility = Visibility.Collapsed;
                ShowError(null);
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

        private async void Save_Click(object sender, RoutedEventArgs e)
        {
            if (_saving) return;
            string name = (NameBox.Text ?? "").Trim();
            if (name.Length < 1)
            {
                ShowError("Type a display name.");
                return;
            }
            string bio = (BioBox.Text ?? "").Trim();
            if (bio.Length > 200)
            {
                ShowError("Keep the bio under 200 characters.");
                return;
            }
            _saving = true;
            SaveButton.IsEnabled = false;
            Busy.Visibility = Visibility.Visible;
            ShowError(null);
            try
            {
                string avatarPath = null;
                if (_avatarBytes != null && _avatarBytes.Length > 0)
                {
                    Profile me = SyncService.OwnProfile;
                    string myId = me != null ? me.Id : (AppState.Session != null ? AppState.Session.UserId : null);
                    if (string.IsNullOrEmpty(myId)) throw new VynkException("Sign in again to change your photo.");
                    // A new file name per photo keeps the old picture from showing from a cache.
                    avatarPath = myId + "/avatar_" + DateTimeOffset.UtcNow.ToString("yyyyMMddHHmmss", CultureInfo.InvariantCulture) + _avatarExt;
                    await VynkService.UploadMediaAsync("avatars", avatarPath, _avatarBytes, _avatarMime);
                }
                await VynkService.UpdateMyProfileAsync(name, bio, avatarPath);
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
                _saving = false;
                SaveButton.IsEnabled = true;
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
