using System;
using Vynk.Windows.Common;
using Vynk.Windows.Services;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Media.Imaging;

namespace Vynk.Windows.Controls
{
    /// <summary>Round avatar: coloured initial, or the user's photo when available, plus an online dot.</summary>
    public sealed partial class AvatarControl : UserControl
    {
        public static readonly DependencyProperty DisplayNameProperty = DependencyProperty.Register(
            "DisplayName", typeof(string), typeof(AvatarControl), new PropertyMetadata("", OnDisplayNameChanged));

        public static readonly DependencyProperty AvatarPathProperty = DependencyProperty.Register(
            "AvatarPath", typeof(string), typeof(AvatarControl), new PropertyMetadata(null, OnAvatarPathChanged));

        public static readonly DependencyProperty SizeProperty = DependencyProperty.Register(
            "Size", typeof(double), typeof(AvatarControl), new PropertyMetadata(44.0, OnSizeChanged));

        public static readonly DependencyProperty ShowOnlineProperty = DependencyProperty.Register(
            "ShowOnline", typeof(bool), typeof(AvatarControl), new PropertyMetadata(false, OnOnlineChanged));

        public static readonly DependencyProperty IsOnlineProperty = DependencyProperty.Register(
            "IsOnline", typeof(bool), typeof(AvatarControl), new PropertyMetadata(false, OnOnlineChanged));

        public AvatarControl()
        {
            InitializeComponent();
            ApplySize();
            ApplyInitial();
            UpdateOnline();
        }

        public string DisplayName
        {
            get { return (string)GetValue(DisplayNameProperty); }
            set { SetValue(DisplayNameProperty, value); }
        }

        public string AvatarPath
        {
            get { return (string)GetValue(AvatarPathProperty); }
            set { SetValue(AvatarPathProperty, value); }
        }

        public double Size
        {
            get { return (double)GetValue(SizeProperty); }
            set { SetValue(SizeProperty, value); }
        }

        public bool ShowOnline
        {
            get { return (bool)GetValue(ShowOnlineProperty); }
            set { SetValue(ShowOnlineProperty, value); }
        }

        public bool IsOnline
        {
            get { return (bool)GetValue(IsOnlineProperty); }
            set { SetValue(IsOnlineProperty, value); }
        }

        private static void OnDisplayNameChanged(DependencyObject d, DependencyPropertyChangedEventArgs e)
        {
            ((AvatarControl)d).ApplyInitial();
        }

        private static void OnSizeChanged(DependencyObject d, DependencyPropertyChangedEventArgs e)
        {
            ((AvatarControl)d).ApplySize();
        }

        private static void OnOnlineChanged(DependencyObject d, DependencyPropertyChangedEventArgs e)
        {
            ((AvatarControl)d).UpdateOnline();
        }

        private static void OnAvatarPathChanged(DependencyObject d, DependencyPropertyChangedEventArgs e)
        {
            ((AvatarControl)d).LoadAvatar();
        }

        private void ApplySize()
        {
            double s = Size;
            if (s < 16) s = 16;
            RootGrid.Width = s;
            RootGrid.Height = s;
            InitialText.FontSize = Math.Max(10, s * 0.40);
            double dot = Math.Max(10, s * 0.26);
            OnlineDot.Width = dot;
            OnlineDot.Height = dot;
            OnlineDot.StrokeThickness = s >= 40 ? 2 : 1.5;
        }

        private void ApplyInitial()
        {
            string name = DisplayName;
            BgEllipse.Fill = new SolidColorBrush(Theme.AvatarColor(name));
            InitialText.Text = Format.Initial(name);
        }

        private void UpdateOnline()
        {
            OnlineDot.Visibility = (ShowOnline && IsOnline) ? Visibility.Visible : Visibility.Collapsed;
        }

        private async void LoadAvatar()
        {
            string path = AvatarPath;
            if (string.IsNullOrEmpty(path))
            {
                ImageEllipse.Visibility = Visibility.Collapsed;
                ImageEllipse.Fill = null;
                return;
            }
            try
            {
                int width = (int)Math.Max(64, Size * 2);
                BitmapImage bmp = await MediaCache.GetImageAsync("avatars", path, width);
                if (AvatarPath != path || bmp == null) return;
                ImageEllipse.Fill = new ImageBrush { ImageSource = bmp, Stretch = Stretch.UniformToFill };
                ImageEllipse.Visibility = Visibility.Visible;
            }
            catch
            {
                ImageEllipse.Visibility = Visibility.Collapsed;
            }
        }
    }
}
