using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Windows.ApplicationModel.Core;
using Windows.Data.Xml.Dom;
using Windows.UI.Core;
using Windows.UI.Notifications;

namespace Vynk.Windows.Services
{
    /// <summary>
    /// Local toast notifications for new messages found by SyncService while VYNK is open.
    /// No push service is used. The settings toggles in Settings decide whether toasts show at all,
    /// whether the sound plays and whether the message text is shown.
    /// </summary>
    public static class Notifications
    {
        public static void NotifyIncoming(Conversation c, List<ChatMessage> msgs)
        {
            try
            {
                if (c == null || msgs == null || msgs.Count == 0) return;
                if (!AppState.GetBool("notif_toasts", true)) return;
                if (c.Muted) return;
                ChatMessage last = msgs[msgs.Count - 1];
                string title;
                string text;
                if (c.IsGroup)
                {
                    title = string.IsNullOrEmpty(c.Name) ? "VYNK group" : c.Name;
                    Profile sender = SyncService.GetProfile(last.SenderId);
                    string senderName = sender != null ? sender.Name : "VYNK user";
                    text = msgs.Count > 1 ? msgs.Count + " new messages" : senderName + ": " + PreviewText(last);
                }
                else
                {
                    Profile peer = SyncService.GetProfile(c.PeerId);
                    title = peer != null ? peer.Name : "VYNK";
                    text = msgs.Count > 1 ? msgs.Count + " new messages" : PreviewText(last);
                }
                if (!AppState.GetBool("notif_preview", true)) text = "New message";
                bool sound = AppState.GetBool("notif_sound", true);

                string xml = "<toast><visual><binding template=\"ToastGeneric\"><text>" + Escape(title) +
                             "</text><text>" + Escape(text) + "</text></binding></visual>" +
                             (sound ? "" : "<audio silent=\"true\" />") + "</toast>";
                XmlDocument doc = new XmlDocument();
                doc.LoadXml(xml);
                ToastNotification toast = new ToastNotification(doc);
                ToastNotificationManager.CreateToastNotifier().Show(toast);
            }
            catch
            {
                // Toasts are optional; a phone without the notification service must not break sync.
            }
        }

        private static string PreviewText(ChatMessage m)
        {
            if (m == null) return "New message";
            if (m.IsDeleted) return "This message was deleted";
            if (m.IsSystem) return m.Body ?? "New message";
            if (!string.IsNullOrEmpty(m.Body)) return m.Body;
            if (m.Kind == "image") return "Photo";
            if (m.Kind == "video") return "Video";
            if (m.Kind == "voice" || m.Kind == "audio") return "Voice message";
            if (m.Kind == "file") return "Document: " + (string.IsNullOrEmpty(m.MediaName) ? "file" : m.MediaName);
            return "New message";
        }

        private static string Escape(string s)
        {
            if (string.IsNullOrEmpty(s)) return "";
            return s.Replace("&", "&amp;").Replace("<", "&lt;").Replace(">", "&gt;").Replace("\"", "&quot;").Replace("'", "&apos;");
        }
    }
}
