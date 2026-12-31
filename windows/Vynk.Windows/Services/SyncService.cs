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
        private static bool _cacheAttempted;
        private static bool _networkSyncedOnce;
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
            string oldUserId = null;
            lock (Gate) { if (_ownProfile != null) oldUserId = _ownProfile.Id; }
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
                _cacheAttempted = false;
                _networkSyncedOnce = false;
            }
            if (!string.IsNullOrEmpty(oldUserId)) { var ignore = LocalStore.ClearAsync(oldUserId); }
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

        /// <summary>Loads the on-device history once per start so chats show up offline too.</summary>
        private static async Task LoadCacheOnceAsync()
        {
            if (_cacheAttempted || !AppState.IsLoggedIn) return;
            _cacheAttempted = true;
            try
            {
                string uid = AppState.Session != null ? AppState.Session.UserId : null;
                if (string.IsNullOrEmpty(uid)) return;
                string text = await LocalStore.LoadAsync(uid);
                if (!string.IsNullOrEmpty(text)) ImportCacheJson(text);
            }
            catch
            {
            }
        }

        private static void NotifyNewMessages(Dictionary<string, List<ChatMessage>> fresh)
        {
            if (fresh == null || fresh.Count == 0) return;
            foreach (KeyValuePair<string, List<ChatMessage>> kv in fresh)
            {
                Conversation c = GetConversation(kv.Key);
                if (c == null || c.Muted || kv.Value == null || kv.Value.Count == 0) continue;
                if (Vynk.Windows.Pages.ChatPage.ActiveConversationId == kv.Key) continue;
                Conversation captured = c;
                List<ChatMessage> msgs = kv.Value;
                try
                {
                    CoreDispatcher dispatcher = CoreApplication.MainView.CoreWindow.Dispatcher;
                    if (dispatcher.HasThreadAccess) Notifications.NotifyIncoming(captured, msgs);
                    else
                    {
                        var ignore = dispatcher.RunAsync(CoreDispatcherPriority.Normal, () => Notifications.NotifyIncoming(captured, msgs));
                    }
                }
                catch
                {
                    Notifications.NotifyIncoming(captured, msgs);
                }
            }
        }

        private static async Task SyncOnceAsync()
        {
            try
            {
                await LoadCacheOnceAsync();
                DateTimeOffset syncStartedAt = DateTimeOffset.UtcNow;
                Dictionary<string, List<ChatMessage>> newIncoming = new Dictionary<string, List<ChatMessage>>();
                bool notifyNew;
                string myId;
                lock (Gate)
                {
                    notifyNew = _networkSyncedOnce;
                    myId = _ownProfile != null ? _ownProfile.Id : null;
                }
                if (string.IsNullOrEmpty(myId) && AppState.Session != null) myId = AppState.Session.UserId;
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
                        if (notifyNew && !string.IsNullOrEmpty(myId) && m.SenderId != myId && m.Kind != "system" && m.CreatedAt > syncStartedAt.AddSeconds(-90))
                        {
                            bool existed;
                            lock (Gate) { existed = MessagesById.ContainsKey(m.Id); }
                            if (!existed)
                            {
                                List<ChatMessage> list;
                                if (!newIncoming.TryGetValue(m.ConversationId, out list))
                                {
                                    list = new List<ChatMessage>();
                                    newIncoming[m.ConversationId] = list;
                                }
                                list.Add(m);
                            }
                        }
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

                NotifyNewMessages(newIncoming);

                string serverTime = JsonX.Str(root, "server_time");
                lock (Gate)
                {
                    if (!string.IsNullOrEmpty(serverTime)) _cursor = serverTime;
                    _initialDone = true;
                    _networkSyncedOnce = true;
                    _lastSyncAt = DateTimeOffset.UtcNow;
                    _lastError = null;
                }
                SaveCacheAsync();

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

        /// <summary>Conversations the user archived, newest first.</summary>
        public static List<Conversation> GetArchivedConversations()
        {
            List<Conversation> list = new List<Conversation>();
            foreach (Conversation c in GetConversations())
            {
                if (c.Archived) list.Add(c);
            }
            return list;
        }

        /// <summary>Applies mute / pin / archive / mark-unread locally right after the RPC succeeds.</summary>
        public static void SetFlagsLocal(string conversationId, bool? muted, bool? pinned, bool? archived, bool? markedUnread)
        {
            if (string.IsNullOrEmpty(conversationId)) return;
            lock (Gate)
            {
                Conversation c;
                if (!Conversations.TryGetValue(conversationId, out c)) return;
                if (muted.HasValue) c.Muted = muted.Value;
                if (pinned.HasValue) c.Pinned = pinned.Value;
                if (archived.HasValue) c.Archived = archived.Value;
                if (markedUnread.HasValue)
                {
                    c.MarkedUnread = markedUnread.Value;
                    if (markedUnread.Value && c.UnreadCount < 1) c.UnreadCount = 1;
                }
            }
            SaveCacheAsync();
        }

        public static void RemoveConversationLocal(string conversationId)
        {
            if (string.IsNullOrEmpty(conversationId)) return;
            lock (Gate)
            {
                Conversations.Remove(conversationId);
                Dictionary<string, ChatMessage> map;
                if (MessagesByConv.TryGetValue(conversationId, out map))
                {
                    foreach (string key in new List<string>(map.Keys)) MessagesById.Remove(key);
                    MessagesByConv.Remove(conversationId);
                }
            }
            SaveCacheAsync();
        }

        public static void UpdateGroupLocal(string conversationId, string name, string description, string avatarUrl)
        {
            if (string.IsNullOrEmpty(conversationId)) return;
            lock (Gate)
            {
                Conversation c;
                if (!Conversations.TryGetValue(conversationId, out c)) return;
                if (name != null) c.Name = name;
                if (description != null) c.Description = description;
                if (avatarUrl != null) c.AvatarUrl = avatarUrl;
            }
            SaveCacheAsync();
        }

        public static bool IsFavorite(string id)
        {
            if (string.IsNullOrEmpty(id)) return false;
            lock (Gate)
            {
                bool fav;
                return Contacts.TryGetValue(id, out fav) && fav;
            }
        }

        public static void SetFavoriteLocal(string id, bool favorite)
        {
            if (string.IsNullOrEmpty(id)) return;
            lock (Gate)
            {
                if (Contacts.ContainsKey(id)) Contacts[id] = favorite;
                Profile p;
                if (Profiles.TryGetValue(id, out p)) p.IsFavorite = favorite;
            }
        }

        public static List<string> GetBlockedIds()
        {
            lock (Gate) { return new List<string>(Blocked); }
        }

        /// <summary>Replaces the own profile after Edit Profile or Privacy changes.</summary>
        public static void ApplyOwnProfile(Profile fresh)
        {
            if (fresh == null || string.IsNullOrEmpty(fresh.Id)) return;
            fresh.IsSelf = true;
            lock (Gate)
            {
                Profile old = _ownProfile;
                if (old != null)
                {
                    if (string.IsNullOrEmpty(fresh.Username)) fresh.Username = old.Username;
                    if (fresh.PrivacyLastSeen == null) fresh.PrivacyLastSeen = old.PrivacyLastSeen;
                    if (fresh.PrivacyOnline == null) fresh.PrivacyOnline = old.PrivacyOnline;
                    if (fresh.PrivacyProfile == null) fresh.PrivacyProfile = old.PrivacyProfile;
                    if (!fresh.PrivacyReadReceipts.HasValue) fresh.PrivacyReadReceipts = old.PrivacyReadReceipts;
                }
                _ownProfile = fresh;
                Profiles[fresh.Id] = fresh;
            }
            SaveCacheAsync();
        }

        // ------------------------------------------------------------------
        // On-device history cache
        // ------------------------------------------------------------------

        /// <summary>Serialises conversations, the newest 200 messages per chat, profiles, contacts and blocks.</summary>
        public static string ExportCacheJson()
        {
            lock (Gate)
            {
                JsonObject root = new JsonObject();
                root["saved_at"] = JsonValue.CreateStringValue(JsonX.Iso(DateTimeOffset.UtcNow));
                if (!string.IsNullOrEmpty(_cursor)) root["cursor"] = JsonValue.CreateStringValue(_cursor);
                if (_ownProfile != null) root["profile"] = _ownProfile.ToJson();

                JsonArray profiles = new JsonArray();
                HashSet<string> seenProfiles = new HashSet<string>();
                if (_ownProfile != null) { profiles.Add(_ownProfile.ToJson()); seenProfiles.Add(_ownProfile.Id); }
                foreach (Profile p in Profiles.Values)
                {
                    if (p == null || string.IsNullOrEmpty(p.Id) || !seenProfiles.Add(p.Id)) continue;
                    profiles.Add(p.ToJson());
                }
                root["profiles"] = profiles;

                JsonArray contacts = new JsonArray();
                foreach (KeyValuePair<string, bool> kv in Contacts)
                {
                    JsonObject co = new JsonObject();
                    co["contact_id"] = JsonValue.CreateStringValue(kv.Key);
                    co["favorite"] = JsonValue.CreateBooleanValue(kv.Value);
                    contacts.Add(co);
                }
                root["contacts"] = contacts;

                JsonArray blocks = new JsonArray();
                foreach (string id in Blocked) blocks.Add(JsonValue.CreateStringValue(id));
                root["blocks"] = blocks;

                JsonArray convs = new JsonArray();
                foreach (Conversation c in Conversations.Values) convs.Add(c.ToJson());
                root["conversations"] = convs;

                JsonArray msgs = new JsonArray();
                foreach (KeyValuePair<string, Dictionary<string, ChatMessage>> kv in MessagesByConv)
                {
                    List<ChatMessage> list = new List<ChatMessage>(kv.Value.Values);
                    list.Sort((a, b) => a.CreatedAt.CompareTo(b.CreatedAt));
                    int start = list.Count > 200 ? list.Count - 200 : 0;
                    for (int i = start; i < list.Count; i++) msgs.Add(list[i].ToJson());
                }
                root["messages"] = msgs;
                return root.Stringify();
            }
        }

        /// <summary>Fills the in-memory store from cached JSON. Cached rows never fire notifications.</summary>
        public static void ImportCacheJson(string text)
        {
            try
            {
                JsonObject root = JsonX.ParseObject(text);
                if (root == null) return;
                lock (Gate)
                {
                    Profile own = Profile.FromJson(JsonX.Obj(root, "profile"));
                    if (own != null)
                    {
                        own.IsSelf = true;
                        _ownProfile = own;
                        Profiles[own.Id] = own;
                    }
                    JsonArray profiles = JsonX.Arr(root, "profiles");
                    if (profiles != null)
                    {
                        foreach (IJsonValue v in profiles)
                        {
                            if (v == null || v.ValueType != JsonValueType.Object) continue;
                            Profile p = Profile.FromJson(v.GetObject());
                            if (p != null) Profiles[p.Id] = p;
                        }
                    }
                    JsonArray contacts = JsonX.Arr(root, "contacts");
                    if (contacts != null)
                    {
                        foreach (IJsonValue v in contacts)
                        {
                            if (v == null || v.ValueType != JsonValueType.Object) continue;
                            JsonObject o = v.GetObject();
                            string cid = JsonX.Str(o, "contact_id");
                            if (string.IsNullOrEmpty(cid)) continue;
                            Contacts[cid] = JsonX.Bool(o, "favorite", false);
                        }
                    }
                    JsonArray blocks = JsonX.Arr(root, "blocks");
                    if (blocks != null)
                    {
                        foreach (IJsonValue v in blocks)
                        {
                            if (v == null || v.ValueType != JsonValueType.String) continue;
                            try
                            {
                                string id = v.GetString();
                                if (!string.IsNullOrEmpty(id)) Blocked.Add(id);
                            }
                            catch { }
                        }
                    }
                    JsonArray convs = JsonX.Arr(root, "conversations");
                    if (convs != null)
                    {
                        foreach (IJsonValue v in convs)
                        {
                            if (v == null || v.ValueType != JsonValueType.Object) continue;
                            Conversation c = Conversation.FromJson(v.GetObject());
                            if (c != null) Conversations[c.Id] = c;
                        }
                    }
                    JsonArray msgs = JsonX.Arr(root, "messages");
                    if (msgs != null)
                    {
                        foreach (IJsonValue v in msgs)
                        {
                            if (v == null || v.ValueType != JsonValueType.Object) continue;
                            ChatMessage m = ChatMessage.FromJson(v.GetObject());
                            if (m != null) UpsertMessageLocked(m);
                        }
                    }
                    string cursor = JsonX.Str(root, "cursor");
                    if (!string.IsNullOrEmpty(cursor)) _cursor = cursor;
                    _initialDone = true;
                }
            }
            catch
            {
            }
        }

        private static async Task SaveCacheSafeAsync()
        {
            try
            {
                string json = ExportCacheJson();
                string uid = null;
                lock (Gate) { if (_ownProfile != null) uid = _ownProfile.Id; }
                if (string.IsNullOrEmpty(uid) && AppState.Session != null) uid = AppState.Session.UserId;
                if (!string.IsNullOrEmpty(uid) && !string.IsNullOrEmpty(json)) await LocalStore.SaveAsync(uid, json);
            }
            catch
            {
            }
        }

        public static void SaveCacheAsync()
        {
            var ignore = SaveCacheSafeAsync();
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
            if (added.Count > 0) SaveCacheAsync();
            return added;
        }
    }
}
