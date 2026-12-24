using System;
using System.Collections.Generic;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Threading;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Windows.Data.Json;
using Windows.Storage;
using Windows.Storage.Streams;

namespace Vynk.Windows.Services
{
    /// <summary>One outgoing message that is stored on disk until the server has it.</summary>
    public sealed class OutboxEntry
    {
        public string ClientUuid;
        public string ConversationId;
        public string SenderId;
        public string Kind = "text";
        public string Body;
        public string ReplyToId;
        public DateTimeOffset CreatedAt = DateTimeOffset.MinValue;
        public string PendingFileName;
        public string PendingMime;
        public int PendingDurationMs;
        public bool HasBytes;
        public bool Failed;
        public string LastError;
    }

    /// <summary>
    /// Pending and failed outgoing messages kept in the app's local folder, so a text message or a
    /// photo / voice note is not lost when the app closes before it was sent. Each good sync sends
    /// waiting entries again. The server rejects a duplicate (sender_id, client_uuid), so a retry
    /// after a lost reply is safe.
    /// </summary>
    public static class Outbox
    {
        private const string IndexFile = "outbox.json";
        private const string BytesFolder = "outbox";
        private static readonly SemaphoreSlim Gate = new SemaphoreSlim(1, 1);
        private static readonly List<OutboxEntry> Entries = new List<OutboxEntry>();
        private static bool _loaded;
        private static bool _flushing;

        private static async Task EnsureLoadedAsync()
        {
            if (_loaded) return;
            _loaded = true;
            try
            {
                StorageFile f = await ApplicationData.Current.LocalFolder.GetFileAsync(IndexFile);
                string text = await FileIO.ReadTextAsync(f);
                JsonObject root = JsonX.ParseObject(text);
                JsonArray arr = JsonX.Arr(root, "entries");
                if (arr == null) return;
                foreach (IJsonValue v in arr)
                {
                    if (v == null || v.ValueType != JsonValueType.Object) continue;
                    JsonObject o = v.GetObject();
                    OutboxEntry e = new OutboxEntry();
                    e.ClientUuid = JsonX.Str(o, "client_uuid");
                    if (string.IsNullOrEmpty(e.ClientUuid)) continue;
                    e.ConversationId = JsonX.Str(o, "conversation_id");
                    e.SenderId = JsonX.Str(o, "sender_id");
                    e.Kind = JsonX.Str(o, "kind", "text");
                    e.Body = JsonX.Str(o, "body");
                    e.ReplyToId = JsonX.Str(o, "reply_to_id");
                    e.CreatedAt = JsonX.Ts(o, "created_at");
                    e.PendingFileName = JsonX.Str(o, "pending_file_name");
                    e.PendingMime = JsonX.Str(o, "pending_mime");
                    e.PendingDurationMs = JsonX.Int(o, "pending_duration_ms", 0);
                    e.HasBytes = JsonX.Bool(o, "has_bytes", false);
                    e.Failed = JsonX.Bool(o, "failed", false);
                    e.LastError = JsonX.Str(o, "last_error");
                    Entries.Add(e);
                }
            }
            catch
            {
                // No outbox yet, or an unreadable one: start with an empty list.
            }
        }

        private static async Task SaveIndexAsync()
        {
            try
            {
                JsonArray arr = new JsonArray();
                foreach (OutboxEntry e in Entries)
                {
                    JsonObject o = new JsonObject();
                    o["client_uuid"] = JsonValue.CreateStringValue(e.ClientUuid ?? "");
                    o["conversation_id"] = JsonValue.CreateStringValue(e.ConversationId ?? "");
                    o["sender_id"] = JsonValue.CreateStringValue(e.SenderId ?? "");
                    o["kind"] = JsonValue.CreateStringValue(e.Kind ?? "text");
                    o["body"] = JsonValue.CreateStringValue(e.Body ?? "");
                    o["reply_to_id"] = JsonValue.CreateStringValue(e.ReplyToId ?? "");
                    o["created_at"] = JsonValue.CreateStringValue(JsonX.Iso(e.CreatedAt));
                    o["pending_file_name"] = JsonValue.CreateStringValue(e.PendingFileName ?? "");
                    o["pending_mime"] = JsonValue.CreateStringValue(e.PendingMime ?? "");
                    o["pending_duration_ms"] = JsonValue.CreateNumberValue(e.PendingDurationMs);
                    o["has_bytes"] = JsonValue.CreateBooleanValue(e.HasBytes);
                    o["failed"] = JsonValue.CreateBooleanValue(e.Failed);
                    o["last_error"] = JsonValue.CreateStringValue(e.LastError ?? "");
                    arr.Add(o);
                }
                JsonObject root = new JsonObject();
                root["entries"] = arr;
                StorageFile f = await ApplicationData.Current.LocalFolder.CreateFileAsync(IndexFile, CreationCollisionOption.ReplaceExisting);
                await FileIO.WriteTextAsync(f, root.Stringify());
            }
            catch
            {
                // The on-disk copy is best effort; the message itself is still in memory.
            }
        }

        private static async Task<bool> TryWriteBytesAsync(string clientUuid, byte[] bytes)
        {
            try
            {
                StorageFolder dir = await ApplicationData.Current.LocalFolder.CreateFolderAsync(BytesFolder, CreationCollisionOption.OpenIfExists);
                StorageFile f = await dir.CreateFileAsync(clientUuid + ".bin", CreationCollisionOption.ReplaceExisting);
                await FileIO.WriteBytesAsync(f, bytes);
                return true;
            }
            catch
            {
                return false;
            }
        }

        private static async Task DeleteBytesAsync(string clientUuid)
        {
            try
            {
                StorageFolder dir = await ApplicationData.Current.LocalFolder.CreateFolderAsync(BytesFolder, CreationCollisionOption.OpenIfExists);
                StorageFile f = await dir.GetFileAsync(clientUuid + ".bin");
                await f.DeleteAsync(StorageDeleteOption.PermanentDelete);
            }
            catch
            {
            }
        }

        /// <summary>Reads the saved attachment bytes for an entry, or null when there are none.</summary>
        public static async Task<byte[]> GetBytesAsync(string clientUuid)
        {
            if (string.IsNullOrEmpty(clientUuid)) return null;
            try
            {
                StorageFolder dir = await ApplicationData.Current.LocalFolder.CreateFolderAsync(BytesFolder, CreationCollisionOption.OpenIfExists);
                StorageFile f = await dir.GetFileAsync(clientUuid + ".bin");
                IBuffer buffer = await FileIO.ReadBufferAsync(f);
                if (buffer.Length == 0) return null;
                byte[] bytes = new byte[(int)buffer.Length];
                using (DataReader reader = DataReader.FromBuffer(buffer))
                {
                    reader.ReadBytes(bytes);
                }
                return bytes;
            }
            catch
            {
                return null;
            }
        }

        /// <summary>Stores a new outgoing message before the first send attempt.</summary>
        public static async Task AddAsync(OutboxEntry e, byte[] bytes)
        {
            if (e == null || string.IsNullOrEmpty(e.ClientUuid)) return;
            await Gate.WaitAsync();
            try
            {
                await EnsureLoadedAsync();
                e.Failed = false;
                e.LastError = null;
                e.HasBytes = bytes != null && bytes.Length > 0 && await TryWriteBytesAsync(e.ClientUuid, bytes);
                bool replaced = false;
                for (int i = 0; i < Entries.Count; i++)
                {
                    if (Entries[i].ClientUuid == e.ClientUuid)
                    {
                        Entries[i] = e;
                        replaced = true;
                        break;
                    }
                }
                if (!replaced) Entries.Add(e);
                await SaveIndexAsync();
            }
            finally
            {
                Gate.Release();
            }
        }

        /// <summary>Removes an entry after the message reached the server.</summary>
        public static async Task RemoveAsync(string clientUuid)
        {
            if (string.IsNullOrEmpty(clientUuid)) return;
            bool removed = false;
            await Gate.WaitAsync();
            try
            {
                await EnsureLoadedAsync();
                for (int i = Entries.Count - 1; i >= 0; i--)
                {
                    if (Entries[i].ClientUuid == clientUuid)
                    {
                        Entries.RemoveAt(i);
                        removed = true;
                    }
                }
                if (removed) await SaveIndexAsync();
            }
            finally
            {
                Gate.Release();
            }
            if (removed) await DeleteBytesAsync(clientUuid);
        }

        public static async Task MarkFailedAsync(string clientUuid, string error)
        {
            if (string.IsNullOrEmpty(clientUuid)) return;
            await Gate.WaitAsync();
            try
            {
                await EnsureLoadedAsync();
                foreach (OutboxEntry e in Entries)
                {
                    if (e.ClientUuid != clientUuid) continue;
                    e.Failed = true;
                    e.LastError = error;
                    await SaveIndexAsync();
                    break;
                }
            }
            finally
            {
                Gate.Release();
            }
        }

        public static async Task MarkPendingAsync(string clientUuid)
        {
            if (string.IsNullOrEmpty(clientUuid)) return;
            await Gate.WaitAsync();
            try
            {
                await EnsureLoadedAsync();
                foreach (OutboxEntry e in Entries)
                {
                    if (e.ClientUuid != clientUuid) continue;
                    if (e.Failed)
                    {
                        e.Failed = false;
                        e.LastError = null;
                        await SaveIndexAsync();
                    }
                    break;
                }
            }
            finally
            {
                Gate.Release();
            }
        }

        /// <summary>Waiting messages for one conversation, oldest first.</summary>
        public static async Task<List<OutboxEntry>> GetForConversationAsync(string conversationId, string senderId)
        {
            List<OutboxEntry> list = new List<OutboxEntry>();
            if (string.IsNullOrEmpty(conversationId) || string.IsNullOrEmpty(senderId)) return list;
            await Gate.WaitAsync();
            try
            {
                await EnsureLoadedAsync();
                foreach (OutboxEntry e in Entries)
                {
                    if (e.ConversationId == conversationId && e.SenderId == senderId) list.Add(e);
                }
            }
            finally
            {
                Gate.Release();
            }
            list.Sort((a, b) => a.CreatedAt.CompareTo(b.CreatedAt));
            return list;
        }

        /// <summary>Uploads an attachment (if any) and inserts the message row. Returns the saved row.</summary>
        public static async Task<ChatMessage> SendAsync(OutboxEntry e, byte[] bytes)
        {
            if (e == null || string.IsNullOrEmpty(e.ConversationId) || string.IsNullOrEmpty(e.SenderId)) throw new VynkException("Message is missing.");
            string mediaPath = null;
            string mediaMime = null;
            string mediaName = null;
            long mediaSize = 0;
            if (e.Kind != "text")
            {
                if (bytes == null || bytes.Length == 0) throw new VynkException("Attachment is missing.");
                string name = Format.SanitizeFileName(string.IsNullOrEmpty(e.PendingFileName) ? ("media_" + e.ClientUuid) : e.PendingFileName);
                mediaPath = e.ConversationId + "/" + e.ClientUuid + "/" + name;
                mediaMime = string.IsNullOrEmpty(e.PendingMime) ? "application/octet-stream" : e.PendingMime;
                mediaName = name;
                await VynkService.UploadMediaAsync("media", mediaPath, bytes, mediaMime);
                mediaSize = bytes.Length;
            }
            JsonObject row = new JsonObject();
            row["conversation_id"] = JsonValue.CreateStringValue(e.ConversationId);
            row["sender_id"] = JsonValue.CreateStringValue(e.SenderId);
            row["client_uuid"] = JsonValue.CreateStringValue(e.ClientUuid);
            row["kind"] = JsonValue.CreateStringValue(e.Kind);
            if (!string.IsNullOrEmpty(e.Body)) row["body"] = JsonValue.CreateStringValue(e.Body);
            if (!string.IsNullOrEmpty(e.ReplyToId)) row["reply_to_id"] = JsonValue.CreateStringValue(e.ReplyToId);
            if (e.Kind != "text")
            {
                row["media_path"] = JsonValue.CreateStringValue(mediaPath);
                row["media_mime"] = JsonValue.CreateStringValue(mediaMime);
                row["media_size"] = JsonValue.CreateNumberValue(mediaSize);
                row["media_name"] = JsonValue.CreateStringValue(mediaName);
                if (e.PendingDurationMs > 0) row["media_duration_ms"] = JsonValue.CreateNumberValue(e.PendingDurationMs);
            }
            JsonObject saved = await VynkService.InsertMessageAsync(row);
            ChatMessage m = ChatMessage.FromJson(saved);
            if (m == null) throw new VynkException("Message was not saved.");
            SyncService.UpsertMessage(m);
            return m;
        }

        /// <summary>
        /// Sends all waiting messages of the signed-in user. Returns true when at least one entry
        /// was delivered. Never throws; failed entries stay in the outbox.
        /// </summary>
        public static async Task<bool> FlushAsync()
        {
            Profile own = SyncService.OwnProfile;
            string myId = own != null ? own.Id : null;
            if (string.IsNullOrEmpty(myId) || _flushing) return false;
            _flushing = true;
            bool deliveredAny = false;
            try
            {
                List<OutboxEntry> list = new List<OutboxEntry>();
                await Gate.WaitAsync();
                try
                {
                    await EnsureLoadedAsync();
                    foreach (OutboxEntry e in Entries)
                    {
                        if (e.SenderId == myId) list.Add(e);
                    }
                }
                finally
                {
                    Gate.Release();
                }
                foreach (OutboxEntry e in list)
                {
                    byte[] bytes = null;
                    if (e.Kind != "text")
                    {
                        bytes = await GetBytesAsync(e.ClientUuid);
                        if (bytes == null || bytes.Length == 0)
                        {
                            // The attachment file is gone; keep the entry so the user can see it failed.
                            await MarkFailedAsync(e.ClientUuid, "Attachment is missing.");
                            continue;
                        }
                    }
                    try
                    {
                        await SendAsync(e, bytes);
                        await RemoveAsync(e.ClientUuid);
                        deliveredAny = true;
                    }
                    catch (VynkException ex)
                    {
                        await MarkFailedAsync(e.ClientUuid, ex.Message);
                    }
                    catch
                    {
                        await MarkFailedAsync(e.ClientUuid, "Network error. Check your connection and try again.");
                    }
                }
            }
            catch
            {
            }
            finally
            {
                _flushing = false;
            }
            return deliveredAny;
        }

        /// <summary>Sign-out: forget the in-memory list so another account never sees it.</summary>
        public static void Reset()
        {
            Entries.Clear();
            _loaded = true;
        }
    }
}
