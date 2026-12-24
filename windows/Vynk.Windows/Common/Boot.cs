using System;
using System.Text;
using System.Threading.Tasks;
using Windows.Storage;
using Windows.UI;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;

namespace Vynk.Windows.Common
{
    /// <summary>
    /// Startup trace and last-chance error screen. Every step goes to LocalState\startup.log and to
    /// ApplicationData.LocalSettings["boot_log"], so a problem before the first screen leaves a trail.
    /// </summary>
    public static class Boot
    {
        private static readonly StringBuilder Log = new StringBuilder();
        private static readonly object Gate = new object();

        public static void Step(string text)
        {
            Append(text);
        }

        public static void Error(string where, Exception ex)
        {
            Append("ERROR at " + where + ": " + Describe(ex));
        }

        public static string Describe(Exception ex)
        {
            if (ex == null) return "(no exception object)";
            StringBuilder sb = new StringBuilder();
            Exception e = ex;
            int depth = 0;
            while (e != null && depth < 4)
            {
                if (depth > 0) sb.Append("\n-- caused by ");
                sb.Append(e.GetType().FullName).Append(": ").Append(e.Message);
                sb.Append(" (0x").Append(e.HResult.ToString("X8")).Append(")");
                if (depth == 0 && !string.IsNullOrEmpty(e.StackTrace)) sb.Append("\n").Append(e.StackTrace);
                e = e.InnerException;
                depth++;
            }
            return sb.ToString();
        }

        private static void Append(string line)
        {
            string text;
            lock (Gate)
            {
                try
                {
                    Log.Append(DateTimeOffset.Now.ToString("HH:mm:ss")).Append(" ").AppendLine(line);
                    text = Log.ToString();
                    if (text.Length > 6000) text = text.Substring(text.Length - 6000);
                }
                catch
                {
                    text = line;
                }
            }
            try
            {
                ApplicationData.Current.LocalSettings.Values["boot_log"] =
                    text.Length > 3000 ? text.Substring(text.Length - 3000) : text;
            }
            catch
            {
            }
            WriteFile("startup.log", text, 600);
        }

        /// <summary>Write a text file in the app's local folder now (short blocking wait so it survives a crash).</summary>
        public static void WriteFile(string name, string text, int waitMs)
        {
            try
            {
                Task<StorageFile> create = ApplicationData.Current.LocalFolder
                    .CreateFileAsync(name, CreationCollisionOption.ReplaceExisting).AsTask();
                if (!create.Wait(waitMs)) return;
                Task write = FileIO.WriteTextAsync(create.Result, text).AsTask();
                write.Wait(waitMs);
            }
            catch
            {
            }
        }

        /// <summary>Replace the window content with a plain code-built error screen (no XAML, no styles).</summary>
        public static void ShowError(string title, string text)
        {
            try
            {
                if (Window.Current == null) return;
                TextBlock tb = new TextBlock();
                tb.Text = title + "\n\n" + text;
                tb.FontSize = 14;
                tb.TextWrapping = TextWrapping.Wrap;
                tb.Foreground = new SolidColorBrush(Colors.White);
                tb.Margin = new Thickness(18);
                ScrollViewer sv = new ScrollViewer();
                sv.Content = tb;
                sv.VerticalScrollBarVisibility = ScrollBarVisibility.Auto;
                sv.Background = new SolidColorBrush(Colors.Black);
                Window.Current.Content = sv;
            }
            catch
            {
            }
        }
    }
}
