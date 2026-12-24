using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Data.Json;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Vynk.Windows.Pages;
using Vynk.Windows.ViewModels;

namespace Vynk.Windows.Views
{
    /// <summary>Status list grouped by user. Statuses come from the statuses table, not vynk_sync.</summary>
    public partial class StatusView : UserControl
    {
        private bool _loading;
        private bool _reload;

        public StatusView()
        {
            InitializeComponent();
            Loaded += OnLoaded;
        }

        private async void OnLoaded(object sender, RoutedEventArgs e)
        {
            await RefreshAsync();
        }

        public async Task RefreshAsync()
        {
            if (_loading)
            {
                _reload = true;
                return;
            }
            _loading = true;
            try
            {
                Profile own = SyncService.OwnProfile;
                if (own != null)
                {
                    // Refresh the header each time: the name or photo may have changed on another device.
                    MyAvatar.DisplayName = own.Name;
                    MyAvatar.AvatarPath = own.AvatarUrl;
                    MyName.Text = own.Name;
                }
                string myId = own != null ? own.Id : (AppState.Session != null ? AppState.Session.UserId : null);
                JsonArray statuses = await VynkService.GetStatusesAsync();
                HashSet<string> seen = new HashSet<string>();
                if (!string.IsNullOrEmpty(myId))
                {
                    try
                    {
                        JsonArray views = await VynkService.GetStatusViewsAsync(myId);
                        foreach (IJsonValue v in views)
                        {
                            if (v == null || v.ValueType != JsonValueType.Object) continue;
                            string sid = JsonX.Str(v.GetObject(), "status_id");
                            if (!string.IsNullOrEmpty(sid)) seen.Add(sid);
                        }
                    }
                    catch
                    {
                    }
                }

                List<StatusItem> items = new List<StatusItem>();
                List<string> userIds = new List<string>();
                foreach (IJsonValue v in statuses)
                {
                    if (v == null || v.ValueType != JsonValueType.Object) continue;
                    StatusItem s = StatusItem.FromJson(v.GetObject());
                    if (s == null || s.IsExpired || string.IsNullOrEmpty(s.UserId)) continue;
                    s.Viewed = s.UserId == myId || seen.Contains(s.Id);
                    items.Add(s);
                    if (!userIds.Contains(s.UserId)) userIds.Add(s.UserId);
                }
                if (userIds.Count > 0)
                {
                    try { await SyncService.EnsureProfilesAsync(userIds); }
                    catch { }
                }

                Dictionary<string, List<StatusItem>> groups = new Dictionary<string, List<StatusItem>>();
                foreach (StatusItem s in items)
                {
                    List<StatusItem> g;
                    if (!groups.TryGetValue(s.UserId, out g))
                    {
                        g = new List<StatusItem>();
                        groups[s.UserId] = g;
                    }
                    g.Add(s);
                }

                List<StatusRow> rows = new List<StatusRow>();
                foreach (KeyValuePair<string, List<StatusItem>> kv in groups)
                {
                    List<StatusItem> g = kv.Value;
                    g.Sort((a, b) => b.CreatedAt.CompareTo(a.CreatedAt));
                    Profile p = SyncService.GetProfile(kv.Key);
                    bool ownRow = kv.Key == myId;
                    StatusRow row = new StatusRow();
                    row.UserId = kv.Key;
                    row.Name = ownRow ? "My status" : (p != null ? p.Name : "Vynk user");
                    row.AvatarPath = p != null ? p.AvatarUrl : null;
                    row.Count = g.Count;
                    row.Preview = Format.StatusText(g[0]);
                    row.TimeText = Format.TimeAgo(g[0].CreatedAt);
                    int unseen = 0;
                    foreach (StatusItem s in g) if (!s.Viewed) unseen++;
                    row.UnseenCount = ownRow ? 0 : unseen;
                    row.Own = ownRow;
                    rows.Add(row);
                }
                rows.Sort((a, b) =>
                {
                    if (a.Own != b.Own) return a.Own ? -1 : 1;
                    if (a.UnseenCount > 0 != b.UnseenCount > 0) return a.UnseenCount > 0 ? -1 : 1;
                    return string.Compare(a.Name, b.Name, StringComparison.OrdinalIgnoreCase);
                });

                List.ItemsSource = rows;
                bool empty = rows.Count == 0;
                EmptyText.Text = "no status updates yet";
                EmptyText.Visibility = empty ? Visibility.Visible : Visibility.Collapsed;
                List.Visibility = empty ? Visibility.Collapsed : Visibility.Visible;
            }
            catch
            {
                // Keep whatever is already shown when offline.
                if (List.ItemsSource == null)
                {
                    EmptyText.Text = "Could not load status updates. Check your connection and try again.";
                    EmptyText.TextWrapping = TextWrapping.Wrap;
                    EmptyText.TextAlignment = TextAlignment.Center;
                    EmptyText.Margin = new Thickness(24, 0, 24, 0);
                    EmptyText.Visibility = Visibility.Visible;
                    List.Visibility = Visibility.Collapsed;
                }
            }
            finally
            {
                _loading = false;
                if (_reload)
                {
                    _reload = false;
                    var ignore = RefreshAsync();
                }
            }
        }

        private void Add_Click(object sender, RoutedEventArgs e)
        {
            Nav.Go(typeof(StatusComposerPage));
        }

        private void List_ItemClick(object sender, ItemClickEventArgs e)
        {
            StatusRow row = e.ClickedItem as StatusRow;
            if (row != null) Nav.Go(typeof(StatusViewerPage), row.UserId);
        }
    }
}
