using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Windows.Storage;
using Windows.Storage.Streams;
using Windows.UI.Xaml.Media.Imaging;

namespace Vynk.Windows.Services
{
    /// <summary>Downloads media into the app's local cache and decodes images for the UI.</summary>
    public static class MediaCache
    {
        private static readonly Dictionary<string, BitmapImage> ImageCache = new Dictionary<string, BitmapImage>();
        private static StorageFolder _cacheFolder;

        private static async Task<StorageFolder> CacheFolderAsync()
        {
            if (_cacheFolder == null)
            {
                _cacheFolder = await ApplicationData.Current.LocalFolder.CreateFolderAsync("cache", CreationCollisionOption.OpenIfExists);
            }
            return _cacheFolder;
        }

        private static string SafeName(string path)
        {
            if (string.IsNullOrEmpty(path)) return "file";
            string s = path.Replace('/', '_').Replace('\\', '_').Replace(':', '_');
            if (s.Length > 120) s = s.Substring(s.Length - 120);
            return s;
        }

        /// <summary>Returns a cached or downloaded bitmap. Call from the UI thread.</summary>
        public static async Task<BitmapImage> GetImageAsync(string bucket, string path, int decodeWidth)
        {
            if (string.IsNullOrEmpty(path)) return null;
            string key = bucket + "|" + path + "|" + decodeWidth;
            lock (ImageCache)
            {
                BitmapImage cached;
                if (ImageCache.TryGetValue(key, out cached)) return cached;
            }
            StorageFolder folder = await CacheFolderAsync();
            string fileName = SafeName(path);
            StorageFile file = null;
            try { file = await folder.GetFileAsync(fileName); }
            catch { file = null; }
            if (file == null)
            {
                byte[] data = await VynkService.DownloadMediaAsync(bucket, path);
                if (data == null || data.Length == 0) throw new Exception("empty file");
                file = await folder.CreateFileAsync(fileName, CreationCollisionOption.ReplaceExisting);
                await FileIO.WriteBytesAsync(file, data);
            }
            BitmapImage bmp = new BitmapImage();
            if (decodeWidth > 0) bmp.DecodePixelWidth = decodeWidth;
            using (IRandomAccessStream stream = await file.OpenAsync(FileAccessMode.Read))
            {
                await bmp.SetSourceAsync(stream);
            }
            // Keep decoded avatars in memory. Large photos and status images decode from the
            // cached file each time, which keeps memory use low on the phone.
            if (decodeWidth > 0 && decodeWidth <= 240)
            {
                lock (ImageCache) { ImageCache[key] = bmp; }
            }
            return bmp;
        }

        /// <summary>Returns a local cache file for audio or other media, downloading it once.</summary>
        public static async Task<StorageFile> GetMediaFileAsync(string bucket, string path)
        {
            StorageFolder folder = await CacheFolderAsync();
            string fileName = SafeName(path);
            try { return await folder.GetFileAsync(fileName); }
            catch { }
            byte[] data = await VynkService.DownloadMediaAsync(bucket, path);
            if (data == null || data.Length == 0) throw new Exception("empty file");
            StorageFile file = await folder.CreateFileAsync(fileName, CreationCollisionOption.ReplaceExisting);
            await FileIO.WriteBytesAsync(file, data);
            return file;
        }

        /// <summary>Builds an ms-appdata URI for a file in the local folder (used by MediaElement).</summary>
        public static Uri LocalUri(StorageFile file)
        {
            string root = ApplicationData.Current.LocalFolder.Path;
            string p = file.Path ?? "";
            if (p.StartsWith(root, StringComparison.OrdinalIgnoreCase)) p = p.Substring(root.Length);
            p = p.TrimStart('\\', '/').Replace('\\', '/');
            return new Uri("ms-appdata:///local/" + p);
        }

        public static StorageFolder CacheFolder
        {
            get { return _cacheFolder; }
        }

        public static async Task SetCacheFolderAsync()
        {
            _cacheFolder = await ApplicationData.Current.LocalFolder.CreateFolderAsync("cache", CreationCollisionOption.OpenIfExists);
        }

        /// <summary>Deletes all downloaded photos, voice notes and status media from the device.</summary>
        public static async Task ClearAsync()
        {
            lock (ImageCache) { ImageCache.Clear(); }
            try
            {
                StorageFolder folder = await ApplicationData.Current.LocalFolder.CreateFolderAsync("cache", CreationCollisionOption.OpenIfExists);
                await folder.DeleteAsync(StorageDeleteOption.PermanentDelete);
            }
            catch
            {
            }
            _cacheFolder = null;
        }
    }
}
