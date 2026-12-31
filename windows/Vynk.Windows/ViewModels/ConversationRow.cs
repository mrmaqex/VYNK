using System;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.UI.Xaml.Media.Imaging;

namespace Vynk.Windows.ViewModels
{
    /// <summary>One result in the in-chat message search list.</summary>
    public sealed class SearchResultVM
    {
        public string Title { get; set; }
        public string Snippet { get; set; }
        public string MessageId { get; set; }
        public DateTimeOffset CreatedAt { get; set; }
    }

    /// <summary>One row in the chats list, built from a Conversation and the local profile cache.</summary>
    public sealed class ConversationRow : System.ComponentModel.INotifyPropertyChanged
    {
        public event System.ComponentModel.PropertyChangedEventHandler PropertyChanged;

        private Conversation _conv;
        private string _id;
        private string _title;
        private string _preview;
        private string _meta;
        private int _unread;
        private bool _showUnread;
        private bool _showPin;
        private bool _showOnline;
        private string _avatarPath;
        private string _peerId;
        private bool _isGroup;

        private void Notify(string name)
        {
            System.ComponentModel.PropertyChangedEventHandler h = PropertyChanged;
            if (h != null) h(this, new System.ComponentModel.PropertyChangedEventArgs(name));
        }

        private static bool Same(string a, string b)
        {
            return string.Equals(a, b, StringComparison.Ordinal);
        }

        // Properties, not fields: classic {Binding} in .NET Native only reads public properties.
        // The setters raise changes so a row can update in place without rebuilding the list.
        public Conversation Conv
        {
            get { return _conv; }
            set { if (!ReferenceEquals(_conv, value)) { _conv = value; Notify("Conv"); } }
        }

        public string Id
        {
            get { return _id; }
            set { if (!Same(_id, value)) { _id = value; Notify("Id"); } }
        }

        public string Title
        {
            get { return _title; }
            set { if (!Same(_title, value)) { _title = value; Notify("Title"); } }
        }

        public string Preview
        {
            get { return _preview; }
            set { if (!Same(_preview, value)) { _preview = value; Notify("Preview"); } }
        }

        public string Meta
        {
            get { return _meta; }
            set { if (!Same(_meta, value)) { _meta = value; Notify("Meta"); } }
        }

        public int Unread
        {
            get { return _unread; }
            set { if (_unread != value) { _unread = value; Notify("Unread"); } }
        }

        public bool ShowUnread
        {
            get { return _showUnread; }
            set { if (_showUnread != value) { _showUnread = value; Notify("ShowUnread"); } }
        }

        public bool ShowPin
        {
            get { return _showPin; }
            set { if (_showPin != value) { _showPin = value; Notify("ShowPin"); } }
        }

        public bool ShowOnline
        {
            get { return _showOnline; }
            set { if (_showOnline != value) { _showOnline = value; Notify("ShowOnline"); } }
        }

        public string AvatarPath
        {
            get { return _avatarPath; }
            set { if (!Same(_avatarPath, value)) { _avatarPath = value; Notify("AvatarPath"); } }
        }

        public string PeerId
        {
            get { return _peerId; }
            set { if (!Same(_peerId, value)) { _peerId = value; Notify("PeerId"); } }
        }

        public bool IsGroup
        {
            get { return _isGroup; }
            set { if (_isGroup != value) { _isGroup = value; Notify("IsGroup"); } }
        }

        /// <summary>Copies fresh data into this row. Only changed fields raise a change event.</summary>
        public void UpdateFrom(ConversationRow other)
        {
            if (other == null) return;
            Conv = other.Conv;
            Id = other.Id;
            Title = other.Title;
            Preview = other.Preview;
            Meta = other.Meta;
            Unread = other.Unread;
            ShowUnread = other.ShowUnread;
            ShowPin = other.ShowPin;
            ShowOnline = other.ShowOnline;
            AvatarPath = other.AvatarPath;
            PeerId = other.PeerId;
            IsGroup = other.IsGroup;
        }

        public static ConversationRow From(Conversation c, Profile own, Func<string, Profile> getProfile)
        {
            ConversationRow row = new ConversationRow();
            row.Conv = c;
            row.Id = c.Id;
            row.IsGroup = c.IsGroup;
            Profile peer = null;
            if (!c.IsGroup && !string.IsNullOrEmpty(c.PeerId)) peer = getProfile(c.PeerId);
            row.AvatarPath = c.AvatarUrl;
            if (!c.IsGroup && peer != null)
            {
                row.Title = peer.Name;
                row.AvatarPath = peer.AvatarUrl;
                row.PeerId = peer.Id;
                row.ShowOnline = peer.IsOnline == true;
                row.Meta = peer.IsOnline == true ? "online" : Format.LastSeen(peer);
            }
            else
            {
                row.Title = string.IsNullOrEmpty(c.Name) ? "Group" : c.Name;
                if (!string.IsNullOrEmpty(c.PeerId)) row.PeerId = c.PeerId;
                row.Meta = c.MembersCount > 0 ? c.MembersCount + " members" : "";
            }

            string myId = own != null ? own.Id : null;
            if (!string.IsNullOrEmpty(c.LastMessageId))
            {
                string senderName = null;
                if (c.IsGroup && !string.IsNullOrEmpty(c.LastMessageSenderId))
                {
                    if (c.LastMessageSenderId == myId) senderName = "You";
                    else
                    {
                        Profile sp = getProfile(c.LastMessageSenderId);
                        senderName = sp != null ? sp.Name : "Someone";
                    }
                }
                ChatMessage lm = new ChatMessage();
                lm.Kind = c.LastMessageKind;
                lm.Body = c.LastMessageBody;
                lm.MediaName = c.LastMessageMediaName;
                lm.MediaDurationMs = c.LastMessageDuration;
                lm.SenderId = c.LastMessageSenderId;
                row.Preview = Format.Preview(lm, myId, c.IsGroup, senderName);
            }
            else
            {
                row.Preview = c.IsGroup ? "No messages yet" : "Say hello";
            }
            DateTimeOffset t = c.LastMessageAt > DateTimeOffset.MinValue ? c.LastMessageAt : c.UpdatedAt;
            row.Meta = Format.ListTime(t);
            row.Unread = c.UnreadCount;
            row.ShowUnread = c.UnreadCount > 0 && !c.Muted;
            row.ShowPin = c.Pinned;
            return row;
        }
    }

    /// <summary>One message bubble. Pending and failed messages are local; server messages come from ChatMessage.</summary>
    public sealed class MessageVM : System.ComponentModel.INotifyPropertyChanged
    {
        public event System.ComponentModel.PropertyChangedEventHandler PropertyChanged;

        // Identity
        public string Id;
        public string ClientUuid;
        public string ConversationId;
        public string SenderId;
        public string Kind = "text";
        public string Body;
        public string ReplyToId;
        public DateTimeOffset EditedAt = DateTimeOffset.MinValue;
        public string MediaPath;
        public string MediaMime;
        public string MediaName;
        public long MediaSize;
        public int MediaDurationMs;
        public int MediaWidth;
        public int MediaHeight;
        public DateTimeOffset CreatedAt = DateTimeOffset.MinValue;
        public bool IsDeleted;
        public bool IsSystem;
        public bool ReceiptDelivered;
        public bool ReceiptRead;

        // "sent", "pending" or "failed"
        public string Status = "sent";

        // Local pending data (not yet uploaded)
        public string PendingFileName;
        public string PendingMime;
        public byte[] PendingBytes;
        public int PendingDurationMs;

        // View state. ImageSource is a property so {Binding} can read it.
        private global::Windows.UI.Xaml.Media.ImageSource _imageSource;
        private double _imageWidth = 220;
        private double _imageHeight = 180;
        private const double ImageMaxWidth = 230;
        private const double ImageMaxHeight = 300;

        public global::Windows.UI.Xaml.Media.ImageSource ImageSource
        {
            get { return _imageSource; }
            set { _imageSource = value; }
        }

        // Photo box size, kept in the photo's own shape so photos are not cropped.
        public double ImageWidth
        {
            get { return _imageWidth; }
        }

        public double ImageHeight
        {
            get { return _imageHeight; }
        }

        public bool ImageLoading;
        public bool ImageFailed;
        public bool VoicePlaying;
        public long VoicePosMs;
        public long VoiceDurMs;

        private bool _isSelf;
        private string _replyPreview = "";

        /// <summary>Sets the quoted line shown above a reply ('Alice: hello').</summary>
        public void SetReply(string author, string snippet)
        {
            string text;
            if (string.IsNullOrEmpty(author) && string.IsNullOrEmpty(snippet)) text = "";
            else if (string.IsNullOrEmpty(snippet)) text = author;
            else if (string.IsNullOrEmpty(author)) text = snippet;
            else text = author + ": " + snippet;
            text = (text ?? "").Replace("\r", " ").Replace("\n", " ").Trim();
            if (text.Length > 140) text = text.Substring(0, 139) + "\u2026";
            if (text == _replyPreview) return;
            _replyPreview = text;
            Notify("ReplyPreview");
            Notify("ReplyVisibility");
        }

        public string ReplyPreview
        {
            get { return _replyPreview; }
        }

        public global::Windows.UI.Xaml.Visibility ReplyVisibility
        {
            get
            {
                return (!IsDeleted && !IsSystem && !string.IsNullOrEmpty(ReplyToId) && _replyPreview.Length > 0)
                    ? global::Windows.UI.Xaml.Visibility.Visible
                    : global::Windows.UI.Xaml.Visibility.Collapsed;
            }
        }

        private void Notify(string name)
        {
            System.ComponentModel.PropertyChangedEventHandler h = PropertyChanged;
            if (h != null) h(this, new System.ComponentModel.PropertyChangedEventArgs(name));
        }

        private void NotifyAll()
        {
            Notify("Text");
            Notify("TextVisibility");
            Notify("ImageSource");
            Notify("ImageWidth");
            Notify("ImageHeight");
            Notify("ImageVisibility");
            Notify("ImagePlaceholderText");
            Notify("ImagePlaceholderVisibility");
            Notify("VoiceVisibility");
            Notify("VoiceGlyph");
            Notify("VoiceText");
            Notify("BubbleAlign");
            Notify("BubbleBrush");
            Notify("BubbleTextBrush");
            Notify("BubbleCorner");
            Notify("MetaText");
            Notify("MetaBrush");
            Notify("TickVisibility");
            Notify("TickText");
            Notify("SenderVisibility");
            Notify("SenderName");
            Notify("ReplyPreview");
            Notify("ReplyVisibility");
            Notify("ErrorVisibility");
            Notify("ErrorText");
            Notify("SystemVisibility");
            Notify("BubbleVisibility");
            Notify("CaptionVisibility");
            Notify("Caption");
            Notify("CaptionBrush");
            Notify("VoiceForeground");
            Notify("IsImage");
            Notify("IsVoice");
            Notify("IsText");
        }

        public static MessageVM FromServer(ChatMessage m, bool isSelf)
        {
            MessageVM v = new MessageVM();
            v.Id = m.Id;
            v.ClientUuid = m.ClientUuid;
            v.ConversationId = m.ConversationId;
            v.SenderId = m.SenderId;
            v.Kind = string.IsNullOrEmpty(m.Kind) ? "text" : m.Kind;
            v.Body = m.Body;
            v.ReplyToId = m.ReplyToId;
            v.EditedAt = m.EditedAt;
            v.MediaPath = m.MediaPath;
            v.MediaMime = m.MediaMime;
            v.MediaName = m.MediaName;
            v.MediaSize = m.MediaSize;
            v.MediaDurationMs = m.MediaDurationMs;
            v.MediaWidth = m.MediaWidth;
            v.MediaHeight = m.MediaHeight;
            v.CreatedAt = m.CreatedAt;
            v.IsDeleted = m.IsDeleted;
            v.IsSystem = m.IsSystem;
            v.ReceiptDelivered = m.ReceiptDelivered;
            v.ReceiptRead = m.ReceiptRead;
            v.Status = "sent";
            v._isSelf = isSelf;
            if (v.Kind == "voice" || v.Kind == "audio") v.VoiceDurMs = v.MediaDurationMs;
            return v;
        }

        /// <summary>Sets whether this message belongs to the signed-in user and refreshes all bubble bindings.</summary>
        public void SetSelf(bool self)
        {
            if (_isSelf == self) return;
            _isSelf = self;
            NotifyAll();
        }

        /// <summary>
        /// Copies server state onto this bubble; updates in place and raises change notifications.
        /// myId decides which side the bubble sits on, so a just-sent message stays on the right.
        /// </summary>
        public void ApplyServer(ChatMessage m, string myId)
        {
            if (m == null) return;
            bool kindChanged = Kind != m.Kind;
            Id = m.Id;
            SenderId = m.SenderId;
            if (!string.IsNullOrEmpty(myId)) _isSelf = m.SenderId == myId;
            Kind = string.IsNullOrEmpty(m.Kind) ? "text" : m.Kind;
            Body = m.Body;
            ReplyToId = m.ReplyToId;
            EditedAt = m.EditedAt;
            MediaPath = m.MediaPath;
            MediaMime = m.MediaMime;
            MediaName = m.MediaName;
            MediaSize = m.MediaSize;
            MediaDurationMs = m.MediaDurationMs;
            MediaWidth = m.MediaWidth;
            MediaHeight = m.MediaHeight;
            CreatedAt = m.CreatedAt;
            IsDeleted = m.IsDeleted;
            IsSystem = m.IsSystem;
            ReceiptDelivered = m.ReceiptDelivered;
            ReceiptRead = m.ReceiptRead;
            Status = "sent";
            PendingBytes = null;
            if (kindChanged)
            {
                ImageSource = null;
                ImageFailed = false;
            }
            if (Kind == "voice" || Kind == "audio") VoiceDurMs = MediaDurationMs;
            NotifyAll();
        }

        public void MarkFailed()
        {
            Status = "failed";
            Notify("ErrorVisibility");
            Notify("ErrorText");
            Notify("MetaText");
            Notify("TickVisibility");
            Notify("ImagePlaceholderVisibility");
            Notify("ImagePlaceholderText");
        }

        public void MarkPending()
        {
            Status = "pending";
            Notify("ErrorVisibility");
            Notify("ErrorText");
            Notify("MetaText");
            Notify("TickVisibility");
            Notify("ImagePlaceholderVisibility");
            Notify("ImagePlaceholderText");
        }

        public void Refresh()
        {
            NotifyAll();
        }

        public void SetImage(BitmapImage bmp)
        {
            _imageSource = bmp;
            ImageLoading = false;
            ImageFailed = false;
            if (bmp != null && bmp.PixelWidth > 0 && bmp.PixelHeight > 0)
            {
                double pw = bmp.PixelWidth;
                double ph = bmp.PixelHeight;
                double scale = Math.Min(ImageMaxWidth / pw, ImageMaxHeight / ph);
                double w = Math.Max(1, Math.Round(pw * scale));
                double h = Math.Max(1, Math.Round(ph * scale));
                if (h < 90) h = 90;
                if (w < 120) w = 120;
                _imageWidth = w;
                _imageHeight = h;
            }
            Notify("ImageSource");
            Notify("ImageWidth");
            Notify("ImageHeight");
            Notify("ImageVisibility");
            Notify("ImagePlaceholderVisibility");
            Notify("ImagePlaceholderText");
        }

        public void SetImageFailed()
        {
            ImageLoading = false;
            ImageFailed = true;
            Notify("ImagePlaceholderVisibility");
            Notify("ImagePlaceholderText");
        }

        public void NotifyVoice()
        {
            Notify("VoiceGlyph");
            Notify("VoiceText");
            Notify("VoicePlaying");
        }

        public bool IsImage
        {
            get { return Kind == "image" && !IsDeleted; }
        }

        public bool IsVoice
        {
            get { return (Kind == "voice" || Kind == "audio") && !IsDeleted; }
        }

        public bool IsText
        {
            get { return !IsImage && !IsVoice; }
        }

        public bool IsSelf
        {
            get { return _isSelf; }
        }

        public string SenderName
        {
            get { return _senderName; }
            set
            {
                _senderName = value ?? "";
                Notify("SenderName");
                Notify("SenderVisibility");
            }
        }
        private string _senderName = "";

        public global::Windows.UI.Xaml.Visibility SenderVisibility
        {
            get { return (!_isSelf && !IsSystem && !string.IsNullOrEmpty(_senderName)) ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        public global::Windows.UI.Xaml.Visibility BubbleVisibility
        {
            get { return IsSystem ? global::Windows.UI.Xaml.Visibility.Collapsed : global::Windows.UI.Xaml.Visibility.Visible; }
        }

        public global::Windows.UI.Xaml.Visibility SystemVisibility
        {
            get { return IsSystem ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        public string Text
        {
            get
            {
                if (IsDeleted) return "This message was deleted";
                if (Kind == "text" || Kind == "system") return Body ?? "";
                if (Kind == "video") return string.IsNullOrEmpty(Body) ? "Video" : "Video · " + Body;
                if (Kind == "file") return "Document: " + (string.IsNullOrEmpty(MediaName) ? "file" : MediaName);
                if (Kind == "image" || Kind == "voice" || Kind == "audio") return "";
                return "Unsupported message";
            }
        }

        public global::Windows.UI.Xaml.Visibility TextVisibility
        {
            get { return (IsText && !IsImage && !IsVoice) ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        public global::Windows.UI.Xaml.Visibility ImageVisibility
        {
            get { return IsImage ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        public global::Windows.UI.Xaml.Visibility ImagePlaceholderVisibility
        {
            get { return (IsImage && ImageSource == null) ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        public string ImagePlaceholderText
        {
            get
            {
                if (Status == "pending") return "Sending photo...";
                if (Status == "failed") return "Photo not sent";
                if (ImageFailed) return "Photo could not load. Tap to retry.";
                if (ImageLoading) return "Loading photo...";
                return "Tap to load photo";
            }
        }

        public global::Windows.UI.Xaml.Visibility VoiceVisibility
        {
            get { return IsVoice ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        public string VoiceGlyph
        {
            get { return VoicePlaying ? "\uE769" : "\uE768"; }
        }

        public string VoiceText
        {
            get
            {
                long dur = VoiceDurMs > 0 ? VoiceDurMs : MediaDurationMs;
                if (VoicePlaying) return Common.Format.Clock(VoicePosMs) + " / " + Common.Format.Clock(dur);
                return "Voice message " + Common.Format.Duration((int)dur);
            }
        }

        public string Caption
        {
            get { return IsImage && !string.IsNullOrEmpty(Body) ? Body : (IsVoice && !string.IsNullOrEmpty(Body) ? Body : ""); }
        }

        public global::Windows.UI.Xaml.Visibility CaptionVisibility
        {
            get { return ((IsImage || IsVoice) && !string.IsNullOrEmpty(Body)) ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        private static global::Windows.UI.Xaml.Media.Brush B(string key)
        {
            return Theme.Brush(key);
        }

        public global::Windows.UI.Xaml.Media.Brush CaptionBrush
        {
            get { return B(IsSelf ? "AccentContrastBrush" : "VynkForegroundBrush"); }
        }

        public global::Windows.UI.Xaml.Media.Brush VoiceForeground
        {
            get { return B(IsSelf ? "AccentContrastBrush" : "AccentBrush"); }
        }

        public global::Windows.UI.Xaml.HorizontalAlignment BubbleAlign
        {
            get { return _isSelf ? global::Windows.UI.Xaml.HorizontalAlignment.Right : global::Windows.UI.Xaml.HorizontalAlignment.Left; }
        }

        public global::Windows.UI.Xaml.Media.Brush BubbleBrush
        {
            get { return B(_isSelf ? "AccentBrush" : "VynkOtherBubbleBrush"); }
        }

        public global::Windows.UI.Xaml.Media.Brush BubbleTextBrush
        {
            get
            {
                if (IsDeleted) return B("VynkSecondaryBrush");
                if (IsImage || IsVoice) return B(IsSelf ? "AccentContrastBrush" : "VynkForegroundBrush");
                return B(_isSelf ? "AccentContrastBrush" : "VynkOtherBubbleTextBrush");
            }
        }

        public global::Windows.UI.Xaml.CornerRadius BubbleCorner
        {
            get { return new global::Windows.UI.Xaml.CornerRadius(14, 14, _isSelf ? 4 : 14, _isSelf ? 14 : 4); }
        }

        public string MetaText
        {
            get
            {
                if (Status == "pending") return "Sending...";
                string t = CreatedAt > DateTimeOffset.MinValue.AddYears(1) ? CreatedAt.ToLocalTime().ToString("HH:mm") : "";
                if (EditedAt > DateTimeOffset.MinValue.AddYears(1) && t.Length > 0) t += " \u00b7 edited";
                return t;
            }
        }

        public global::Windows.UI.Xaml.Media.Brush MetaBrush
        {
            get { return B(IsSelf ? "AccentContrastBrush" : "VynkSecondaryBrush"); }
        }

        public global::Windows.UI.Xaml.Visibility TickVisibility
        {
            get { return (_isSelf && Status == "sent" && !IsSystem) ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        public string TickText
        {
            get
            {
                if (ReceiptRead) return "\u2713\u2713";
                if (ReceiptDelivered) return "\u2713\u2713";
                return "\u2713";
            }
        }

        public global::Windows.UI.Xaml.Visibility ErrorVisibility
        {
            get { return Status == "failed" ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
        }

        public string ErrorText
        {
            get
            {
                if (Status != "failed") return "";
                return "Not sent. Tap to retry.";
            }
        }
    }
}
