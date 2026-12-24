using System;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;

namespace Vynk.Windows.ViewModels
{
    /// <summary>One row in the chats list, built from a Conversation and the local profile cache.</summary>
    public sealed class ConversationRow
    {
        // Properties, not fields: classic {Binding} in .NET Native only reads public properties.
        public Conversation Conv { get; set; }
        public string Id { get; set; }
        public string Title { get; set; }
        public string Preview { get; set; }
        public string Meta { get; set; }
        public int Unread { get; set; }
        public bool ShowUnread { get; set; }
        public bool ShowPin { get; set; }
        public bool ShowOnline { get; set; }
        public string AvatarPath { get; set; }
        public string PeerId { get; set; }
        public bool IsGroup { get; set; }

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

        public global::Windows.UI.Xaml.Media.ImageSource ImageSource
        {
            get { return _imageSource; }
            set { _imageSource = value; }
        }

        public bool ImageLoading;
        public bool ImageFailed;
        public bool VoicePlaying;
        public long VoicePosMs;
        public long VoiceDurMs;

        private bool _isSelf;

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

        /// <summary>Copies server state onto this bubble; updates in place and raises change notifications.</summary>
        public void ApplyServer(ChatMessage m)
        {
            if (m == null) return;
            bool kindChanged = Kind != m.Kind;
            Id = m.Id;
            Kind = string.IsNullOrEmpty(m.Kind) ? "text" : m.Kind;
            Body = m.Body;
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
        }

        public void MarkPending()
        {
            Status = "pending";
            Notify("ErrorVisibility");
            Notify("ErrorText");
            Notify("MetaText");
            Notify("TickVisibility");
        }

        public void Refresh()
        {
            NotifyAll();
        }

        public void SetImage(object source)
        {
            _imageSource = source as global::Windows.UI.Xaml.Media.ImageSource;
            ImageLoading = false;
            ImageFailed = false;
            Notify("ImageSource");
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
            get { return (!_isSelf && !IsSystem) ? global::Windows.UI.Xaml.Visibility.Visible : global::Windows.UI.Xaml.Visibility.Collapsed; }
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
                return "";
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
            get { return ImageFailed ? "Photo could not load. Tap to retry." : (ImageLoading ? "Loading photo..." : "Tap to load photo"); }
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
                return CreatedAt > DateTimeOffset.MinValue.AddYears(1) ? CreatedAt.ToLocalTime().ToString("HH:mm") : "";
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
