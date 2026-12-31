using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;

namespace Vynk.Windows.Common
{
    /// <summary>Simple ContentDialog helpers. Must be called on the UI thread.</summary>
    public static class Dialogs
    {
        public static async Task AlertAsync(string title, string message, string closeText = "ok")
        {
            try
            {
                ContentDialog d = new ContentDialog();
                d.Title = title;
                d.Content = message;
                d.PrimaryButtonText = closeText;
                await d.ShowAsync();
            }
            catch
            {
            }
        }

        /// <summary>Asks for one line of text. Returns null when cancelled or empty.</summary>
        public static async Task<string> PromptAsync(string title, string placeholder, string initialText = "", string okText = "ok")
        {
            try
            {
                TextBox box = new TextBox();
                box.PlaceholderText = placeholder ?? "";
                box.Text = initialText ?? "";
                box.AcceptsReturn = false;
                ContentDialog d = new ContentDialog();
                d.Title = title;
                d.Content = box;
                d.PrimaryButtonText = okText;
                d.SecondaryButtonText = "cancel";
                ContentDialogResult r = await d.ShowAsync();
                if (r != ContentDialogResult.Primary) return null;
                string text = (box.Text ?? "").Trim();
                return text.Length == 0 ? null : text;
            }
            catch
            {
                return null;
            }
        }

        /// <summary>Shows a scrollable list of lines in a dialog (viewers, blocked users, etc.).</summary>
        public static async Task ShowListAsync(string title, IList<string> lines, string closeText = "close")
        {
            try
            {
                StackPanel panel = new StackPanel();
                if (lines == null || lines.Count == 0)
                {
                    TextBlock empty = new TextBlock();
                    empty.Text = "Nothing here yet.";
                    empty.TextWrapping = TextWrapping.Wrap;
                    panel.Children.Add(empty);
                }
                else
                {
                    foreach (string line in lines)
                    {
                        TextBlock tb = new TextBlock();
                        tb.Text = line ?? "";
                        tb.TextWrapping = TextWrapping.Wrap;
                        tb.Margin = new Thickness(0, 4, 0, 4);
                        panel.Children.Add(tb);
                    }
                }
                ScrollViewer scroll = new ScrollViewer();
                scroll.Content = panel;
                scroll.VerticalScrollBarVisibility = ScrollBarVisibility.Auto;
                scroll.MaxHeight = 360;
                ContentDialog d = new ContentDialog();
                d.Title = title;
                d.Content = scroll;
                d.PrimaryButtonText = closeText;
                await d.ShowAsync();
            }
            catch
            {
            }
        }

        /// <summary>Lets the user pick one of a few short choices. Returns -1 when cancelled.</summary>
        public static async Task<int> ChooseAsync(string title, IList<string> options)
        {
            if (options == null || options.Count == 0) return -1;
            try
            {
                StackPanel panel = new StackPanel();
                int picked = -1;
                ContentDialog d = new ContentDialog();
                foreach (string option in options)
                {
                    string text = option;
                    Button b = new Button();
                    b.Content = text;
                    b.HorizontalAlignment = HorizontalAlignment.Stretch;
                    b.HorizontalContentAlignment = HorizontalAlignment.Left;
                    b.Margin = new Thickness(0, 4, 0, 4);
                    b.Click += async (s, e) =>
                    {
                        int index = options.IndexOf(text);
                        if (index >= 0) picked = index;
                        try { d.Hide(); } catch { }
                        await Task.CompletedTask;
                    };
                    panel.Children.Add(b);
                }
                d.Title = title;
                d.Content = new ScrollViewer { Content = panel, MaxHeight = 360, VerticalScrollBarVisibility = ScrollBarVisibility.Auto };
                d.SecondaryButtonText = "cancel";
                await d.ShowAsync();
                return picked;
            }
            catch
            {
                return -1;
            }
        }

        public static async Task<bool> ConfirmAsync(string title, string message, string okText = "ok", string cancelText = "cancel")
        {
            try
            {
                ContentDialog d = new ContentDialog();
                d.Title = title;
                d.Content = message;
                d.PrimaryButtonText = okText;
                d.SecondaryButtonText = cancelText;
                ContentDialogResult r = await d.ShowAsync();
                return r == ContentDialogResult.Primary;
            }
            catch
            {
                return false;
            }
        }
    }
}
