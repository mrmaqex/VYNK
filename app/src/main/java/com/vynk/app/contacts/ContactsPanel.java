package com.vynk.app.contacts;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.database.SyncStore;
import com.vynk.app.messaging.NewChatActivity;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.profiles.ProfileActivity;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.MainPanel;
import com.vynk.app.ui.Palette;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Contacts tab: saved contacts with favorites first and quick actions. */
public class ContactsPanel extends MainPanel {
    private ContactAdapter adapter;
    private TextView empty;
    private ListView list;

    public ContactsPanel(BaseActivity activity, Palette colors) {
        super(activity, colors);
    }

    @Override
    protected View build() {
        float d = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.bg);

        LinearLayout quick = new LinearLayout(activity);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (6 * d));
        TextView find = chip("Find people", d);
        find.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                activity.startActivity(new Intent(activity, NewChatActivity.class));
            }
        });
        TextView phone = chip("Phone sync", d);
        phone.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                activity.startActivity(new Intent(activity, PhoneSyncActivity.class));
            }
        });
        LinearLayout.LayoutParams q1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams q2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        q2.leftMargin = (int) (8 * d);
        quick.addView(find, q1);
        quick.addView(phone, q2);
        root.addView(quick, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout wrap = new FrameLayout(activity);
        root.addView(wrap, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        list = new ListView(activity);
        list.setDivider(new android.graphics.drawable.ColorDrawable(colors.divider));
        list.setDividerHeight(1);
        list.setCacheColorHint(0x00000000);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        wrap.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        empty = new TextView(activity);
        empty.setText("No contacts yet.\nTap \u201CFind people\u201D to search for friends by username or name.");
        empty.setTextColor(colors.textSecondary);
        empty.setTextSize(14);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding((int) (30 * d), (int) (30 * d), (int) (30 * d), (int) (30 * d));
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.CENTER;
        wrap.addView(empty, elp);

        adapter = new ContactAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Contact c = (Contact) adapter.getItem(position);
                if (c != null) ProfileActivity.open(activity, c.id);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                Contact c = (Contact) adapter.getItem(position);
                if (c != null) showContactMenu(c);
                return true;
            }
        });
        return root;
    }

    private TextView chip(String text, float d) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(colors.primary);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding((int) (8 * d), (int) (9 * d), (int) (8 * d), (int) (9 * d));
        tv.setBackgroundDrawable(Ui.roundRect(colors.bgSecondary, 10, activity));
        return tv;
    }

    @Override
    public void refresh() {
        if (!isBuilt()) return;
        List<Contact> contacts = SyncStore.listContacts(activity);
        adapter.setItems(contacts);
        empty.setVisibility(contacts.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public boolean hasAdd() {
        return true;
    }

    @Override
    public void onAddAction() {
        new AlertDialog.Builder(activity)
                .setTitle("Add contacts")
                .setItems(new String[]{"Search by username or name", "Discover by phone number"}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) activity.startActivity(new Intent(activity, NewChatActivity.class));
                        else activity.startActivity(new Intent(activity, PhoneSyncActivity.class));
                    }
                })
                .show();
    }

    private void showContactMenu(final Contact c) {
        final String[] items = {c.favorite ? "Remove from favorites" : "Add to favorites", "Message", "Remove contact"};
        new AlertDialog.Builder(activity)
                .setTitle(c.nameOrUsername())
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            setFavorite(c, !c.favorite);
                        } else if (which == 1) {
                            startChat(c);
                        } else {
                            removeContact(c);
                        }
                    }
                })
                .show();
    }

    private void setFavorite(final Contact c, final boolean favorite) {
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_contact", c.id);
                a.put("p_add", true);
                a.put("p_favorite", favorite);
                VynkApi.rpcVoid("set_contact", a);
                return Boolean.TRUE;
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (activity.isFinishing()) return;
                SyncStore.setFavoriteLocal(activity, c.id, favorite);
                refresh();
                SyncManager.kick(activity);
            }

            public void onError(String message) {
                Ui.toast(activity, message);
            }
        });
    }

    private void removeContact(final Contact c) {
        new AlertDialog.Builder(activity)
                .setTitle("Remove contact?")
                .setMessage(c.nameOrUsername() + " will be removed from your contacts. You can still message each other.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Task.run(new Task.Work<Boolean>() {
                            public Boolean run() throws Exception {
                                JSONObject a = new JSONObject();
                                a.put("p_contact", c.id);
                                a.put("p_add", false);
                                a.put("p_favorite", JSONObject.NULL);
                                VynkApi.rpcVoid("set_contact", a);
                                return Boolean.TRUE;
                            }
                        }, new Task.Done<Boolean>() {
                            public void onSuccess(Boolean ok) {
                                if (activity.isFinishing()) return;
                                SyncStore.removeContactLocal(activity, c.id);
                                refresh();
                                SyncManager.kick(activity);
                            }

                            public void onError(String message) {
                                Ui.toast(activity, message);
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startChat(final Contact c) {
        Task.run(new Task.Work<String>() {
            public String run() throws Exception {
                JSONObject a = new JSONObject();
                a.put("p_other", c.id);
                return VynkApi.rpcString("get_or_create_direct_conversation", a);
            }
        }, new Task.Done<String>() {
            public void onSuccess(String convId) {
                if (activity.isFinishing() || convId == null) return;
                SyncManager.kick(activity);
                com.vynk.app.messaging.ChatActivity.open(activity, convId);
            }

            public void onError(String message) {
                Ui.toast(activity, Errors.friendly(new Exception(message)));
            }
        });
    }

    private class ContactAdapter extends BaseAdapter {
        private final List<Contact> items = new ArrayList<Contact>();

        public void setItems(List<Contact> list) {
            items.clear();
            if (list != null) items.addAll(list);
            notifyDataSetChanged();
        }

        public int getCount() {
            return items.size();
        }

        public Object getItem(int position) {
            return items.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public View getView(int position, View convertView, ViewGroup parent) {
            Contact c = items.get(position);
            float d = activity.getResources().getDisplayMetrics().density;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (14 * d), (int) (10 * d), (int) (14 * d), (int) (10 * d));

            AvatarView avatar = new AvatarView(activity);
            avatar.setSizeDp(46);
            avatar.setAvatar(c.avatarUrl, c.nameOrUsername(), c.isOnline != null && c.isOnline.booleanValue(), colors);
            row.addView(avatar, new LinearLayout.LayoutParams((int) (46 * d), (int) (46 * d)));

            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = (int) (12 * d);
            row.addView(texts, tlp);

            TextView name = new TextView(activity);
            name.setText(c.nameOrUsername());
            name.setTextColor(colors.textPrimary);
            name.setTextSize(15.5f);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(name);

            TextView sub = new TextView(activity);
            StringBuilder sb = new StringBuilder();
            if (c.username != null) sb.append("@").append(c.username);
            if (c.isOnline != null && c.isOnline.booleanValue()) {
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append("online");
            } else if (c.lastSeenAt > 0) {
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(TimeUtils.lastSeen(c.lastSeenAt));
            }
            sub.setText(sb.toString());
            sub.setTextColor(c.isOnline != null && c.isOnline.booleanValue() ? colors.online : colors.textSecondary);
            sub.setTextSize(12.5f);
            sub.setSingleLine(true);
            texts.addView(sub);

            if (c.favorite) {
                ImageView star = new ImageView(activity);
                star.setImageResource(R.drawable.ic_star);
                star.setColorFilter(colors.warning);
                row.addView(star, new LinearLayout.LayoutParams((int) (18 * d), (int) (18 * d)));
            }
            return row;
        }
    }
}
