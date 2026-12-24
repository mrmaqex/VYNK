using Windows.UI.Xaml;

namespace Vynk.Windows.ViewModels
{
    /// <summary>One row in the status list: a user and their unexpired updates.</summary>
    public sealed class StatusRow
    {
        public string UserId;
        public string Name;
        public string AvatarPath;
        public string Preview;
        public string TimeText;
        public int Count;
        public int UnseenCount;
        public bool Own;

        public string Title
        {
            get
            {
                if (Own) return "My status";
                return Count > 1 ? Name + "  (" + Count + ")" : Name;
            }
        }

        public Visibility UnseenDotVisibility
        {
            get { return UnseenCount > 0 ? Visibility.Visible : Visibility.Collapsed; }
        }
    }
}
