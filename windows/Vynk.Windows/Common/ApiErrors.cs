using System;
using Vynk.Windows.Services;
using Windows.Data.Json;

namespace Vynk.Windows.Common
{
    public sealed class VynkException : Exception
    {
        public VynkException(string message) : base(message) { }
    }

    /// <summary>Turns API errors into short, friendly messages.</summary>
    public static class ApiErrors
    {
        public static string From(ApiResponse r)
        {
            if (r == null) return "Request failed.";
            if (r.NetworkError)
            {
                return string.IsNullOrEmpty(r.Error) ? "Network error. Check your connection and try again." : r.Error;
            }
            string text = r.Text ?? "";
            JsonObject j = JsonX.ParseObject(text);
            if (j != null)
            {
                string[] keys = { "msg", "message", "error_description", "error", "hint" };
                foreach (string k in keys)
                {
                    string v = JsonX.Str(j, k);
                    if (!string.IsNullOrEmpty(v))
                    {
                        string code = JsonX.Str(j, "error_code", "");
                        string human = Humanize(v);
                        if (!string.IsNullOrEmpty(code) && human.IndexOf(code, StringComparison.OrdinalIgnoreCase) < 0)
                        {
                            return human + " (" + code + ")";
                        }
                        return human;
                    }
                }
            }
            if (text.Length > 0 && text.Length < 240 && text.IndexOf('<') < 0) return text;
            if (r.Code == 401) return "Your session ended. Please sign in again.";
            if (r.Code == 429) return "Too many requests. Wait a moment and try again.";
            return "Server error (HTTP " + r.Code + ").";
        }

        public static string Humanize(string msg)
        {
            if (string.IsNullOrEmpty(msg)) return "Request failed.";
            string m = msg.ToLowerInvariant();
            if (m.Contains("invalid login credentials")) return "Wrong email or password.";
            if (m.Contains("email not confirmed")) return "Confirm your email first, then sign in.";
            if (m.Contains("user already registered")) return "This email is already registered.";
            if (m.Contains("username_taken")) return "That username is already taken.";
            if (m.Contains("invalid_username")) return "Username must be 3-20 lowercase letters, numbers or _.";
            if (m.Contains("password") && (m.Contains("at least") || m.Contains("should be"))) return "Password must have at least 6 characters.";
            if (m.Contains("blocked")) return "This user is blocked.";
            if (m.Contains("rate limit") || m.Contains("too many")) return "Too many requests. Wait a moment and try again.";
            return msg;
        }
    }
}
