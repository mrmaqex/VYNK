using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Vynk.Windows.ViewModels;
using Windows.Data.Json;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>Pick a chat and send a copy of a text, photo or voice message there.</summary>
    public sealed partial class ForwardPage : Page
    {
        private string _messageId;
        private bool _busy;

        public ForwardPage()
        {
            InitializeComponent();
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            _messageId = e.Parameter as string;
            Load();
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        private void Load()
        {
            ChatMessage source = SyncService.GetMessageById(_messageId);
            if (source == null)
            {
                ShowStatus("This message is no longer available to forward.", true);
                return;
            }
            Profile own = SyncService.OwnProfile;
            List<ConversationRow> rows = new List<ConversationRow>();
            foreach (Conversation c in SyncService.GetConversations())
            {
                if (c.Id == source.ConversationId) continue;
                rows.Add(ConversationRow.From(c, own, SyncService.GetProfile));
            }
            List.ItemsSource = rows;
            EmptyText.Visibility = rows.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
            if (rows.Count == 0) ShowStatus("No other chats yet.", false);
        }

        private async void List_ItemClick(object sender, ItemClickEventArgs e)
        {
            ConversationRow row = e.ClickedItem as ConversationRow;
            if (row == null || _busy) return;
            ChatMessage source = SyncService.GetMessageById(_messageId);
            if (source == null)
            {
                ShowStatus("This message is no longer available to forward.", true);
                return;
            }
            _busy = true;
            Busy.Visibility = Visibility.Visible;
            ShowStatus("Forwarding...", false);
            try
            {
                await ForwardAsync(source, row.Id);
                SyncService.RequestSync();
                ShowStatus("Forwarded to " + row.Title + ".", false);
            }
            catch (VynkException ex)
            {
                ShowStatus(ex.Message, true);
            }
            catch
            {
                ShowStatus("Network error. Check your connection and try again.", true);
            }
            finally
            {
                _busy = false;
                Busy.Visibility = Visibility.Collapsed;
            }
        }

        private static async Task ForwardAsync(ChatMessage source, string targetConvId)
        {
            Profile own = SyncService.OwnProfile;
            string myId = own != null ? own.Id : (AppState.Session != null ? AppState.Session.UserId : null);
            if (string.IsNullOrEmpty(myId)) throw new VynkException("Sign in again to forward messages.");
            string clientUuid = Guid.NewGuid().ToString();
            JsonObject row = new JsonObject();
            row["conversation_id"] = JsonValue.CreateStringValue(targetConvId);
            row["sender_id"] = JsonValue.CreateStringValue(myId);
            row["client_uuid"] = JsonValue.CreateStringValue(clientUuid);
            row["kind"] = JsonValue.CreateStringValue(source.Kind);
            if (source.Kind == "text")
            {
                if (string.IsNullOrEmpty(source.Body)) throw new VynkException("This message has no text to forward.");
                row["body"] = JsonValue.CreateStringValue(source.Body);
            }
            else if (source.Kind == "image" || source.Kind == "voice" || source.Kind == "audio" || source.Kind == "video" || source.Kind == "file")
            {
                if (string.IsNullOrEmpty(source.MediaPath)) throw new VynkException("This attachment is not available.");
                byte[] bytes = await VynkService.DownloadMediaAsync("media", source.MediaPath);
                if (bytes == null || bytes.Length == 0) throw new VynkException("This attachment is not available.");
                string name = string.IsNullOrEmpty(source.MediaName) ? "" : Format.SanitizeFileName(source.MediaName);
                if (name.Length == 0)
                {
                    if (source.Kind == "image") name = "photo.jpg";
                    else if (source.Kind == "video") name = "video.mp4";
                    else if (source.Kind == "file") name = "document.bin";
                    else name = "voice.m4a";
                }
                string mime = string.IsNullOrEmpty(source.MediaMime) ? "application/octet-stream" : source.MediaMime;
                string mediaPath = targetConvId + "/" + clientUuid + "/" + name;
                // Media can only be read from the folder of a chat the user belongs to, so the
                // forwarded copy goes into the target chat's folder.
                await VynkService.UploadMediaAsync("media", mediaPath, bytes, mime);
                row["media_path"] = JsonValue.CreateStringValue(mediaPath);
                row["media_mime"] = JsonValue.CreateStringValue(mime);
                row["media_name"] = JsonValue.CreateStringValue(name);
                row["media_size"] = JsonValue.CreateNumberValue(bytes.Length);
                if (!string.IsNullOrEmpty(source.Body)) row["body"] = JsonValue.CreateStringValue(source.Body);
                if (source.MediaDurationMs > 0) row["media_duration_ms"] = JsonValue.CreateNumberValue(source.MediaDurationMs);
            }
            else
            {
                throw new VynkException("Only text, photos and voice messages can be forwarded.");
            }
            JsonObject saved = await VynkService.InsertMessageAsync(row);
            ChatMessage m = ChatMessage.FromJson(saved);
            if (m != null) SyncService.UpsertMessage(m);
        }

        private void ShowStatus(string text, bool error)
        {
            StatusText.Text = text ?? "";
            StatusText.Visibility = string.IsNullOrEmpty(text) ? Visibility.Collapsed : Visibility.Visible;
            StatusText.Foreground = Theme.Brush(error ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }
    }
}
