using Windows.UI.Xaml;

namespace Vynk.Windows.ViewModels
{
    /// <summary>One row in the status list: a user and their unexpired updates.</summary>
    public sealed class StatusRow
    {
        // Properties, not fields: classic {Binding} in .NET Native only reads public properties.
        public string UserId { get; set; }
        public string Name { get; set; }
        public string AvatarPath { get; set; }
        public string Preview { get; set; }
        public string TimeText { get; set; }
        public int Count { get; set; }
        public int UnseenCount { get; set; }
        public bool Own { get; set; }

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
