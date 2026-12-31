using System;
using Vynk.Windows.Common;
using Windows.Data.Json;

namespace Vynk.Windows.Models
{
    /// <summary>User profile shown in chats, contacts, search results and profile pages.</summary>
    public sealed class Profile
    {
        // Properties, not fields: classic {Binding} in .NET Native only reads public properties.
        public string Id { get; set; }
        public string Username { get; set; }
        public string DisplayName { get; set; }
        public string Bio { get; set; }
        public string AvatarUrl { get; set; }
        public bool? IsOnline { get; set; }
        public DateTimeOffset LastSeenAt { get; set; } = DateTimeOffset.MinValue;
        public DateTimeOffset CreatedAt { get; set; } = DateTimeOffset.MinValue;
        public bool IsSelf { get; set; }
        public bool IsContact { get; set; }
        public bool IsFavorite { get; set; }
        public bool CanMessage { get; set; } = true;
        // My own privacy settings (present on the own profile returned by vynk_sync).
        public string PrivacyLastSeen { get; set; }
        public string PrivacyOnline { get; set; }
        public string PrivacyProfile { get; set; }
        public bool? PrivacyReadReceipts { get; set; }

        public string Name
        {
            get
            {
                if (!string.IsNullOrEmpty(DisplayName)) return DisplayName;
                if (!string.IsNullOrEmpty(Username)) return Username;
                return "Vynk user";
            }
        }

        public string Handle
        {
            get { return string.IsNullOrEmpty(Username) ? "" : "@" + Username; }
        }

        public static Profile FromJson(JsonObject o)
        {
            if (o == null) return null;
            Profile p = new Profile();
            p.Id = JsonX.Str(o, "id");
            if (string.IsNullOrEmpty(p.Id)) return null;
            p.Username = JsonX.Str(o, "username");
            p.DisplayName = JsonX.Str(o, "display_name");
            p.Bio = JsonX.Str(o, "bio");
            p.AvatarUrl = JsonX.Str(o, "avatar_url");
            p.IsOnline = JsonX.BoolOrNull(o, "is_online");
            p.LastSeenAt = JsonX.Ts(o, "last_seen_at");
            p.CreatedAt = JsonX.Ts(o, "created_at");
            p.IsSelf = JsonX.Bool(o, "is_self", false);
            p.IsContact = JsonX.Bool(o, "is_contact", false);
            p.IsFavorite = JsonX.Bool(o, "is_favorite", false);
            p.CanMessage = JsonX.Bool(o, "can_message", true);
            p.PrivacyLastSeen = JsonX.Str(o, "privacy_last_seen");
            p.PrivacyOnline = JsonX.Str(o, "privacy_online");
            p.PrivacyProfile = JsonX.Str(o, "privacy_profile");
            p.PrivacyReadReceipts = JsonX.BoolOrNull(o, "privacy_read_receipts");
            return p;
        }

        /// <summary>Writes the profile back out for the on-device history cache.</summary>
        public JsonObject ToJson()
        {
            JsonObject o = new JsonObject();
            o["id"] = JsonValue.CreateStringValue(Id ?? "");
            if (Username != null) o["username"] = JsonValue.CreateStringValue(Username);
            if (DisplayName != null) o["display_name"] = JsonValue.CreateStringValue(DisplayName);
            if (Bio != null) o["bio"] = JsonValue.CreateStringValue(Bio);
            if (AvatarUrl != null) o["avatar_url"] = JsonValue.CreateStringValue(AvatarUrl);
            if (IsOnline.HasValue) o["is_online"] = JsonValue.CreateBooleanValue(IsOnline.Value);
            if (LastSeenAt > DateTimeOffset.MinValue.AddYears(1)) o["last_seen_at"] = JsonValue.CreateStringValue(JsonX.Iso(LastSeenAt));
            if (CreatedAt > DateTimeOffset.MinValue.AddYears(1)) o["created_at"] = JsonValue.CreateStringValue(JsonX.Iso(CreatedAt));
            o["is_self"] = JsonValue.CreateBooleanValue(IsSelf);
            o["is_contact"] = JsonValue.CreateBooleanValue(IsContact);
            o["is_favorite"] = JsonValue.CreateBooleanValue(IsFavorite);
            o["can_message"] = JsonValue.CreateBooleanValue(CanMessage);
            if (!string.IsNullOrEmpty(PrivacyLastSeen)) o["privacy_last_seen"] = JsonValue.CreateStringValue(PrivacyLastSeen);
            if (!string.IsNullOrEmpty(PrivacyOnline)) o["privacy_online"] = JsonValue.CreateStringValue(PrivacyOnline);
            if (!string.IsNullOrEmpty(PrivacyProfile)) o["privacy_profile"] = JsonValue.CreateStringValue(PrivacyProfile);
            if (PrivacyReadReceipts.HasValue) o["privacy_read_receipts"] = JsonValue.CreateBooleanValue(PrivacyReadReceipts.Value);
            return o;
        }
    }
}
