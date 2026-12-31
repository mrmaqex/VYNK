using System;
using Vynk.Windows.Common;
using Windows.Data.Json;

namespace Vynk.Windows.Models
{
    /// <summary>One server message row.</summary>
    public sealed class ChatMessage
    {
        public string Id;
        public string ClientUuid;
        public string ConversationId;
        public string SenderId;
        public string Kind = "text";
        public string Body;
        public string ReplyToId;
        public string MediaPath;
        public string MediaMime;
        public string MediaName;
        public long MediaSize;
        public int MediaDurationMs;
        public int MediaWidth;
        public int MediaHeight;
        public DateTimeOffset EditedAt = DateTimeOffset.MinValue;
        public DateTimeOffset DeletedAt = DateTimeOffset.MinValue;
        public DateTimeOffset CreatedAt = DateTimeOffset.MinValue;
        public DateTimeOffset UpdatedAt = DateTimeOffset.MinValue;
        public bool ReceiptDelivered;
        public bool ReceiptRead;

        public bool IsDeleted
        {
            get { return DeletedAt > DateTimeOffset.MinValue; }
        }

        public bool IsSystem
        {
            get { return Kind == "system"; }
        }

        public static ChatMessage FromJson(JsonObject o)
        {
            if (o == null) return null;
            ChatMessage m = new ChatMessage();
            m.Id = JsonX.Str(o, "id");
            if (string.IsNullOrEmpty(m.Id)) return null;
            m.ClientUuid = JsonX.Str(o, "client_uuid");
            m.ConversationId = JsonX.Str(o, "conversation_id");
            m.SenderId = JsonX.Str(o, "sender_id");
            m.Kind = JsonX.Str(o, "kind", "text");
            m.Body = JsonX.Str(o, "body");
            m.ReplyToId = JsonX.Str(o, "reply_to_id");
            m.MediaPath = JsonX.Str(o, "media_path");
            m.MediaMime = JsonX.Str(o, "media_mime");
            m.MediaName = JsonX.Str(o, "media_name");
            m.MediaSize = JsonX.Long(o, "media_size", 0);
            m.MediaDurationMs = JsonX.Int(o, "media_duration_ms", 0);
            m.MediaWidth = JsonX.Int(o, "media_width", 0);
            m.MediaHeight = JsonX.Int(o, "media_height", 0);
            m.EditedAt = JsonX.Ts(o, "edited_at");
            m.DeletedAt = JsonX.Ts(o, "deleted_at");
            m.CreatedAt = JsonX.Ts(o, "created_at");
            m.UpdatedAt = JsonX.Ts(o, "updated_at");
            return m;
        }

        /// <summary>Writes the row back out for the on-device history cache.</summary>
        public JsonObject ToJson()
        {
            JsonObject o = new JsonObject();
            o["id"] = JsonValue.CreateStringValue(Id ?? "");
            if (!string.IsNullOrEmpty(ClientUuid)) o["client_uuid"] = JsonValue.CreateStringValue(ClientUuid);
            o["conversation_id"] = JsonValue.CreateStringValue(ConversationId ?? "");
            o["sender_id"] = JsonValue.CreateStringValue(SenderId ?? "");
            o["kind"] = JsonValue.CreateStringValue(string.IsNullOrEmpty(Kind) ? "text" : Kind);
            if (Body != null) o["body"] = JsonValue.CreateStringValue(Body);
            if (!string.IsNullOrEmpty(ReplyToId)) o["reply_to_id"] = JsonValue.CreateStringValue(ReplyToId);
            if (!string.IsNullOrEmpty(MediaPath)) o["media_path"] = JsonValue.CreateStringValue(MediaPath);
            if (!string.IsNullOrEmpty(MediaMime)) o["media_mime"] = JsonValue.CreateStringValue(MediaMime);
            if (!string.IsNullOrEmpty(MediaName)) o["media_name"] = JsonValue.CreateStringValue(MediaName);
            if (MediaSize > 0) o["media_size"] = JsonValue.CreateNumberValue(MediaSize);
            if (MediaDurationMs > 0) o["media_duration_ms"] = JsonValue.CreateNumberValue(MediaDurationMs);
            if (MediaWidth > 0) o["media_width"] = JsonValue.CreateNumberValue(MediaWidth);
            if (MediaHeight > 0) o["media_height"] = JsonValue.CreateNumberValue(MediaHeight);
            if (EditedAt > DateTimeOffset.MinValue.AddYears(1)) o["edited_at"] = JsonValue.CreateStringValue(JsonX.Iso(EditedAt));
            if (DeletedAt > DateTimeOffset.MinValue.AddYears(1)) o["deleted_at"] = JsonValue.CreateStringValue(JsonX.Iso(DeletedAt));
            if (CreatedAt > DateTimeOffset.MinValue.AddYears(1)) o["created_at"] = JsonValue.CreateStringValue(JsonX.Iso(CreatedAt));
            if (UpdatedAt > DateTimeOffset.MinValue.AddYears(1)) o["updated_at"] = JsonValue.CreateStringValue(JsonX.Iso(UpdatedAt));
            return o;
        }
    }
}
