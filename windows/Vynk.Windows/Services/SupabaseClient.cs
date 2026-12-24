using System;
using System.Collections.Generic;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Text;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Windows.Storage.Streams;
using Windows.Web.Http;
using Windows.Web.Http.Headers;

namespace Vynk.Windows.Services
{
    public sealed class ApiResponse
    {
        public int Code;
        public string Text = "";
        public byte[] Bytes;
        public bool NetworkError;
        public string Error;

        public bool Ok
        {
            get { return Code >= 200 && Code < 300; }
        }
    }

    /// <summary>
    /// Small HTTPS client for Supabase Auth, PostgREST and Storage.
    /// Uses Windows.Web.Http (system TLS stack) and the public anon key.
    /// </summary>
    public static class SupabaseClient
    {
        public const string BaseUrl = "https://byfeumokioaxkithjkao.supabase.co";
        public const string AnonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImJ5ZmV1bW9raW9heGtpdGhqa2FvIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTgwMzk1MDgsImV4cCI6MjExMzYxNTUwOH0.MEPHl6iqISpUcMN5LMtC1nEJcr0T8wlX8RnGQcbi_b8";

        private static readonly HttpClient Http = new HttpClient();

        public static async Task<ApiResponse> SendAsync(HttpMethod method, string path, string json = null, bool auth = true,
            byte[] raw = null, string contentType = null, Dictionary<string, string> headers = null, bool canRefresh = true)
        {
            ApiResponse resp = await SendOnceAsync(method, path, json, auth, raw, contentType, headers);
            if (resp.Code == 401 && auth && canRefresh)
            {
                bool refreshed = await AuthService.RefreshAsync();
                if (refreshed)
                {
                    resp = await SendOnceAsync(method, path, json, auth, raw, contentType, headers);
                }
                else
                {
                    AppState.RaiseSessionExpired();
                }
            }
            return resp;
        }

        private static async Task<ApiResponse> SendOnceAsync(HttpMethod method, string path, string json, bool auth,
            byte[] raw, string contentType, Dictionary<string, string> headers)
        {
            ApiResponse result = new ApiResponse();
            try
            {
                HttpRequestMessage request = new HttpRequestMessage(method, new Uri(BaseUrl + path));
                request.Headers.TryAppendWithoutValidation("apikey", AnonKey);
                request.Headers.TryAppendWithoutValidation("Accept", "application/json");
                request.Headers.TryAppendWithoutValidation("X-Client-Info", "vynk-windows/0.1.0");
                if (auth)
                {
                    SessionData s = AppState.Session;
                    if (s != null && !string.IsNullOrEmpty(s.AccessToken))
                    {
                        request.Headers.TryAppendWithoutValidation("Authorization", "Bearer " + s.AccessToken);
                    }
                }
                if (headers != null)
                {
                    foreach (KeyValuePair<string, string> kv in headers)
                    {
                        request.Headers.TryAppendWithoutValidation(kv.Key, kv.Value);
                    }
                }
                if (json != null)
                {
                    request.Content = new HttpStringContent(json, global::Windows.Storage.Streams.UnicodeEncoding.Utf8, "application/json");
                }
                else if (raw != null)
                {
                    HttpBufferContent content = new HttpBufferContent(raw.AsBuffer());
                    content.Headers.ContentType = new HttpMediaTypeHeaderValue(string.IsNullOrEmpty(contentType) ? "application/octet-stream" : contentType);
                    request.Content = content;
                }
                using (HttpResponseMessage response = await Http.SendRequestAsync(request))
                {
                    result.Code = (int)response.StatusCode;
                    IBuffer buffer = await response.Content.ReadAsBufferAsync();
                    byte[] bytes = new byte[(int)buffer.Length];
                    if (bytes.Length > 0)
                    {
                        using (DataReader reader = DataReader.FromBuffer(buffer))
                        {
                            reader.ReadBytes(bytes);
                        }
                    }
                    result.Bytes = bytes;
                    result.Text = bytes.Length == 0 ? "" : Encoding.UTF8.GetString(bytes, 0, bytes.Length);
                    if (result.Code >= 400) result.Error = result.Text;
                }
            }
            catch (Exception ex)
            {
                result.Code = 0;
                result.NetworkError = true;
                result.Bytes = new byte[0];
                string msg = ex.Message ?? "";
                if (msg.IndexOf("certificate", StringComparison.OrdinalIgnoreCase) >= 0 ||
                    msg.IndexOf("SSL", StringComparison.OrdinalIgnoreCase) >= 0 ||
                    msg.IndexOf("TLS", StringComparison.OrdinalIgnoreCase) >= 0)
                {
                    result.Error = "Secure connection failed. Check the phone date and time, then try again.";
                }
                else
                {
                    result.Error = "Network error. Check your connection and try again.";
                }
            }
            return result;
        }
    }
}
