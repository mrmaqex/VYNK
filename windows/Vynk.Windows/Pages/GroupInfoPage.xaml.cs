using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Threading.Tasks;
using Vynk.Windows.Common;
using Vynk.Windows.Models;
using Vynk.Windows.Services;
using Windows.Data.Json;
using Windows.Storage;
using Windows.Storage.Pickers;
using Windows.Storage.Streams;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Navigation;

namespace Vynk.Windows.Pages
{
    /// <summary>One member row in the group info page.</summary>
    public sealed class GroupMemberRow
    {
        public string Id { get; set; }
        public string Name { get; set; }
        public string Handle { get; set; }
        public string AvatarUrl { get; set; }
        public bool IsAdmin { get; set; }
        public bool IsSelf { get; set; }
        public bool IsCreator { get; set; }

        public Visibility AdminBadgeVisibility
        {
            get { return IsAdmin ? Visibility.Visible : Visibility.Collapsed; }
        }
    }

    /// <summary>One user found by the add member search.</summary>
    public sealed class GroupSearchRow
    {
        public string Id { get; set; }
        public string Name { get; set; }
        public string Handle { get; set; }
        public string AvatarUrl { get; set; }
    }

    /// <summary>
    /// Group management for admins and members: photo, name, description, member list with
    /// promote / demote / remove, add member search, and leave group.
    /// </summary>
    public sealed partial class GroupInfoPage : Page
    {
        private const long MaxPhotoBytes = 4L * 1024L * 1024L;

        private string _convId;
        private Conversation _conv;
        private string _myId;
        private bool _iAmAdmin;
        private bool _busy;
        private bool _picking;
        private List<GroupMemberRow> _members = new List<GroupMemberRow>();

        public GroupInfoPage()
        {
            InitializeComponent();
            VersionText.Text = "VYNK " + AppState.AppVersion;
        }

        protected override void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);
            _convId = e.Parameter as string;
            Profile own = SyncService.OwnProfile;
            _myId = own != null ? own.Id : (AppState.Session != null ? AppState.Session.UserId : null);
            _conv = SyncService.GetConversation(_convId);
            if (string.IsNullOrEmpty(_convId) || _conv == null || !_conv.IsGroup)
            {
                ShowMessage("This group is not available.", true);
                AdminButtons.Visibility = Visibility.Collapsed;
                LeaveButton.Visibility = Visibility.Collapsed;
                LeaveHint.Visibility = Visibility.Collapsed;
                MembersList.Visibility = Visibility.Collapsed;
                return;
            }
            _iAmAdmin = _conv.Role == "admin";
            RenderGroup();
            var ignore = LoadMembersAsync();
        }

        private void Back_Click(object sender, RoutedEventArgs e)
        {
            Nav.Back();
        }

        // ------------------------------------------------------------------
        // Rendering
        // ------------------------------------------------------------------

        private void RenderGroup()
        {
            Conversation c = SyncService.GetConversation(_convId) ?? _conv;
            _conv = c;
            if (c == null) return;
            string name = string.IsNullOrEmpty(c.Name) ? "Group" : c.Name;
            Avatar.DisplayName = name;
            Avatar.AvatarPath = c.AvatarUrl;
            NameText.Text = name;
            string desc = (c.Description ?? "").Trim();
            if (desc.Length == 0)
            {
                DescText.Text = _iAmAdmin ? "No description yet. Tap edit to add one." : "";
                DescText.Visibility = _iAmAdmin ? Visibility.Visible : Visibility.Collapsed;
            }
            else
            {
                DescText.Text = desc;
                DescText.Visibility = Visibility.Visible;
            }
            int count = _members.Count > 0 ? _members.Count : c.MembersCount;
            CountText.Text = count + (count == 1 ? " member" : " members") + (_iAmAdmin ? " · you are an admin" : "");

            AdminButtons.Visibility = _iAmAdmin ? Visibility.Visible : Visibility.Collapsed;
            MembersHint.Visibility = _iAmAdmin ? Visibility.Visible : Visibility.Collapsed;
            LeaveButton.Visibility = Visibility.Visible;
            LeaveHint.Visibility = Visibility.Visible;
        }

        private void ShowMessage(string text, bool error)
        {
            ErrorText.Text = text ?? "";
            ErrorText.Visibility = string.IsNullOrEmpty(text) ? Visibility.Collapsed : Visibility.Visible;
            ErrorText.Foreground = Theme.Brush(error ? "VynkErrorBrush" : "VynkSecondaryBrush");
        }

        private void SetBusy(bool busy)
        {
            _busy = busy;
            Busy.Visibility = busy ? Visibility.Visible : Visibility.Collapsed;
            PhotoButton.IsEnabled = !busy;
            EditButton.IsEnabled = !busy;
            AddButton.IsEnabled = !busy;
            LeaveButton.IsEnabled = !busy;
            SaveEditButton.IsEnabled = !busy;
            AddSearchButton.IsEnabled = !busy;
            MembersList.IsEnabled = !busy;
            AddResultsList.IsEnabled = !busy;
        }

        // ------------------------------------------------------------------
        // Members
        // ------------------------------------------------------------------

        private async Task LoadMembersAsync()
        {
            if (string.IsNullOrEmpty(_convId)) return;
            // Can run while the page is already busy (after a member action or adding a member).
            SetBusy(true);
            try
            {
                JsonArray arr = await VynkService.GetConversationMembersAsync(_convId);
                List<GroupMemberRow> rows = new List<GroupMemberRow>();
                bool selfFound = false;
                if (arr != null)
                {
                    foreach (IJsonValue v in arr)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        JsonObject o = v.GetObject();
                        string id = JsonX.Str(o, "user_id");
                        if (string.IsNullOrEmpty(id)) continue;
                        Profile cached = SyncService.GetProfile(id);
                        string username = JsonX.Str(o, "username");
                        if (string.IsNullOrEmpty(username) && cached != null) username = cached.Username;
                        string display = JsonX.Str(o, "display_name");
                        if (string.IsNullOrEmpty(display) && cached != null) display = cached.DisplayName;
                        string avatar = JsonX.Str(o, "avatar_url");
                        if (string.IsNullOrEmpty(avatar) && cached != null) avatar = cached.AvatarUrl;
                        string role = JsonX.Str(o, "role", "member");
                        bool self = !string.IsNullOrEmpty(_myId) && id == _myId;
                        GroupMemberRow row = new GroupMemberRow();
                        row.Id = id;
                        row.IsAdmin = role == "admin";
                        row.IsSelf = self;
                        row.IsCreator = _conv != null && !string.IsNullOrEmpty(_conv.CreatedBy) && id == _conv.CreatedBy;
                        string shown = !string.IsNullOrEmpty(display) ? display : (!string.IsNullOrEmpty(username) ? username : (cached != null ? cached.Name : "Vynk user"));
                        row.Name = shown + (self ? " (you)" : "");
                        row.Handle = !string.IsNullOrEmpty(username) ? "@" + username : (cached != null ? cached.Handle : "");
                        row.AvatarUrl = avatar;
                        if (self)
                        {
                            selfFound = true;
                            _iAmAdmin = row.IsAdmin;
                        }
                        rows.Add(row);
                    }
                }
                rows.Sort((a, b) =>
                {
                    if (a.IsCreator != b.IsCreator) return a.IsCreator ? -1 : 1;
                    if (a.IsAdmin != b.IsAdmin) return a.IsAdmin ? -1 : 1;
                    return string.Compare(a.Name, b.Name, StringComparison.OrdinalIgnoreCase);
                });
                _members = rows;
                if (!selfFound && _conv != null) _iAmAdmin = _conv.Role == "admin";
                MembersList.ItemsSource = rows;
                EmptyMembersText.Visibility = rows.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
                RenderGroup();
            }
            catch (VynkException ex)
            {
                ShowMessage(ex.Message, true);
            }
            catch
            {
                ShowMessage("Network error. Check your connection and try again.", true);
            }
            finally
            {
                SetBusy(false);
            }
        }

        private async void MembersList_ItemClick(object sender, ItemClickEventArgs e)
        {
            GroupMemberRow row = e.ClickedItem as GroupMemberRow;
            if (row == null || _busy || string.IsNullOrEmpty(row.Id)) return;
            if (row.IsSelf) return;
            if (!_iAmAdmin)
            {
                Nav.Go(typeof(ProfilePage), row.Id);
                return;
            }
            List<string> options = new List<string>();
            string baseName = row.Name ?? "This member";
            bool roleOption = !(row.IsCreator && row.IsAdmin);
            if (roleOption) options.Add(row.IsAdmin ? "Remove admin role" : "Make group admin");
            options.Add("Remove from group");
            int pick = await Dialogs.ChooseAsync(baseName, options);
            if (pick < 0 || pick >= options.Count) return;
            string choice = options[pick];
            if (choice == "Remove from group")
            {
                bool ok = await Dialogs.ConfirmAsync("Remove member", "Remove " + baseName + " from this group? They will no longer receive its messages.", "remove", "cancel");
                if (!ok) return;
                await RunMemberActionAsync(() => VynkService.RemoveGroupMemberAsync(_convId, row.Id), "Member removed.");
            }
            else
            {
                bool makeAdmin = !row.IsAdmin;
                await RunMemberActionAsync(() => VynkService.SetGroupAdminAsync(_convId, row.Id, makeAdmin),
                    makeAdmin ? baseName + " is now an admin." : "Admin role removed.");
            }
        }

        private async Task RunMemberActionAsync(Func<Task> action, string successText)
        {
            if (_busy) return;
            SetBusy(true);
            ShowMessage(null, false);
            try
            {
                await action();
                ShowMessage(successText, false);
                SyncService.RequestSync();
                await LoadMembersAsync();
            }
            catch (VynkException ex)
            {
                ShowMessage(ex.Message, true);
            }
            catch
            {
                ShowMessage("Network error. Check your connection and try again.", true);
            }
            finally
            {
                SetBusy(false);
            }
        }

        // ------------------------------------------------------------------
        // Edit name / description
        // ------------------------------------------------------------------

        private void EditInfo_Click(object sender, RoutedEventArgs e)
        {
            if (!_iAmAdmin || _conv == null || _busy) return;
            EditNameBox.Text = _conv.Name ?? "";
            EditDescBox.Text = _conv.Description ?? "";
            EditPanel.Visibility = Visibility.Visible;
            AddPanel.Visibility = Visibility.Collapsed;
            ShowMessage(null, false);
            EditNameBox.Focus(FocusState.Programmatic);
        }

        private void CancelEdit_Click(object sender, RoutedEventArgs e)
        {
            EditPanel.Visibility = Visibility.Collapsed;
        }

        private async void SaveEdit_Click(object sender, RoutedEventArgs e)
        {
            if (!_iAmAdmin || _busy) return;
            string name = (EditNameBox.Text ?? "").Trim();
            if (name.Length < 1 || name.Length > 60)
            {
                ShowMessage("Group name must have 1 to 60 characters.", true);
                return;
            }
            string desc = (EditDescBox.Text ?? "").Trim();
            if (desc.Length > 300)
            {
                ShowMessage("Keep the description under 300 characters.", true);
                return;
            }
            SetBusy(true);
            ShowMessage(null, false);
            try
            {
                await VynkService.UpdateGroupInfoAsync(_convId, name, desc, null);
                SyncService.UpdateGroupLocal(_convId, name, desc, null);
                EditPanel.Visibility = Visibility.Collapsed;
                RenderGroup();
                ShowMessage("Group updated.", false);
                SyncService.RequestSync();
            }
            catch (VynkException ex)
            {
                ShowMessage(ex.Message, true);
            }
            catch
            {
                ShowMessage("Network error. Check your connection and try again.", true);
            }
            finally
            {
                SetBusy(false);
            }
        }

        // ------------------------------------------------------------------
        // Group photo
        // ------------------------------------------------------------------

        private async void ChangePhoto_Click(object sender, RoutedEventArgs e)
        {
            if (!_iAmAdmin || _picking || _busy) return;
            _picking = true;
            try
            {
                FileOpenPicker picker = new FileOpenPicker();
                picker.SuggestedStartLocation = PickerLocationId.PicturesLibrary;
                picker.FileTypeFilter.Add(".jpg");
                picker.FileTypeFilter.Add(".jpeg");
                picker.FileTypeFilter.Add(".png");
                StorageFile file = await picker.PickSingleFileAsync();
                if (file == null) return;
                IBuffer buffer = await FileIO.ReadBufferAsync(file);
                if (buffer.Length == 0)
                {
                    ShowMessage("That file is empty. Choose another photo.", true);
                    return;
                }
                if (buffer.Length > MaxPhotoBytes)
                {
                    ShowMessage("Choose a photo smaller than 4 MB.", true);
                    return;
                }
                byte[] bytes = new byte[(int)buffer.Length];
                using (DataReader reader = DataReader.FromBuffer(buffer))
                {
                    reader.ReadBytes(bytes);
                }
                string ext = Path.GetExtension(file.Name ?? "").ToLowerInvariant();
                if (ext != ".png") ext = ".jpg";
                string mime = ext == ".png" ? "image/png" : "image/jpeg";
                // A new file name per photo keeps the old picture from showing from the image cache.
                // The picked photo is uploaded as-is, so even large photos use no extra memory on the phone.
                string path = "groups/" + _convId + "/avatar_" + DateTimeOffset.UtcNow.ToString("yyyyMMddHHmmss") + ext;
                SetBusy(true);
                ShowMessage("Uploading group photo...", false);
                try
                {
                    await VynkService.UploadMediaAsync("avatars", path, bytes, mime);
                    await VynkService.UpdateGroupInfoAsync(_convId, null, null, path);
                    SyncService.UpdateGroupLocal(_convId, null, null, path);
                    ShowMessage("Group photo updated.", false);
                    RenderGroup();
                    SyncService.RequestSync();
                }
                catch (VynkException ex)
                {
                    ShowMessage(ex.Message, true);
                }
                catch
                {
                    ShowMessage("Network error. Check your connection and try again.", true);
                }
                finally
                {
                    SetBusy(false);
                }
            }
            catch
            {
                ShowMessage("The photo could not be read. Try another one.", true);
            }
            finally
            {
                _picking = false;
            }
        }

        // ------------------------------------------------------------------
        // Add member
        // ------------------------------------------------------------------

        private void AddMember_Click(object sender, RoutedEventArgs e)
        {
            if (!_iAmAdmin || _busy) return;
            AddPanel.Visibility = Visibility.Visible;
            EditPanel.Visibility = Visibility.Collapsed;
            AddSearchBox.Text = "";
            AddResultsList.ItemsSource = null;
            AddHintText.Visibility = Visibility.Collapsed;
            ShowMessage(null, false);
            AddSearchBox.Focus(FocusState.Programmatic);
        }

        private void CancelAdd_Click(object sender, RoutedEventArgs e)
        {
            AddPanel.Visibility = Visibility.Collapsed;
        }

        private void AddSearchBox_KeyDown(object sender, global::Windows.UI.Xaml.Input.KeyRoutedEventArgs e)
        {
            if (e.Key == global::Windows.System.VirtualKey.Enter)
            {
                e.Handled = true;
                var ignore = SearchToAddAsync();
            }
        }

        private void AddSearch_Click(object sender, RoutedEventArgs e)
        {
            var ignore = SearchToAddAsync();
        }

        private async Task SearchToAddAsync()
        {
            if (_busy) return;
            string query = (AddSearchBox.Text ?? "").Trim();
            if (query.Length < 1)
            {
                ShowMessage("Type a name or username to search.", true);
                return;
            }
            SetBusy(true);
            ShowMessage(null, false);
            AddHintText.Text = "Searching...";
            AddHintText.Visibility = Visibility.Visible;
            try
            {
                JsonArray arr = await VynkService.SearchUsersAsync(query);
                HashSet<string> existing = new HashSet<string>();
                foreach (GroupMemberRow m in _members)
                {
                    if (!string.IsNullOrEmpty(m.Id)) existing.Add(m.Id);
                }
                List<GroupSearchRow> rows = new List<GroupSearchRow>();
                if (arr != null)
                {
                    foreach (IJsonValue v in arr)
                    {
                        if (v == null || v.ValueType != JsonValueType.Object) continue;
                        JsonObject o = v.GetObject();
                        string id = JsonX.Str(o, "id");
                        if (string.IsNullOrEmpty(id) || existing.Contains(id) || id == _myId) continue;
                        string username = JsonX.Str(o, "username");
                        string display = JsonX.Str(o, "display_name");
                        GroupSearchRow row = new GroupSearchRow();
                        row.Id = id;
                        row.Name = !string.IsNullOrEmpty(display) ? display : (!string.IsNullOrEmpty(username) ? username : "Vynk user");
                        row.Handle = string.IsNullOrEmpty(username) ? "" : "@" + username;
                        row.AvatarUrl = JsonX.Str(o, "avatar_url");
                        rows.Add(row);
                    }
                }
                AddResultsList.ItemsSource = rows;
                AddHintText.Text = rows.Count == 0 ? "No one new found. Try another name or username." : "tap a person to add them to the group.";
                AddHintText.Visibility = Visibility.Visible;
            }
            catch (VynkException ex)
            {
                AddHintText.Visibility = Visibility.Collapsed;
                ShowMessage(ex.Message, true);
            }
            catch
            {
                AddHintText.Visibility = Visibility.Collapsed;
                ShowMessage("Network error. Check your connection and try again.", true);
            }
            finally
            {
                SetBusy(false);
            }
        }

        private async void AddResultsList_ItemClick(object sender, ItemClickEventArgs e)
        {
            GroupSearchRow row = e.ClickedItem as GroupSearchRow;
            if (row == null || _busy || string.IsNullOrEmpty(row.Id)) return;
            SetBusy(true);
            ShowMessage(null, false);
            try
            {
                await VynkService.AddGroupMemberAsync(_convId, row.Id);
                ShowMessage(row.Name + " added to the group.", false);
                AddPanel.Visibility = Visibility.Collapsed;
                AddResultsList.ItemsSource = null;
                SyncService.RequestSync();
                await LoadMembersAsync();
            }
            catch (VynkException ex)
            {
                ShowMessage(ex.Message, true);
            }
            catch
            {
                ShowMessage("Network error. Check your connection and try again.", true);
            }
            finally
            {
                SetBusy(false);
            }
        }

        // ------------------------------------------------------------------
        // Leave group
        // ------------------------------------------------------------------

        private async void Leave_Click(object sender, RoutedEventArgs e)
        {
            if (_busy || string.IsNullOrEmpty(_convId)) return;
            bool ok = await Dialogs.ConfirmAsync("Leave group", "Leave this group? You will stop getting its messages and it will be removed from your chat list.", "leave", "cancel");
            if (!ok) return;
            SetBusy(true);
            ShowMessage(null, false);
            try
            {
                await VynkService.LeaveGroupAsync(_convId);
                SyncService.RemoveConversationLocal(_convId);
                SyncService.RequestSync();
                // Go back to the main shell: the chat page for this group must not stay in the back stack.
                Nav.Replace(typeof(ShellPage));
            }
            catch (VynkException ex)
            {
                ShowMessage(ex.Message, true);
                SetBusy(false);
            }
            catch
            {
                ShowMessage("Network error. Check your connection and try again.", true);
                SetBusy(false);
            }
        }
    }
}
