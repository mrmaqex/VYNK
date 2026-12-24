using System;
using System.Globalization;
using System.Text;
using Vynk.Windows.Models;
using Windows.UI;

namespace Vynk.Windows.Common
{
    /// <summary>Text, time and colour helpers.</summary>
    public static class Format
    {
        public static string Clock(long milliseconds)
        {
            if (milliseconds < 0) milliseconds = 0;
            long total = milliseconds / 1000;
            return (total / 60).ToString(CultureInfo.InvariantCulture) + ":" + (total % 60).ToString("00", CultureInfo.InvariantCulture);
        }

        public static string Duration(int milliseconds)
        {
            return Clock(milliseconds);
        }

        public static string ListTime(DateTimeOffset t)
        {
            if (t <= DateTimeOffset.MinValue.AddYears(1)) return "";
            DateTimeOffset local = t.ToLocalTime();
            DateTimeOffset now = DateTimeOffset.Now;
            if (local.Date == now.Date) return local.ToString("HH:mm", CultureInfo.InvariantCulture);
            if (local.Date == now.Date.AddDays(-1)) return "Yesterday";
            return local.ToString("dd/MM/yy", CultureInfo.InvariantCulture);
        }

        public static string TimeAgo(DateTimeOffset t)
        {
            if (t <= DateTimeOffset.MinValue.AddYears(1)) return "";
            TimeSpan diff = DateTimeOffset.UtcNow - t;
            if (diff.TotalSeconds < 60) return "just now";
            if (diff.TotalMinutes < 60) return ((int)diff.TotalMinutes) + "m ago";
            if (diff.TotalHours < 24) return ((int)diff.TotalHours) + "h ago";
            if (diff.TotalDays < 7) return ((int)diff.TotalDays) + "d ago";
            return t.ToLocalTime().ToString("dd MMM yyyy", CultureInfo.InvariantCulture);
        }

        public static string LastSeen(Profile p)
        {
            if (p == null || p.LastSeenAt <= DateTimeOffset.MinValue.AddYears(1)) return "last seen recently";
            return "last seen " + TimeAgo(p.LastSeenAt);
        }

        public static string Initial(string name)
        {
            if (string.IsNullOrEmpty(name)) return "?";
            string s = name.Trim();
            if (s.Length == 0) return "?";
            return char.ToUpperInvariant(s[0]).ToString();
        }

        public static string SanitizeFileName(string name)
        {
            if (string.IsNullOrEmpty(name)) return "file";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < name.Length && sb.Length < 60; i++)
            {
                char ch = name[i];
                if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '.' || ch == '_' || ch == '-')
                    sb.Append(ch);
                else
                    sb.Append('_');
            }
            string s = sb.ToString();
            return s.Length == 0 ? "file" : s;
        }

        public static Color ParseHex(string hex, Color fallback)
        {
            if (string.IsNullOrEmpty(hex)) return fallback;
            string h = hex.Trim();
            if (h.StartsWith("#", StringComparison.Ordinal)) h = h.Substring(1);
            try
            {
                if (h.Length == 6)
                {
                    byte r = byte.Parse(h.Substring(0, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                    byte g = byte.Parse(h.Substring(2, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                    byte b = byte.Parse(h.Substring(4, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                    return Color.FromArgb(255, r, g, b);
                }
                if (h.Length == 8)
                {
                    byte a = byte.Parse(h.Substring(0, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                    byte r = byte.Parse(h.Substring(2, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                    byte g = byte.Parse(h.Substring(4, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                    byte b = byte.Parse(h.Substring(6, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                    return Color.FromArgb(a, r, g, b);
                }
            }
            catch
            {
            }
            return fallback;
        }

        public static string Bytes(long bytes)
        {
            if (bytes < 1024) return bytes + " B";
            if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
            return ((double)bytes / (1024.0 * 1024.0)).ToString("0.0", CultureInfo.InvariantCulture) + " MB";
        }

        /// <summary>One-line chat list preview, like the Android app.</summary>
        public static string Preview(ChatMessage m, string myId, bool isGroup, string senderName)
        {
            if (m == null) return "";
            string text;
            if (m.IsDeleted) text = "This message was deleted";
            else if (m.Kind == "text" || m.Kind == "system") text = m.Body ?? "";
            else if (m.Kind == "image") text = "Photo" + (!string.IsNullOrEmpty(m.Body) ? " · " + m.Body : "");
            else if (m.Kind == "video") text = "Video" + (!string.IsNullOrEmpty(m.Body) ? " · " + m.Body : "");
            else if (m.Kind == "voice" || m.Kind == "audio") text = "Voice message " + Duration(m.MediaDurationMs);
            else if (m.Kind == "file") text = "Document: " + (string.IsNullOrEmpty(m.MediaName) ? "file" : m.MediaName);
            else text = m.Body ?? "";
            if (m.IsSystem) return text;
            if (myId != null && myId == m.SenderId) return "You: " + text;
            if (isGroup && !string.IsNullOrEmpty(senderName)) return senderName + ": " + text;
            return text;
        }

        public static string StatusText(StatusItem s)
        {
            if (s == null) return "";
            if (s.Kind == "image") return "Photo" + (!string.IsNullOrEmpty(s.Caption) ? " · " + s.Caption : "");
            if (s.Kind == "video") return "Video" + (!string.IsNullOrEmpty(s.Caption) ? " · " + s.Caption : "");
            return s.Body ?? "";
        }
    }
}
