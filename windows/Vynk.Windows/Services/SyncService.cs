using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Windows.ApplicationModel.Core;
using Windows.Data.Json;
using Windows.UI.Core;
using Windows.UI.Xaml;
using Windows.Web.Http;

namespace Vynk.Windows.Services
{
    /// <summary>
    /// In-memory store for everything vynk_sync returns and a light 4-second polling loop while the
    /// app is open. The server is the source of truth; the app does a fresh full sync at each start.
    /// </summary>
    public static class SyncService
    {
        private static readonly object Gate = new object();
        private static readonly Dictionary<string, Conversation> Conversations = new Dictionary<string, Conversation>();
        private static readonly Dictionary<string, Dictionary<string, ChatMessage>> MessagesByConv = new Dictionary<string, Dictionary<string, ChatMessage>>();
        private static readonly Dictionary<string, ChatMessage> MessagesById = new Dictionary<string, ChatMessage>();
        private static readonly Dictionary<string, Profile> Profiles = new Dictionary<string, Profile>();
        private static readonly Dictionary<string, DateTimeOffset> ProfileFetchedAt = new Dictionary<string, DateTimeOffset>();
        private static readonly Dictionary<string, bool> Contacts = new Dictionary<string, bool>();
        private static readonly HashSet<string> Blocked = new HashSet<string>();
        private static readonly HashSet<string> Typing = new HashSet<string>();

        private static Profile _ownProfile;
        private static string _cursor;
        private static bool _initialDone;
        private static bool _syncing;
        private static bool _rerun;
        private static bool _started;
        private static DateTimeOffset _lastSyncAt = DateTimeOffset.MinValue;
        private static DateTimeOffset _lastHeartbeat = DateTimeOffset.MinValue;
        private static string _lastError;
        private static DispatcherTimer _timer;

        public static event EventHandler Synced;

        public static bool IsSyncedOnce { get { lock (Gate) return _initialDone; } }
        public static bool IsSyncing { get { lock (Gate) return _syncing; } }
        public static string LastError { get { lock (Gate) return _lastError; } }
        public static DateTimeOffset LastSyncAt { get { lock (Gate) return _lastSyncAt; } }
        public static Profile OwnProfile { get { lock (Gate) return _ownProfile; } }

        public static void Start()
        {
            if (!AppState.IsLoggedIn) return;
            EnsureTimer();
            _started = true;
            _timer.Start();
            RequestSync();
        }

        public static void Stop()
        {
            _started = false;
            if (_timer != null) _timer.Stop();
        }

        public static void Reset()
        {
            Stop();
            lock (Gate)
            {
                Conversations.Clear();
                MessagesByConv.Clear();
                MessagesById.Clear();
                Profiles.Clear();
                ProfileFetchedAt.Clear();
                Contacts.Clear();
                Blocked.Clear();
                Typing.Clear();
                _ownProfile = null;
                _cursor = null;
                _initialDone = false;
                _lastSyncAt = DateTimeOffset.MinValue;
                _lastHeartbeat = DateTimeOffset.MinValue;
                _lastError = null;
            }
            Outbox.Reset();
        }

        private static void EnsureTimer()
        {
            if (_timer == null)
            {
                _timer = new DispatcherTimer();
                _timer.Interval = TimeSpan.FromSeconds(4);
                _timer.Tick += async (s, e) =>
                {
                    if (_started && AppState.IsLoggedIn && !_syncing) await SyncNowAsync();
                };
            }
        }

        public static void RequestSync()
        {
            if (!AppState.IsLoggedIn) return;
            if (_syncing)
            {
                _rerun = true;
                return;
            }
            var ignore = SyncNowAsync();
        }

        public static async Task SyncNowAsync()
        {
            if (_syncing || !AppState.IsLoggedIn) return;
            _syncing = true;
            try
            {
                do
                {
                    _rerun = false;
                    await SyncOnceAsync();
                } while (_rerun && AppState.IsLoggedIn);
            }
            finally
            {
                _syncing = false;
                RaiseSynced();
            }
        }

        private static async Task SyncOnceAsync()
        {
            try
            {
                string since = string.IsNullOrEmpty(_cursor) ? "1970-01-01T00:00:00Z" : _cursor;
                JsonObject args = new JsonObject();
                args["p_since"] = JsonValue.CreateStringValue(since);
                ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/rpc/vynk_sync", args.Stringify(), true);
                if (!r.Ok)
                {
                    lock (Gate) { _lastError = ApiErrors.From(r); }
                    return;
                }
                JsonObject root = JsonX.ParseObject(r.Text);
                if (root == null)
                {
                    lock (Gate) { _lastError = "Bad server response."; }
                    return;
                }

                Profile own = Profile.FromJson(JsonX.Obj(root, "profile"));
                if (own != null)
                {
                    own.IsSelf = true;
                    lock (Gate) { _ownProfile = own; Profiles[own.Id] = own; }
                    AppState.UpdateSessionProfile(own.Username, own.DisplayName);
                }

                HashSet<string> needProfiles = new HashSet<string>();

                JsonArray convs = JsonX.Arr(root, "conversations");
                Dictionary<string, Conversation> newConvs = new Dictionary<string, Conversation>();
                if (convs != null)
                {
                    foreach (IJsonValue v in convs)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        Conversation c = Conversation.FromJson(v.GetObject());
                        if (c == null) continue;
                        newConvs[c.Id] = c;
                        if (!string.IsNullOrEmpty(c.PeerId)) needProfiles.Add(c.PeerId);
                    }
                }
                lock (Gate)
                {
                    Conversations.Clear();
                    foreach (KeyValuePair<string, Conversation> kv in newConvs) Conversations[kv.Key] = kv.Value;
                }

                JsonArray msgs = JsonX.Arr(root, "messages");
                if (msgs != null)
                {
                    foreach (IJsonValue v in msgs)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        ChatMessage m = ChatMessage.FromJson(v.GetObject());
                        if (m == null) continue;
                        lock (Gate) { UpsertMessageLocked(m); }
                        if (!string.IsNullOrEmpty(m.SenderId)) needProfiles.Add(m.SenderId);
                    }
                }

                JsonArray receipts = JsonX.Arr(root, "receipts");
                if (receipts != null)
                {
                    foreach (IJsonValue v in receipts)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        JsonObject o = v.GetObject();
                        string mid = JsonX.Str(o, "message_id");
                        if (string.IsNullOrEmpty(mid)) continue;
                        bool delivered = !string.IsNullOrEmpty(JsonX.Str(o, "delivered_at"));
                        bool read = !string.IsNullOrEmpty(JsonX.Str(o, "read_at"));
                        lock (Gate)
                        {
                            ChatMessage existing;
                            if (MessagesById.TryGetValue(mid, out existing))
                            {
                                if (delivered) existing.ReceiptDelivered = true;
                                if (read) existing.ReceiptRead = true;
                            }
                        }
                    }
                }

                HashSet<string> newTyping = new HashSet<string>();
                JsonArray typing = JsonX.Arr(root, "typing");
                if (typing != null)
                {
                    foreach (IJsonValue v in typing)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        JsonObject o = v.GetObject();
                        string cid = JsonX.Str(o, "conversation_id");
                        string uid = JsonX.Str(o, "user_id");
                        if (!string.IsNullOrEmpty(cid) && !string.IsNullOrEmpty(uid))
                        {
                            newTyping.Add(cid + "|" + uid);
                            needProfiles.Add(uid);
                        }
                    }
                }

                Dictionary<string, bool> newContacts = new Dictionary<string, bool>();
                JsonArray contacts = JsonX.Arr(root, "contacts");
                if (contacts != null)
                {
                    foreach (IJsonValue v in contacts)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        JsonObject o = v.GetObject();
                        string cid = JsonX.Str(o, "contact_id");
                        if (string.IsNullOrEmpty(cid)) continue;
                        newContacts[cid] = JsonX.Bool(o, "favorite", false);
                        needProfiles.Add(cid);
                    }
                }

                HashSet<string> newBlocked = new HashSet<string>();
                JsonArray blocks = JsonX.Arr(root, "blocks");
                if (blocks != null)
                {
                    foreach (IJsonValue v in blocks)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        string bid = JsonX.Str(v.GetObject(), "blocked_id");
                        if (string.IsNullOrEmpty(bid)) continue;
                        newBlocked.Add(bid);
                        needProfiles.Add(bid);
                    }
                }

                lock (Gate)
                {
                    Typing.Clear();
                    foreach (string t in newTyping) Typing.Add(t);
                    Contacts.Clear();
                    foreach (KeyValuePair<string, bool> kv in newContacts) Contacts[kv.Key] = kv.Value;
                    Blocked.Clear();
                    foreach (string b in newBlocked) Blocked.Add(b);
                }

                if (needProfiles.Count > 0)
                {
                    try
                    {
                        await EnsureProfilesAsync(needProfiles);
                        // Online / last seen change all the time; refresh profiles every few seconds.
                        await RefreshProfilesAsync(needProfiles, 10);
                    }
                    catch { }
                }

                string serverTime = JsonX.Str(root, "server_time");
                lock (Gate)
                {
                    if (!string.IsNullOrEmpty(serverTime)) _cursor = serverTime;
                    _initialDone = true;
                    _lastSyncAt = DateTimeOffset.UtcNow;
                    _lastError = null;
                }

                // The network is working: send messages that are still waiting in the outbox.
                try
                {
                    if (await Outbox.FlushAsync()) _rerun = true;
                }
                catch
                {
                }

                if ((DateTimeOffset.UtcNow - _lastHeartbeat).TotalSeconds >= 30)
                {
                    _lastHeartbeat = DateTimeOffset.UtcNow;
                    try { await VynkService.HeartbeatAsync(); }
                    catch { }
                }
            }
            catch (Exception ex)
            {
                lock (Gate)
                {
                    _lastError = ex is VynkException ? ex.Message : "Network error. Check your connection and try again.";
                }
            }
        }

        /// <summary>Stores a server message, keeping receipts already known for the same id.</summary>
        private static void UpsertMessageLocked(ChatMessage m)
        {
            if (m == null || string.IsNullOrEmpty(m.Id) || string.IsNullOrEmpty(m.ConversationId)) return;
            ChatMessage existing;
            if (MessagesById.TryGetValue(m.Id, out existing))
            {
                m.ReceiptDelivered = m.ReceiptDelivered || existing.ReceiptDelivered;
                m.ReceiptRead = m.ReceiptRead || existing.ReceiptRead;
            }
            MessagesById[m.Id] = m;
            Dictionary<string, ChatMessage> map;
            if (!MessagesByConv.TryGetValue(m.ConversationId, out map))
            {
                map = new Dictionary<string, ChatMessage>();
                MessagesByConv[m.ConversationId] = map;
            }
            map[m.Id] = m;
        }

        private static void RaiseSynced()
        {
            EventHandler h = Synced;
            if (h == null) return;
            try
            {
                CoreDispatcher dispatcher = CoreApplication.MainView.CoreWindow.Dispatcher;
                if (dispatcher.HasThreadAccess)
                {
                    h(null, EventArgs.Empty);
                }
                else
                {
                    var ignore = dispatcher.RunAsync(CoreDispatcherPriority.Normal, () =>
                    {
                        try { h(null, EventArgs.Empty); }
                        catch { }
                    });
                }
            }
            catch
            {
                try { h(null, EventArgs.Empty); }
                catch { }
            }
        }

        // ------------------------------------------------------------------
        // Reads
        // ------------------------------------------------------------------

        public static List<Conversation> GetConversations()
        {
            lock (Gate)
            {
                List<Conversation> list = new List<Conversation>(Conversations.Values);
                list.Sort((a, b) =>
                {
                    int p = b.Pinned.CompareTo(a.Pinned);
                    if (p != 0) return p;
                    DateTimeOffset ta = a.LastMessageAt > DateTimeOffset.MinValue ? a.LastMessageAt : a.UpdatedAt;
                    DateTimeOffset tb = b.LastMessageAt > DateTimeOffset.MinValue ? b.LastMessageAt : b.UpdatedAt;
                    return tb.CompareTo(ta);
                });
                return list;
            }
        }

        public static Conversation GetConversation(string id)
        {
            if (string.IsNullOrEmpty(id)) return null;
            lock (Gate)
            {
                Conversation c;
                return Conversations.TryGetValue(id, out c) ? c : null;
            }
        }

        public static void ClearUnreadLocal(string conversationId)
        {
            lock (Gate)
            {
                Conversation c;
                if (Conversations.TryGetValue(conversationId, out c))
                {
                    c.UnreadCount = 0;
                    c.MarkedUnread = false;
                    c.LastReadAt = DateTimeOffset.UtcNow;
                }
            }
        }

        public static List<ChatMessage> GetMessages(string conversationId)
        {
            lock (Gate)
            {
                List<ChatMessage> list = new List<ChatMessage>();
                Dictionary<string, ChatMessage> map;
                if (!string.IsNullOrEmpty(conversationId) && MessagesByConv.TryGetValue(conversationId, out map))
                {
                    list.AddRange(map.Values);
                }
                list.Sort((a, b) =>
                {
                    int c = a.CreatedAt.CompareTo(b.CreatedAt);
                    if (c != 0) return c;
                    return string.CompareOrdinal(a.Id, b.Id);
                });
                return list;
            }
        }

        public static Profile GetProfile(string id)
        {
            if (string.IsNullOrEmpty(id)) return null;
            lock (Gate)
            {
                Profile p;
                return Profiles.TryGetValue(id, out p) ? p : null;
            }
        }

        public static void UpsertProfile(Profile p)
        {
            if (p == null || string.IsNullOrEmpty(p.Id)) return;
            lock (Gate) { Profiles[p.Id] = p; }
        }

        public static void UpsertMessage(ChatMessage m)
        {
            if (m == null) return;
            lock (Gate) { UpsertMessageLocked(m); }
        }

        public static ChatMessage GetMessageById(string id)
        {
            if (string.IsNullOrEmpty(id)) return null;
            lock (Gate)
            {
                ChatMessage m;
                return MessagesById.TryGetValue(id, out m) ? m : null;
            }
        }

        public static async Task EnsureProfilesAsync(IEnumerable<string> ids)
        {
            if (ids == null) return;
            List<string> missing = new List<string>();
            lock (Gate)
            {
                foreach (string id in ids)
                {
                    if (string.IsNullOrEmpty(id) || Profiles.ContainsKey(id) || missing.Contains(id)) continue;
                    missing.Add(id);
                }
            }
            if (missing.Count == 0) return;
            await FetchProfilesAsync(missing);
        }

        /// <summary>Re-fetches profiles that are older than maxAgeSeconds, so presence stays current.</summary>
        public static async Task RefreshProfilesAsync(IEnumerable<string> ids, int maxAgeSeconds)
        {
            if (ids == null) return;
            List<string> stale = new List<string>();
            DateTimeOffset now = DateTimeOffset.UtcNow;
            lock (Gate)
            {
                string ownId = _ownProfile != null ? _ownProfile.Id : null;
                foreach (string id in ids)
                {
                    if (string.IsNullOrEmpty(id) || id == ownId || stale.Contains(id)) continue;
                    DateTimeOffset at;
                    if (Profiles.ContainsKey(id) && ProfileFetchedAt.TryGetValue(id, out at) &&
                        (now - at).TotalSeconds < maxAgeSeconds) continue;
                    stale.Add(id);
                }
            }
            if (stale.Count == 0) return;
            await FetchProfilesAsync(stale);
        }

        private static async Task FetchProfilesAsync(List<string> ids)
        {
            if (ids == null || ids.Count == 0) return;
            JsonArray arr = await VynkService.GetProfilesAsync(ids);
            if (arr == null) return;
            foreach (IJsonValue v in arr)
            {
                if (v == null || v.ValueType != JsonValueType.Object) continue;
                Profile p = Profile.FromJson(v.GetObject());
                if (p != null) UpsertProfile(p);
            }
            DateTimeOffset now = DateTimeOffset.UtcNow;
            lock (Gate)
            {
                foreach (string id in ids) ProfileFetchedAt[id] = now;
            }
        }

        public static List<Profile> GetContacts()
        {
            lock (Gate)
            {
                List<Profile> list = new List<Profile>();
                foreach (KeyValuePair<string, bool> kv in Contacts)
                {
                    Profile p;
                    if (Profiles.TryGetValue(kv.Key, out p))
                    {
                        p.IsFavorite = kv.Value;
                        p.IsContact = true;
                        list.Add(p);
                    }
                }
                list.Sort((a, b) => string.Compare(a.Name, b.Name, StringComparison.OrdinalIgnoreCase));
                return list;
            }
        }

        public static bool IsContact(string id)
        {
            if (string.IsNullOrEmpty(id)) return false;
            lock (Gate) { return Contacts.ContainsKey(id); }
        }

        public static bool IsBlocked(string id)
        {
            if (string.IsNullOrEmpty(id)) return false;
            lock (Gate) { return Blocked.Contains(id); }
        }

        public static void SetContactLocal(string id, bool add)
        {
            if (string.IsNullOrEmpty(id)) return;
            lock (Gate)
            {
                if (add) Contacts[id] = false;
                else Contacts.Remove(id);
            }
        }

        public static void SetBlockedLocal(string id, bool blocked)
        {
            if (string.IsNullOrEmpty(id)) return;
            lock (Gate)
            {
                if (blocked) Blocked.Add(id);
                else Blocked.Remove(id);
            }
        }

        public static List<string> GetTypingUsers(string conversationId, string myId)
        {
            List<string> users = new List<string>();
            if (string.IsNullOrEmpty(conversationId)) return users;
            string prefix = conversationId + "|";
            lock (Gate)
            {
                foreach (string entry in Typing)
                {
                    if (!entry.StartsWith(prefix, StringComparison.Ordinal)) continue;
                    string uid = entry.Substring(prefix.Length);
                    if (!string.IsNullOrEmpty(uid) && uid != myId) users.Add(uid);
                }
            }
            return users;
        }

        /// <summary>Adds older messages loaded from the messages table.</summary>
        public static List<ChatMessage> AddOlderMessages(string conversationId, JsonArray rows)
        {
            List<ChatMessage> added = new List<ChatMessage>();
            HashSet<string> senders = new HashSet<string>();
            if (rows != null)
            {
                foreach (IJsonValue v in rows)
                {
                    if (v == null || v.ValueType != JsonValueType.Object) continue;
                    ChatMessage m = ChatMessage.FromJson(v.GetObject());
                    if (m == null) continue;
                    lock (Gate) { UpsertMessageLocked(m); }
                    added.Add(m);
                    if (!string.IsNullOrEmpty(m.SenderId)) senders.Add(m.SenderId);
                }
            }
            if (senders.Count > 0)
            {
                var ignore = EnsureProfilesAsync(senders);
            }
            return added;
        }
    }
}
