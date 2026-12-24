using System;
using Vynk.Windows.Common;
using Windows.Data.Json;

namespace Vynk.Windows.Models
{
    /// <summary>Direct or group conversation with per-user flags, as returned by vynk_sync.</summary>
    public sealed class Conversation
    {
        public string Id;
        public string Type = "direct";
        public string Name;
        public string Description;
        public string AvatarUrl;
        public string CreatedBy;
        public string PeerId;
        public string Role = "member";
        public int MembersCount = 2;
        public bool Muted;
        public bool Pinned;
        public bool Archived;
        public bool MarkedUnread;
        public int UnreadCount;
        public DateTimeOffset JoinedAt = DateTimeOffset.MinValue;
        public DateTimeOffset LastReadAt = DateTimeOffset.MinValue;
        public DateTimeOffset UpdatedAt = DateTimeOffset.MinValue;

        public string LastMessageId;
        public string LastMessageSenderId;
        public string LastMessageKind;
        public string LastMessageBody;
        public string LastMessageMediaName;
        public int LastMessageDuration;
        public DateTimeOffset LastMessageAt = DateTimeOffset.MinValue;

        public bool IsGroup
        {
            get { return Type == "group"; }
        }

        public static Conversation FromJson(JsonObject o)
        {
            if (o == null) return null;
            Conversation c = new Conversation();
            c.Id = JsonX.Str(o, "id");
            if (string.IsNullOrEmpty(c.Id)) return null;
            c.Type = JsonX.Str(o, "type", "direct");
            c.Name = JsonX.Str(o, "name");
            c.Description = JsonX.Str(o, "description");
            c.AvatarUrl = JsonX.Str(o, "avatar_url");
            c.CreatedBy = JsonX.Str(o, "created_by");
            c.PeerId = JsonX.Str(o, "peer_id");
            c.Role = JsonX.Str(o, "role", "member");
            c.MembersCount = JsonX.Int(o, "members_count", 2);
            c.Muted = JsonX.Bool(o, "muted", false);
            c.Pinned = JsonX.Bool(o, "pinned", false);
            c.Archived = JsonX.Bool(o, "archived", false);
            c.MarkedUnread = JsonX.Bool(o, "marked_unread", false);
            c.UnreadCount = JsonX.Int(o, "unread_count", 0);
            c.JoinedAt = JsonX.Ts(o, "joined_at");
            c.LastReadAt = JsonX.Ts(o, "last_read_at");
            c.UpdatedAt = JsonX.Ts(o, "updated_at");
            JsonObject lm = JsonX.Obj(o, "last_message");
            if (lm != null)
            {
                c.LastMessageId = JsonX.Str(lm, "id");
                c.LastMessageSenderId = JsonX.Str(lm, "sender_id");
                c.LastMessageKind = JsonX.Str(lm, "kind");
                c.LastMessageBody = JsonX.Str(lm, "body");
                c.LastMessageMediaName = JsonX.Str(lm, "media_name");
                c.LastMessageDuration = JsonX.Int(lm, "media_duration_ms", 0);
                c.LastMessageAt = JsonX.Ts(lm, "created_at");
            }
            return c;
        }
    }
}
