using System;
using Windows.UI;
using Windows.UI.ViewManagement;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Media;

namespace Vynk.Windows.Common
{
    /// <summary>
    /// Applies the phone theme (dark or light) and the phone accent colour to the app resources.
    /// This is what gives VYNK the Windows Phone 8.1 look: black/white surfaces and the user's accent.
    /// </summary>
    public static class Theme
    {
        public static bool IsDark = true;
        public static Color Accent = Color.FromArgb(255, 23, 107, 255);
        public static Color AccentContrast = Color.FromArgb(255, 255, 255, 255);

        public static void Apply(ResourceDictionary res)
        {
            bool dark = true;
            Color accent = Color.FromArgb(255, 23, 107, 255);
            try
            {
                UISettings ui = new UISettings();
                Color bg = ui.GetColorValue(UIColorType.Background);
                int brightness = (int)bg.R + (int)bg.G + (int)bg.B;
                dark = brightness < 384;
                accent = ui.GetColorValue(UIColorType.Accent);
            }
            catch
            {
            }
            IsDark = dark;
            Accent = accent;
            int lum = (int)(0.299 * accent.R + 0.587 * accent.G + 0.114 * accent.B);
            AccentContrast = lum > 165 ? Color.FromArgb(255, 0, 0, 0) : Color.FromArgb(255, 255, 255, 255);

            if (dark)
            {
                SetBrush(res, "VynkBackgroundBrush", 0, 0, 0);
                SetBrush(res, "VynkForegroundBrush", 255, 255, 255);
                SetBrush(res, "VynkSecondaryBrush", 166, 166, 166);
                SetBrush(res, "VynkSubtleBrush", 115, 115, 115);
                SetBrush(res, "VynkDividerBrush", 42, 42, 42);
                SetBrush(res, "VynkPanelBrush", 26, 26, 26);
                SetBrush(res, "VynkOtherBubbleBrush", 38, 38, 38);
                SetBrush(res, "VynkOtherBubbleTextBrush", 255, 255, 255);
                SetBrush(res, "VynkInputBrush", 26, 26, 26);
                SetBrush(res, "VynkBarBrush", 0, 0, 0);
                SetBrush(res, "VynkOnlineBrush", 108, 203, 95);
                SetBrush(res, "VynkErrorBrush", 255, 107, 107);
            }
            else
            {
                SetBrush(res, "VynkBackgroundBrush", 255, 255, 255);
                SetBrush(res, "VynkForegroundBrush", 0, 0, 0);
                SetBrush(res, "VynkSecondaryBrush", 95, 95, 95);
                SetBrush(res, "VynkSubtleBrush", 130, 130, 130);
                SetBrush(res, "VynkDividerBrush", 217, 217, 217);
                SetBrush(res, "VynkPanelBrush", 242, 242, 242);
                SetBrush(res, "VynkOtherBubbleBrush", 237, 237, 237);
                SetBrush(res, "VynkOtherBubbleTextBrush", 0, 0, 0);
                SetBrush(res, "VynkInputBrush", 242, 242, 242);
                SetBrush(res, "VynkBarBrush", 255, 255, 255);
                SetBrush(res, "VynkOnlineBrush", 16, 124, 16);
                SetBrush(res, "VynkErrorBrush", 196, 43, 28);
            }
            SetBrush(res, "AccentBrush", accent);
            SetBrush(res, "AccentSoftBrush", Color.FromArgb(56, accent.R, accent.G, accent.B));
            SetBrush(res, "AccentContrastBrush", AccentContrast);
        }

        /// <summary>
        /// Change the colour of the existing brush from App.xaml. The brush object stays the same, so
        /// every {ThemeResource} / {StaticResource} reference keeps working. A resource is replaced only
        /// when its key is missing.
        /// </summary>
        private static void SetBrush(ResourceDictionary res, string key, byte r, byte g, byte b)
        {
            SetBrush(res, key, Color.FromArgb(255, r, g, b));
        }

        private static void SetBrush(ResourceDictionary res, string key, Color color)
        {
            try
            {
                SolidColorBrush existing = res[key] as SolidColorBrush;
                if (existing != null)
                {
                    existing.Color = color;
                    return;
                }
            }
            catch
            {
            }
            try
            {
                res[key] = new SolidColorBrush(color);
            }
            catch
            {
            }
        }

        public static SolidColorBrush Brush(string key)
        {
            try { return Application.Current.Resources[key] as SolidColorBrush; }
            catch { return null; }
        }

        public static Color AvatarColor(string name)
        {
            Color[] palette =
            {
                Color.FromArgb(255, 23, 107, 255),
                Color.FromArgb(255, 0, 137, 123),
                Color.FromArgb(255, 142, 68, 173),
                Color.FromArgb(255, 211, 84, 0),
                Color.FromArgb(255, 192, 57, 43),
                Color.FromArgb(255, 41, 128, 185),
                Color.FromArgb(255, 96, 125, 139),
                Color.FromArgb(255, 58, 143, 70)
            };
            if (string.IsNullOrEmpty(name)) return palette[0];
            int h = 0;
            for (int i = 0; i < name.Length; i++) h = (h * 31 + name[i]) & 0x7FFFFFFF;
            return palette[h % palette.Length];
        }
    }
}
