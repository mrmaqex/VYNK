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
            JsonObject a = new JsonObject();
            a["p_kind"] = JsonValue.CreateStringValue("image");
            a["p_media_path"] = JsonValue.CreateStringValue(mediaPath);
            a["p_media_mime"] = JsonValue.CreateStringValue(mime);
            a["p_background"] = JsonValue.CreateStringValue("#176BFF");
            a["p_privacy"] = JsonValue.CreateStringValue("contacts");
            if (!string.IsNullOrEmpty(caption)) a["p_caption"] = JsonValue.CreateStringValue(caption);
            return await RpcObjectAsync("create_status", a);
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
            JsonObject a = new JsonObject();
            a["p_contact"] = JsonValue.CreateStringValue(contactId);
            a["p_add"] = JsonValue.CreateBooleanValue(add);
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
            JsonObject a = new JsonObject();
            a["p_kind"] = JsonValue.CreateStringValue("text");
            a["p_body"] = JsonValue.CreateStringValue(body);
            a["p_background"] = JsonValue.CreateStringValue(string.IsNullOrEmpty(backgroundHex) ? "#176BFF" : backgroundHex);
            a["p_privacy"] = JsonValue.CreateStringValue("contacts");
            return await RpcObjectAsync("create_status", a);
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
