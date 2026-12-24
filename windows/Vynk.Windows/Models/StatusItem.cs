using System;
using Vynk.Windows.Common;
using Windows.Data.Json;

namespace Vynk.Windows.Models
{
    /// <summary>A 24-hour status update.</summary>
    public sealed class StatusItem
    {
        public string Id;
        public string UserId;
        public string Kind = "text";
        public string Body;
        public string Caption;
        public string Background = "#176BFF";
        public string MediaPath;
        public string MediaMime;
        public string ThumbPath;
        public string Privacy = "contacts";
        public DateTimeOffset CreatedAt = DateTimeOffset.MinValue;
        public DateTimeOffset ExpiresAt = DateTimeOffset.MinValue;
        public bool Viewed;

        public bool IsExpired
        {
            get { return ExpiresAt > DateTimeOffset.MinValue && ExpiresAt <= DateTimeOffset.UtcNow; }
        }

        public static StatusItem FromJson(JsonObject o)
        {
            if (o == null) return null;
            StatusItem s = new StatusItem();
            s.Id = JsonX.Str(o, "id");
            if (string.IsNullOrEmpty(s.Id)) return null;
            s.UserId = JsonX.Str(o, "user_id");
            s.Kind = JsonX.Str(o, "kind", "text");
            s.Body = JsonX.Str(o, "body");
            s.Caption = JsonX.Str(o, "caption");
            s.Background = JsonX.Str(o, "background", "#176BFF");
            s.MediaPath = JsonX.Str(o, "media_path");
            s.MediaMime = JsonX.Str(o, "media_mime");
            s.ThumbPath = JsonX.Str(o, "thumb_path");
            s.Privacy = JsonX.Str(o, "privacy", "contacts");
            s.CreatedAt = JsonX.Ts(o, "created_at");
            s.ExpiresAt = JsonX.Ts(o, "expires_at");
            return s;
        }
    }
}
