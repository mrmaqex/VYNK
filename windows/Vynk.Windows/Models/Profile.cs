using System;
using Vynk.Windows.Common;
using Windows.Data.Json;

namespace Vynk.Windows.Models
{
    /// <summary>User profile shown in chats, contacts, search results and profile pages.</summary>
    public sealed class Profile
    {
        public string Id;
        public string Username;
        public string DisplayName;
        public string Bio;
        public string AvatarUrl;
        public bool? IsOnline;
        public DateTimeOffset LastSeenAt = DateTimeOffset.MinValue;
        public DateTimeOffset CreatedAt = DateTimeOffset.MinValue;
        public bool IsSelf;
        public bool IsContact;
        public bool IsFavorite;
        public bool CanMessage = true;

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
            return p;
        }
    }
}
