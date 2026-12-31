using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Windows.Data.Json;
using Windows.Web.Http;

namespace Vynk.Windows.Services
{
    /// <summary>Typed wrappers around the VYNK Supabase RPCs, PostgREST tables and Storage buckets.</summary>
    public static class VynkService
    {
        private static void Require(ApiResponse r)
        {
            if (!r.Ok) throw new VynkException(ApiErrors.From(r));
        }

        private static JsonObject ObjectOf(ApiResponse r)
        {
            Require(r);
            JsonObject o = JsonX.ParseObject(r.Text);
            if (o == null) throw new VynkException("Bad server response.");
            return o;
        }

        private static JsonArray ArrayOf(ApiResponse r)
        {
            Require(r);
            return JsonX.ParseArray(r.Text) ?? new JsonArray();
        }

        public static async Task<JsonObject> RpcObjectAsync(string fn, JsonObject args)
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/rpc/" + fn, args == null ? "{}" : args.Stringify(), true);
            return ObjectOf(r);
        }

        public static async Task<JsonArray> RpcArrayAsync(string fn, JsonObject args)
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/rpc/" + fn, args == null ? "{}" : args.Stringify(), true);
            return ArrayOf(r);
        }

        public static async Task RpcVoidAsync(string fn, JsonObject args)
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/rpc/" + fn, args == null ? "{}" : args.Stringify(), true);
            Require(r);
        }

        public static async Task<string> RpcStringAsync(string fn, JsonObject args)
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/rpc/" + fn, args == null ? "{}" : args.Stringify(), true);
            Require(r);
            string text = (r.Text ?? "").Trim();
            try
            {
                IJsonValue v = JsonValue.Parse(text);
                if (v.ValueType == JsonValueType.String) return v.GetString();
                if (v.ValueType == JsonValueType.Null) return null;
            }
            catch
            {
            }
            return text.Trim('"');
        }

        /// <summary>Inserts a message row. On a duplicate client_uuid (409) it returns the stored row.</summary>
        public static async Task<JsonObject> InsertMessageAsync(JsonObject row)
        {
            JsonArray rows = new JsonArray();
            rows.Add(row);
            Dictionary<string, string> headers = new Dictionary<string, string>();
            headers["Prefer"] = "return=representation";
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/messages", rows.Stringify(), true, headers: headers);
            if (r.Code == 409)
            {
                return await FindMessageByClientUuidAsync(JsonX.Str(row, "client_uuid"), JsonX.Str(row, "sender_id"));
            }
            Require(r);
            JsonArray arr = JsonX.ParseArray(r.Text);
            if (arr != null && arr.Count > 0 && arr[0].ValueType == JsonValueType.Object)
            {
                return arr[0].GetObject();
            }
            return await FindMessageByClientUuidAsync(JsonX.Str(row, "client_uuid"), JsonX.Str(row, "sender_id"));
        }

        private static async Task<JsonObject> FindMessageByClientUuidAsync(string clientUuid, string senderId)
        {
            string q = "/rest/v1/messages?client_uuid=eq." + Uri.EscapeDataString(clientUuid ?? "") +
                       "&sender_id=eq." + Uri.EscapeDataString(senderId ?? "") + "&select=*";
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Get, q, null, true);
            Require(r);
            JsonArray arr = JsonX.ParseArray(r.Text);
            if (arr == null || arr.Count == 0) throw new VynkException("Message was not saved.");
            return arr[0].GetObject();
        }

        public static async Task UploadMediaAsync(string path, byte[] bytes, string contentType)
        {
            await UploadMediaAsync("media", path, bytes, contentType);
        }

        public static async Task UploadMediaAsync(string bucket, string path, byte[] bytes, string contentType)
        {
            // x-upsert lets a retry replace the same file; 409 also means the file is already there.
            Dictionary<string, string> headers = new Dictionary<string, string>();
            headers["x-upsert"] = "true";
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/storage/v1/object/" + bucket + "/" + path, null, true,
                bytes, string.IsNullOrEmpty(contentType) ? "application/octet-stream" : contentType, headers: headers);
            if (!r.Ok && r.Code != 409) throw new VynkException(ApiErrors.From(r));
        }

        /// <summary>Edits the text of one of my messages.</summary>
        public static async Task<JsonObject> EditMessageAsync(string messageId, string body)
        {
            JsonObject a = new JsonObject();
            a["p_message"] = JsonValue.CreateStringValue(messageId);
            a["p_body"] = JsonValue.CreateStringValue(body);
            a["p_delete"] = JsonValue.CreateBooleanValue(false);
            return await RpcObjectAsync("update_message", a);
        }

        /// <summary>Deletes one of my messages for everyone in the chat.</summary>
        public static async Task<JsonObject> DeleteMessageAsync(string messageId)
        {
            JsonObject a = new JsonObject();
            a["p_message"] = JsonValue.CreateStringValue(messageId);
            a["p_delete"] = JsonValue.CreateBooleanValue(true);
            return await RpcObjectAsync("update_message", a);
        }

        /// <summary>Creates a group conversation and returns its id.</summary>
        public static async Task<string> CreateGroupAsync(string name, IEnumerable<string> memberIds)
        {
            JsonObject a = new JsonObject();
            a["p_name"] = JsonValue.CreateStringValue(name);
            JsonArray ids = new JsonArray();
            if (memberIds != null)
            {
                foreach (string id in memberIds)
                {
                    if (!string.IsNullOrEmpty(id)) ids.Add(JsonValue.CreateStringValue(id));
                }
            }
            a["p_member_ids"] = ids;
            return await RpcStringAsync("create_group", a);
        }

        /// <summary>Saves my display name, bio and (optional) new avatar path.</summary>
        public static async Task<JsonObject> UpdateMyProfileAsync(string displayName, string bio, string avatarPath)
        {
            JsonObject a = new JsonObject();
            a["p_display_name"] = JsonValue.CreateStringValue(displayName ?? "");
            a["p_bio"] = JsonValue.CreateStringValue(bio ?? "");
            if (!string.IsNullOrEmpty(avatarPath)) a["p_avatar_url"] = JsonValue.CreateStringValue(avatarPath);
            return await RpcObjectAsync("update_my_profile", a);
        }

        /// <summary>Creates a photo status. The photo must already be uploaded to the statuses bucket.</summary>
        public static async Task<JsonObject> CreatePhotoStatusAsync(string mediaPath, string mime, string caption)
        {
            return await CreatePhotoStatusAsync(mediaPath, mime, caption, "contacts", null);
        }

        public static async Task<JsonObject> CreatePhotoStatusAsync(string mediaPath, string mime, string caption, string privacy, IEnumerable<string> audienceIds)
        {
            JsonObject a = new JsonObject();
            a["p_kind"] = JsonValue.CreateStringValue("image");
            a["p_media_path"] = JsonValue.CreateStringValue(mediaPath);
            a["p_media_mime"] = JsonValue.CreateStringValue(mime);
            a["p_background"] = JsonValue.CreateStringValue("#176BFF");
            AddStatusPrivacy(a, privacy, audienceIds);
            if (!string.IsNullOrEmpty(caption)) a["p_caption"] = JsonValue.CreateStringValue(caption);
            return await RpcObjectAsync("create_status", a);
        }

        /// <summary>Creates a video status. The video must already be uploaded to the statuses bucket.</summary>
        public static async Task<JsonObject> CreateVideoStatusAsync(string mediaPath, string mime, string caption, string thumbPath, string privacy, IEnumerable<string> audienceIds)
        {
            JsonObject a = new JsonObject();
            a["p_kind"] = JsonValue.CreateStringValue("video");
            a["p_media_path"] = JsonValue.CreateStringValue(mediaPath);
            a["p_media_mime"] = JsonValue.CreateStringValue(mime);
            if (!string.IsNullOrEmpty(thumbPath)) a["p_thumb_path"] = JsonValue.CreateStringValue(thumbPath);
            a["p_background"] = JsonValue.CreateStringValue("#176BFF");
            AddStatusPrivacy(a, privacy, audienceIds);
            if (!string.IsNullOrEmpty(caption)) a["p_caption"] = JsonValue.CreateStringValue(caption);
            return await RpcObjectAsync("create_status", a);
        }

        private static void AddStatusPrivacy(JsonObject a, string privacy, IEnumerable<string> audienceIds)
        {
            string priv = privacy == "selected" || privacy == "excluded" ? privacy : "contacts";
            a["p_privacy"] = JsonValue.CreateStringValue(priv);
            if (priv != "contacts")
            {
                JsonArray ids = new JsonArray();
                if (audienceIds != null)
                {
                    foreach (string id in audienceIds)
                    {
                        if (!string.IsNullOrEmpty(id)) ids.Add(JsonValue.CreateStringValue(id));
                    }
                }
                a["p_audience"] = ids;
            }
        }

        public static async Task<byte[]> DownloadMediaAsync(string bucket, string path)
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Get, "/storage/v1/object/authenticated/" + bucket + "/" + path, null, true);
            if (!r.Ok) throw new VynkException(ApiErrors.From(r));
            return r.Bytes ?? new byte[0];
        }

        public static async Task AckConversationAsync(string conversationId, bool read)
        {
            JsonObject a = new JsonObject();
            a["p_conversation"] = JsonValue.CreateStringValue(conversationId);
            a["p_read"] = JsonValue.CreateBooleanValue(read);
            await RpcVoidAsync("ack_conversation", a);
        }

        public static async Task HeartbeatAsync()
        {
            JsonObject a = new JsonObject();
            a["p_online"] = JsonValue.CreateBooleanValue(true);
            await RpcVoidAsync("heartbeat", a);
        }

        public static async Task<JsonArray> SearchUsersAsync(string query)
        {
            JsonObject a = new JsonObject();
            a["p_query"] = JsonValue.CreateStringValue(query);
            a["p_limit"] = JsonValue.CreateNumberValue(30);
            a["p_offset"] = JsonValue.CreateNumberValue(0);
            return await RpcArrayAsync("search_users", a);
        }

        public static async Task<JsonObject> GetPublicProfileAsync(string userId)
        {
            JsonObject a = new JsonObject();
            a["p_user"] = JsonValue.CreateStringValue(userId);
            return await RpcObjectAsync("get_public_profile", a);
        }

        public static async Task<string> GetOrCreateDirectAsync(string otherId)
        {
            JsonObject a = new JsonObject();
            a["p_other"] = JsonValue.CreateStringValue(otherId);
            return await RpcStringAsync("get_or_create_direct_conversation", a);
        }

        public static async Task SetContactAsync(string contactId, bool add)
        {
            await SetContactAsync(contactId, add, null);
        }

        /// <summary>Adds or removes a contact and optionally sets the favorite flag.</summary>
        public static async Task SetContactAsync(string contactId, bool add, bool? favorite)
        {
            JsonObject a = new JsonObject();
            a["p_contact"] = JsonValue.CreateStringValue(contactId);
            a["p_add"] = JsonValue.CreateBooleanValue(add);
            if (favorite.HasValue) a["p_favorite"] = JsonValue.CreateBooleanValue(favorite.Value);
            await RpcVoidAsync("set_contact", a);
        }

        public static async Task BlockUserAsync(string userId, bool block)
        {
            JsonObject a = new JsonObject();
            a["p_user"] = JsonValue.CreateStringValue(userId);
            await RpcVoidAsync(block ? "block_user" : "unblock_user", a);
        }

        /// <summary>Best-effort typing heartbeat (failures are ignored).</summary>
        public static async Task UpsertTypingAsync(string conversationId, string userId)
        {
            try
            {
                JsonObject row = new JsonObject();
                row["conversation_id"] = JsonValue.CreateStringValue(conversationId);
                row["user_id"] = JsonValue.CreateStringValue(userId);
                JsonArray rows = new JsonArray();
                rows.Add(row);
                Dictionary<string, string> headers = new Dictionary<string, string>();
                headers["Prefer"] = "resolution=merge-duplicates,return=minimal";
                await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/typing_status?on_conflict=conversation_id,user_id",
                    rows.Stringify(), true, headers: headers);
            }
            catch
            {
            }
        }

        public static async Task DeleteTypingAsync(string conversationId, string userId)
        {
            try
            {
                await SupabaseClient.SendAsync(HttpMethod.Delete,
                    "/rest/v1/typing_status?conversation_id=eq." + conversationId + "&user_id=eq." + userId, null, true);
            }
            catch
            {
            }
        }

        public static async Task<JsonArray> GetMessagesBeforeAsync(string conversationId, DateTimeOffset before)
        {
            string q = "/rest/v1/messages?conversation_id=eq." + Uri.EscapeDataString(conversationId) +
                       "&created_at=lt." + Uri.EscapeDataString(JsonX.Iso(before)) +
                       "&order=created_at.desc&limit=30&select=*";
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Get, q, null, true);
            Require(r);
            return JsonX.ParseArray(r.Text) ?? new JsonArray();
        }

        public static async Task<JsonArray> GetStatusesAsync()
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Get, "/rest/v1/statuses?select=*&order=created_at.desc", null, true);
            return ArrayOf(r);
        }

        public static async Task<JsonArray> GetStatusViewsAsync(string myId)
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Get, "/rest/v1/status_views?select=status_id&viewer_id=eq." + Uri.EscapeDataString(myId ?? ""), null, true);
            return ArrayOf(r);
        }

        public static async Task<JsonObject> CreateTextStatusAsync(string body, string backgroundHex)
        {
            return await CreateTextStatusAsync(body, backgroundHex, "contacts", null);
        }

        public static async Task<JsonObject> CreateTextStatusAsync(string body, string backgroundHex, string privacy, IEnumerable<string> audienceIds)
        {
            JsonObject a = new JsonObject();
            a["p_kind"] = JsonValue.CreateStringValue("text");
            a["p_body"] = JsonValue.CreateStringValue(body);
            a["p_background"] = JsonValue.CreateStringValue(string.IsNullOrEmpty(backgroundHex) ? "#176BFF" : backgroundHex);
            AddStatusPrivacy(a, privacy, audienceIds);
            return await RpcObjectAsync("create_status", a);
        }

        /// <summary>Lists the viewers of one of my statuses, newest first.</summary>
        public static async Task<JsonArray> GetStatusViewersAsync(string statusId)
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Get,
                "/rest/v1/status_views?select=viewer_id&status_id=eq." + Uri.EscapeDataString(statusId ?? "") + "&order=viewed_at.desc", null, true);
            return ArrayOf(r);
        }

        /// <summary>Saves my privacy settings without touching name, bio or avatar.</summary>
        public static async Task<JsonObject> UpdatePrivacyAsync(string lastSeen, string online, string profile, bool readReceipts)
        {
            JsonObject a = new JsonObject();
            a["p_privacy_last_seen"] = JsonValue.CreateStringValue(lastSeen ?? "contacts");
            a["p_privacy_online"] = JsonValue.CreateStringValue(online ?? "contacts");
            a["p_privacy_profile"] = JsonValue.CreateStringValue(profile ?? "contacts");
            a["p_privacy_read_receipts"] = JsonValue.CreateBooleanValue(readReceipts);
            return await RpcObjectAsync("update_my_profile", a);
        }

        // ---------------------------------------------------------------
        // Conversation actions, groups, contacts, blocks, reports
        // ---------------------------------------------------------------

        public static async Task SetConversationFlagsAsync(string conversationId, bool? muted, bool? pinned, bool? archived, bool? markedUnread)
        {
            JsonObject a = new JsonObject();
            a["p_conversation"] = JsonValue.CreateStringValue(conversationId);
            if (muted.HasValue) a["p_muted"] = JsonValue.CreateBooleanValue(muted.Value);
            if (pinned.HasValue) a["p_pinned"] = JsonValue.CreateBooleanValue(pinned.Value);
            if (archived.HasValue) a["p_archived"] = JsonValue.CreateBooleanValue(archived.Value);
            if (markedUnread.HasValue) a["p_marked_unread"] = JsonValue.CreateBooleanValue(markedUnread.Value);
            await RpcVoidAsync("set_conversation_flags", a);
        }

        public static async Task<JsonArray> GetConversationMembersAsync(string conversationId)
        {
            JsonObject a = new JsonObject();
            a["p_conversation"] = JsonValue.CreateStringValue(conversationId);
            return await RpcArrayAsync("get_conversation_members", a);
        }

        public static async Task AddGroupMemberAsync(string conversationId, string userId)
        {
            JsonObject a = new JsonObject();
            a["p_conversation"] = JsonValue.CreateStringValue(conversationId);
            a["p_user"] = JsonValue.CreateStringValue(userId);
            await RpcVoidAsync("add_group_member", a);
        }

        public static async Task RemoveGroupMemberAsync(string conversationId, string userId)
        {
            JsonObject a = new JsonObject();
            a["p_conversation"] = JsonValue.CreateStringValue(conversationId);
            a["p_user"] = JsonValue.CreateStringValue(userId);
            await RpcVoidAsync("remove_group_member", a);
        }

        public static async Task SetGroupAdminAsync(string conversationId, string userId, bool isAdmin)
        {
            JsonObject a = new JsonObject();
            a["p_conversation"] = JsonValue.CreateStringValue(conversationId);
            a["p_user"] = JsonValue.CreateStringValue(userId);
            a["p_is_admin"] = JsonValue.CreateBooleanValue(isAdmin);
            await RpcVoidAsync("set_group_admin", a);
        }

        public static async Task UpdateGroupInfoAsync(string conversationId, string name, string description, string avatarPath)
        {
            JsonObject a = new JsonObject();
            a["p_conversation"] = JsonValue.CreateStringValue(conversationId);
            if (name != null) a["p_name"] = JsonValue.CreateStringValue(name);
            if (description != null) a["p_description"] = JsonValue.CreateStringValue(description);
            if (avatarPath != null) a["p_avatar_url"] = JsonValue.CreateStringValue(avatarPath);
            await RpcVoidAsync("update_group_info", a);
        }

        public static async Task LeaveGroupAsync(string conversationId)
        {
            JsonObject a = new JsonObject();
            a["p_conversation"] = JsonValue.CreateStringValue(conversationId);
            await RpcVoidAsync("leave_group", a);
        }

        public static async Task<JsonArray> ListBlockedUsersAsync()
        {
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/rpc/list_blocked_users", "{}", true);
            return ArrayOf(r);
        }

        public static async Task ReportUserAsync(string userId, string category, string details)
        {
            JsonObject a = new JsonObject();
            a["p_reported"] = JsonValue.CreateStringValue(userId);
            a["p_category"] = JsonValue.CreateStringValue(string.IsNullOrEmpty(category) ? "other" : category);
            a["p_details"] = JsonValue.CreateStringValue(details ?? "");
            await RpcVoidAsync("report_user", a);
        }

        public static async Task ViewStatusAsync(string statusId)
        {
            JsonObject a = new JsonObject();
            a["p_status"] = JsonValue.CreateStringValue(statusId);
            await RpcVoidAsync("view_status", a);
        }

        public static async Task DeleteStatusAsync(string statusId)
        {
            JsonObject a = new JsonObject();
            a["p_status"] = JsonValue.CreateStringValue(statusId);
            await RpcVoidAsync("delete_my_status", a);
        }

        public static async Task<JsonArray> GetProfilesAsync(IEnumerable<string> ids)
        {
            List<string> list = new List<string>(ids);
            if (list.Count == 0) return new JsonArray();
            string inList = string.Join(",", list);
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Get, "/rest/v1/public_profiles?id=in.(" + inList + ")&select=*", null, true);
            return ArrayOf(r);
        }
    }
}
