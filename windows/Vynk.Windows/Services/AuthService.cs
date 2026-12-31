using System;
using System.Collections.Generic;
using System.Threading;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Windows.Data.Json;
using Windows.Web.Http;

namespace Vynk.Windows.Services
{
    public sealed class SignUpResult
    {
        public bool NeedsEmailConfirmation;
        public string Email;
    }

    /// <summary>Supabase Auth: password login, sign-up, token refresh and logout.</summary>
    public static class AuthService
    {
        private static readonly SemaphoreSlim RefreshLock = new SemaphoreSlim(1, 1);

        public static async Task LoginAsync(string email, string password)
        {
            JsonObject body = new JsonObject();
            body["email"] = JsonValue.CreateStringValue(email);
            body["password"] = JsonValue.CreateStringValue(password);
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/auth/v1/token?grant_type=password",
                body.Stringify(), false, canRefresh: false);
            if (!r.Ok) throw new VynkException(ApiErrors.From(r));
            JsonObject json = JsonX.ParseObject(r.Text);
            if (json == null || string.IsNullOrEmpty(JsonX.Str(json, "access_token")))
            {
                throw new VynkException("Could not sign in. Please try again.");
            }
            AppState.SaveAuthJson(json);
        }

        public static async Task<bool> CheckUsernameAsync(string username)
        {
            JsonObject args = new JsonObject();
            args["p_username"] = JsonValue.CreateStringValue(username);
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/rest/v1/rpc/check_username_available",
                args.Stringify(), false, canRefresh: false);
            if (!r.Ok) throw new VynkException(ApiErrors.From(r));
            try
            {
                return JsonValue.Parse(r.Text.Trim()).GetBoolean();
            }
            catch
            {
                return false;
            }
        }

        public static async Task<SignUpResult> SignUpAsync(string email, string username, string displayName, string password)
        {
            JsonObject data = new JsonObject();
            data["username"] = JsonValue.CreateStringValue(username);
            data["display_name"] = JsonValue.CreateStringValue(displayName);
            JsonObject body = new JsonObject();
            body["email"] = JsonValue.CreateStringValue(email);
            body["password"] = JsonValue.CreateStringValue(password);
            body["data"] = data;
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/auth/v1/signup", body.Stringify(), false, canRefresh: false);
            if (!r.Ok) throw new VynkException(ApiErrors.From(r));
            JsonObject json = JsonX.ParseObject(r.Text);
            SignUpResult res = new SignUpResult();
            res.Email = email;
            if (json != null && !string.IsNullOrEmpty(JsonX.Str(json, "access_token")))
            {
                AppState.SaveAuthJson(json);
                res.NeedsEmailConfirmation = false;
            }
            else
            {
                res.NeedsEmailConfirmation = true;
            }
            return res;
        }

        /// <summary>Uses the refresh token to get a new access token. Serialized to avoid refresh-token races.</summary>
        public static async Task<bool> RefreshAsync()
        {
            await RefreshLock.WaitAsync();
            try
            {
                SessionData s = AppState.Session;
                if (s == null || string.IsNullOrEmpty(s.RefreshToken)) return false;
                JsonObject body = new JsonObject();
                body["refresh_token"] = JsonValue.CreateStringValue(s.RefreshToken);
                ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/auth/v1/token?grant_type=refresh_token",
                    body.Stringify(), false, canRefresh: false);
                if (!r.Ok) return false;
                JsonObject json = JsonX.ParseObject(r.Text);
                if (json == null || string.IsNullOrEmpty(JsonX.Str(json, "access_token"))) return false;
                AppState.SaveAuthJson(json);
                return true;
            }
            catch
            {
                return false;
            }
            finally
            {
                RefreshLock.Release();
            }
        }

        /// <summary>Sends the recovery code email ({{ .Token }} in the Reset Password template).</summary>
        public static async Task RecoverAsync(string email)
        {
            JsonObject body = new JsonObject();
            body["email"] = JsonValue.CreateStringValue(email);
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/auth/v1/recover", body.Stringify(), false, canRefresh: false);
            if (!r.Ok) throw new VynkException(ApiErrors.From(r));
        }

        /// <summary>Verifies the email code, signs in, and saves the new password.</summary>
        public static async Task CompleteRecoveryAsync(string email, string code, string newPassword)
        {
            JsonObject body = new JsonObject();
            body["type"] = JsonValue.CreateStringValue("recovery");
            body["email"] = JsonValue.CreateStringValue(email);
            body["token"] = JsonValue.CreateStringValue(code);
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Post, "/auth/v1/verify", body.Stringify(), false, canRefresh: false);
            if (!r.Ok) throw new VynkException(ApiErrors.From(r));
            JsonObject json = JsonX.ParseObject(r.Text);
            if (json == null || string.IsNullOrEmpty(JsonX.Str(json, "access_token")))
            {
                throw new VynkException("The recovery code is not valid. Check the code and try again.");
            }
            AppState.SaveAuthJson(json);
            await ChangePasswordAsync(newPassword);
        }

        /// <summary>Changes the password of the signed-in account.</summary>
        public static async Task ChangePasswordAsync(string newPassword)
        {
            JsonObject body = new JsonObject();
            body["password"] = JsonValue.CreateStringValue(newPassword);
            ApiResponse r = await SupabaseClient.SendAsync(HttpMethod.Put, "/auth/v1/user", body.Stringify(), true);
            if (!r.Ok) throw new VynkException(ApiErrors.From(r));
        }

        public static async Task LogoutAsync()
        {
            SessionData s = AppState.Session;
            if (s != null && !string.IsNullOrEmpty(s.AccessToken))
            {
                try
                {
                    Dictionary<string, string> headers = new Dictionary<string, string>();
                    headers["Authorization"] = "Bearer " + s.AccessToken;
                    await SupabaseClient.SendAsync(HttpMethod.Post, "/auth/v1/logout", "{}", false, headers: headers, canRefresh: false);
                }
                catch
                {
                }
            }
            AppState.ClearSession();
        }
    }
}
