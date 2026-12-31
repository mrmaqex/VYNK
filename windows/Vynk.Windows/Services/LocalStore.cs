using System;
using System.Threading;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Windows.Storage;

namespace Vynk.Windows.Services
{
    /// <summary>
    /// On-device copy of the user's chats, messages, profiles, contacts and blocks, kept as one JSON
    /// file per account in the app's local folder. SyncService loads it at start so history is still
    /// there offline and after an app restart; the server remains the source of truth.
    /// </summary>
    public static class LocalStore
    {
        private static readonly SemaphoreSlim Gate = new SemaphoreSlim(1, 1);

        private static string FileName(string userId)
        {
            return "history_" + Format.SanitizeFileName(userId ?? "user") + ".json";
        }

        /// <summary>Returns the saved cache text for this user, or null when there is none.</summary>
        public static async Task<string> LoadAsync(string userId)
        {
            if (string.IsNullOrEmpty(userId)) return null;
            await Gate.WaitAsync();
            try
            {
                try
                {
                    StorageFile f = await ApplicationData.Current.LocalFolder.GetFileAsync(FileName(userId));
                    return await FileIO.ReadTextAsync(f);
                }
                catch
                {
                    return null;
                }
            }
            finally
            {
                Gate.Release();
            }
        }

        /// <summary>Stores the cache text. Best effort: a full disk must not break the app.</summary>
        public static async Task SaveAsync(string userId, string json)
        {
            if (string.IsNullOrEmpty(userId) || string.IsNullOrEmpty(json)) return;
            await Gate.WaitAsync();
            try
            {
                try
                {
                    StorageFile f = await ApplicationData.Current.LocalFolder.CreateFileAsync(FileName(userId), CreationCollisionOption.ReplaceExisting);
                    await FileIO.WriteTextAsync(f, json);
                }
                catch
                {
                }
            }
            finally
            {
                Gate.Release();
            }
        }

        /// <summary>Removes the cache of one account (sign-out).</summary>
        public static async Task ClearAsync(string userId)
        {
            if (string.IsNullOrEmpty(userId)) return;
            await Gate.WaitAsync();
            try
            {
                try
                {
                    StorageFile f = await ApplicationData.Current.LocalFolder.GetFileAsync(FileName(userId));
                    await f.DeleteAsync(StorageDeleteOption.PermanentDelete);
                }
                catch
                {
                }
            }
            finally
            {
                Gate.Release();
            }
        }
    }
}
