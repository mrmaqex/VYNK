using System;
using System.Collections.Generic;
using Vynk.Windows.Common;
using Windows.Data.Json;
using Windows.Storage;

namespace Vynk.Windows.Services
{
    public sealed class SessionData
    {
        public string AccessToken;
        public string RefreshToken;
        public long ExpiresAt; // unix seconds
        public string UserId;
        public string Email;
        public string Username;
        public string DisplayName;
    }

    /// <summary>Keeps the login session and small settings in the app's local settings.</summary>
    public static class AppState
    {
        public const string AppVersion = "0.2.0";

        public static SessionData Session { get; private set; }

        public static bool IsLoggedIn
        {
            get { return Session != null && !string.IsNullOrEmpty(Session.AccessToken); }
        }

        public static event EventHandler SessionExpired;

        private static ApplicationDataContainer Settings
        {
            get { return ApplicationData.Current.LocalSettings; }
        }

        public static long NowSeconds()
        {
            return (long)(DateTimeOffset.UtcNow - new DateTimeOffset(1970, 1, 1, 0, 0, 0, TimeSpan.Zero)).TotalSeconds;
        }

        public static void RestoreSession()
        {
            try
            {
                string token = Get("access_token");
                if (string.IsNullOrEmpty(token))
                {
                    Session = null;
                    return;
                }
                long exp = 0;
                long.TryParse(Get("expires_at"), out exp);
                Session = new SessionData
                {
                    AccessToken = token,
                    RefreshToken = Get("refresh_token"),
                    ExpiresAt = exp,
                    UserId = Get("user_id"),
                    Email = Get("email"),
                    Username = Get("username"),
                    DisplayName = Get("display_name")
                };
            }
            catch
            {
                Session = null;
            }
        }

        private static string Get(string key)
        {
            object v;
            if (Settings.Values.TryGetValue(key, out v) && v is string) return (string)v;
            return null;
        }

        private static void Put(string key, string value)
        {
            if (value == null) Settings.Values.Remove(key);
            else Settings.Values[key] = value;
        }

        /// <summary>Stores access/refresh tokens and user fields returned by Supabase Auth.</summary>
        public static void SaveAuthJson(JsonObject json)
        {
            if (json == null) return;
            string access = JsonX.Str(json, "access_token");
            if (string.IsNullOrEmpty(access)) return;
            SessionData s = Session != null ? Clone(Session) : new SessionData();
            s.AccessToken = access;
            string refresh = JsonX.Str(json, "refresh_token");
            if (!string.IsNullOrEmpty(refresh)) s.RefreshToken = refresh;
            long expiresAt = JsonX.Long(json, "expires_at", 0);
            if (expiresAt <= 0)
            {
                long expiresIn = JsonX.Long(json, "expires_in", 3600);
                s.ExpiresAt = NowSeconds() + (expiresIn > 0 ? expiresIn : 3600);
            }
            else
            {
                s.ExpiresAt = expiresAt;
            }
            JsonObject user = JsonX.Obj(json, "user");
            if (user != null)
            {
                string uid = JsonX.Str(user, "id");
                if (!string.IsNullOrEmpty(uid)) s.UserId = uid;
                string email = JsonX.Str(user, "email");
                if (!string.IsNullOrEmpty(email)) s.Email = email;
                JsonObject meta = JsonX.Obj(user, "user_metadata");
                if (meta != null)
                {
                    string uname = JsonX.Str(meta, "username");
                    if (!string.IsNullOrEmpty(uname)) s.Username = uname;
                    string dname = JsonX.Str(meta, "display_name");
                    if (!string.IsNullOrEmpty(dname)) s.DisplayName = dname;
                }
            }
            Session = s;
            Persist();
        }

        private static SessionData Clone(SessionData x)
        {
            return new SessionData
            {
                AccessToken = x.AccessToken,
                RefreshToken = x.RefreshToken,
                ExpiresAt = x.ExpiresAt,
                UserId = x.UserId,
                Email = x.Email,
                Username = x.Username,
                DisplayName = x.DisplayName
            };
        }

        private static void Persist()
        {
            if (Session == null) return;
            Put("access_token", Session.AccessToken);
            Put("refresh_token", Session.RefreshToken);
            Put("expires_at", Session.ExpiresAt.ToString());
            Put("user_id", Session.UserId);
            Put("email", Session.Email);
            Put("username", Session.Username);
            Put("display_name", Session.DisplayName);
        }

        public static void UpdateSessionProfile(string username, string displayName)
        {
            if (Session == null) return;
            bool changed = false;
            if (!string.IsNullOrEmpty(username) && username != Session.Username)
            {
                Session.Username = username;
                changed = true;
            }
            if (!string.IsNullOrEmpty(displayName) && displayName != Session.DisplayName)
            {
                Session.DisplayName = displayName;
                changed = true;
            }
            if (changed) Persist();
        }

        public static void ClearSession()
        {
            Session = null;
            string[] keys = { "access_token", "refresh_token", "expires_at", "user_id", "email", "username", "display_name" };
            foreach (string k in keys)
            {
                try { Settings.Values.Remove(k); }
                catch { }
            }
            try
            {
                // Remove saved chat drafts too, so another account never sees them.
                List<string> drafts = new List<string>();
                foreach (string k in Settings.Values.Keys)
                {
                    if (k.StartsWith("draft_", StringComparison.Ordinal)) drafts.Add(k);
                }
                foreach (string k in drafts) Settings.Values.Remove(k);
            }
            catch
            {
            }
        }

        /// <summary>Reads a true/false setting saved in LocalSettings (notifications, etc.).</summary>
        public static bool GetBool(string key, bool fallback)
        {
            try
            {
                object v;
                if (Settings.Values.TryGetValue(key, out v) && v is bool) return (bool)v;
            }
            catch
            {
            }
            return fallback;
        }

        public static void SetBool(string key, bool value)
        {
            try { Settings.Values[key] = value; }
            catch { }
        }

        public static string GetString(string key, string fallback = null)
        {
            try
            {
                object v;
                if (Settings.Values.TryGetValue(key, out v) && v is string) return (string)v;
            }
            catch
            {
            }
            return fallback;
        }

        public static void SetString(string key, string value)
        {
            try
            {
                if (string.IsNullOrEmpty(value)) Settings.Values.Remove(key);
                else Settings.Values[key] = value;
            }
            catch
            {
            }
        }

        /// <summary>Per-chat unsent text, kept when the user leaves a chat or closes the app.</summary>
        public static string GetDraft(string conversationId)
        {
            if (string.IsNullOrEmpty(conversationId)) return "";
            return GetString("draft_" + conversationId, "") ?? "";
        }

        public static void SetDraft(string conversationId, string text)
        {
            if (string.IsNullOrEmpty(conversationId)) return;
            SetString("draft_" + conversationId, text);
        }

        public static void RaiseSessionExpired()
        {
            ClearSession();
            EventHandler h = SessionExpired;
            if (h != null) h(null, EventArgs.Empty);
        }
    }
}
