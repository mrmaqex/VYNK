package com.vynk.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vynk.app.auth.AuthManager;
import com.vynk.app.auth.LoginActivity;
import com.vynk.app.contacts.ContactsPanel;
import com.vynk.app.database.ConversationStore;
import com.vynk.app.messaging.ChatsPanel;
import com.vynk.app.messaging.SyncManager;
import com.vynk.app.notifications.SyncService;
import com.vynk.app.notifications.VynkNotificationManager;
import com.vynk.app.settings.SettingsPanel;
import com.vynk.app.status.StatusPanel;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.MainPanel;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Prefs;
import com.vynk.app.database.MessageStore;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.database.StatusStore;
import com.vynk.app.database.SyncStore;
import com.vynk.app.database.VynkDatabase;

/** Home screen: Chats, Contacts, Status and Settings tabs with a bottom bar. */
public class MainActivity extends BaseActivity implements SyncManager.Listener {
    public static final String EXTRA_TAB = "tab";
    private static final int REQ_NOTIF_PERMISSION = 81;
    private boolean askedNotifPermission = false;
    private static final int[] TAB_ICONS = {
            R.drawable.ic_tab_chats, R.drawable.ic_tab_contacts, R.drawable.ic_tab_status, R.drawable.ic_tab_settings
    };

    private int tab = 0;
    private MainPanel[] panels;
    private final View[] tabItems = new View[4];
    private final ImageView[] tabIcons = new ImageView[4];
    private final TextView[] tabLabels = new TextView[4];
    private final TextView[] tabBadges = new TextView[4];
    private FrameLayout content;
    private TextView banner;
    private ImageView btnAdd;
    private ImageView btnSearch;
    private BroadcastReceiver sessionReceiver;
    private boolean lastSyncOk = true;
    private boolean everSynced = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int startTab = getIntent().getIntExtra(EXTRA_TAB, 0);
        if (savedInstanceState != null) startTab = savedInstanceState.getInt("tab", startTab);
        if (startTab < 0 || startTab > 3) startTab = 0;
        buildHome(startTab);
    }

    /** Builds (or rebuilds, after a theme change) the whole home screen with the current palette. */
    private void buildHome(int startTab) {
        setContentView(R.layout.activity_main);

        content = (FrameLayout) findViewById(R.id.content);
        banner = (TextView) findViewById(R.id.tvBanner);
        btnAdd = (ImageView) findViewById(R.id.btnAdd);
        btnSearch = (ImageView) findViewById(R.id.btnSearch);
        findViewById(R.id.bottomNav).setBackgroundColor(colors.bgSecondary);
        findViewById(R.id.navDivider).setBackgroundColor(colors.divider);
        btnAdd.setColorFilter(colors.textSecondary);
        btnSearch.setColorFilter(colors.textSecondary);

        buildBottomNav();
        panels = new MainPanel[]{
                new ChatsPanel(this, colors),
                new ContactsPanel(this, colors),
                new StatusPanel(this, colors),
                new SettingsPanel(this, colors)
        };
        btnAdd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                panels[tab].onAddAction();
            }
        });
        btnSearch.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                panels[tab].onSearchAction();
            }
        });

        showTab(startTab);
        updateBanner();
    }

    private void buildBottomNav() {
        LinearLayout nav = (LinearLayout) findViewById(R.id.bottomNav);
        nav.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        String[] labels = {getString(R.string.tab_chats), getString(R.string.tab_contacts),
                getString(R.string.tab_status), getString(R.string.tab_settings)};
        for (int i = 0; i < 4; i++) {
            View item = inflater.inflate(R.layout.nav_tab, nav, false);
            tabItems[i] = item;
            tabIcons[i] = (ImageView) item.findViewById(R.id.navIcon);
            tabLabels[i] = (TextView) item.findViewById(R.id.navLabel);
            tabBadges[i] = (TextView) item.findViewById(R.id.navBadge);
            tabIcons[i].setImageResource(TAB_ICONS[i]);
            tabLabels[i].setText(labels[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            item.setLayoutParams(lp);
            final int index = i;
            item.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    showTab(index);
                }
            });
            nav.addView(item);
        }
    }

    private void styleTabs() {
        for (int i = 0; i < 4; i++) {
            boolean selected = i == tab;
            int color = selected ? colors.primary : colors.textSecondary;
            tabIcons[i].setColorFilter(color);
            tabLabels[i].setTextColor(color);
            tabLabels[i].setTypeface(selected ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            tabItems[i].setBackgroundColor(0x00000000);
        }
    }

    public void showTab(int index) {
        tab = index;
        content.removeAllViews();
        View v = panels[tab].getView();
        if (v.getParent() != null) {
            ((android.view.ViewGroup) v.getParent()).removeView(v);
        }
        content.addView(v, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        styleTabs();
        btnAdd.setVisibility(panels[tab].hasAdd() ? View.VISIBLE : View.GONE);
        btnSearch.setVisibility(panels[tab].hasSearch() ? View.VISIBLE : View.GONE);
        panels[tab].refresh();
    }

    public void updateBadge() {
        int unread = ConversationStore.totalUnread(this);
        if (unread <= 0) {
            tabBadges[0].setVisibility(View.GONE);
        } else {
            tabBadges[0].setBackgroundDrawable(Ui.roundRect(0xFF22C55E, 9, this));
            tabBadges[0].setText(unread > 99 ? "99+" : String.valueOf(unread));
            tabBadges[0].setVisibility(View.VISIBLE);
        }
    }

    private void updateBanner() {
        if (lastSyncOk || everSynced) {
            banner.setVisibility(View.GONE);
            return;
        }
        banner.setBackgroundDrawable(Ui.roundRect(colors.dark ? 0xFF3B2A12 : 0xFFFFF3DC, 8, this));
        banner.setTextColor(colors.warning);
        banner.setText("Offline or connecting. Tap to retry.");
        banner.setVisibility(View.VISIBLE);
        banner.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                SyncManager.kick(MainActivity.this);
            }
        });
    }

    @Override
    public void onSyncFinished(boolean ok, String error) {
        lastSyncOk = ok;
        if (ok) everSynced = true;
        updateBanner();
        updateBadge();
        if (panels != null && panels[tab].isBuilt()) panels[tab].refresh();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasExtra(EXTRA_TAB)) {
            showTab(intent.getIntExtra(EXTRA_TAB, 0));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", tab);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (colors != null && Prefs.isDark(this) != colors.dark) {
            // Theme was changed in Appearance: rebuild the home screen in place with the new colors.
            setTheme(Prefs.isDark(this) ? R.style.Theme_Vynk : R.style.Theme_Vynk_Light);
            refreshPalette();
            lastSyncOk = true;
            everSynced = false;
            buildHome(tab);
        }
        SyncManager.addListener(this);
        if (sessionReceiver == null) {
            sessionReceiver = new BroadcastReceiver() {
                public void onReceive(Context context, Intent intent) {
                    onSessionEnded();
                }
            };
            IntentFilter sessionFilter = new IntentFilter(AuthManager.ACTION_SESSION_EXPIRED);
            if (Build.VERSION.SDK_INT >= 33) {
                // RECEIVER_NOT_EXPORTED (4): this is an app-private broadcast. Android 14+ throws
                // SecurityException when the flag is missing for apps that target API 34 or newer.
                registerReceiver(sessionReceiver, sessionFilter, 4);
            } else {
                registerReceiver(sessionReceiver, sessionFilter);
            }
        }
        if (AuthManager.get().isLoggedIn()) {
            requestNotifPermission();
            SyncService.start(this);
            SyncManager.kick(this);
        }
        if (panels != null && panels[tab].isBuilt()) panels[tab].refresh();
        updateBadge();
    }

    @Override
    protected void onStop() {
        SyncManager.removeListener(this);
        if (sessionReceiver != null) {
            try {
                unregisterReceiver(sessionReceiver);
            } catch (Throwable ignored) {
            }
            sessionReceiver = null;
        }
        super.onStop();
    }

    /** Android 13+ needs the runtime notification permission before message notifications can show. */
    private void requestNotifPermission() {
        if (Build.VERSION.SDK_INT < 33 || askedNotifPermission) return;
        askedNotifPermission = true;
        try {
            if (checkCallingOrSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF_PERMISSION);
            }
        } catch (Throwable ignored) {
        }
    }

    private void onSessionEnded() {
        SyncService.stop(this);
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
        finish();
    }

    @Override
    public void onBackPressed() {
        if (tab != 0) {
            showTab(0);
            return;
        }
        super.onBackPressed();
    }

    /** Clears all cached user data after logout or account switch. */
    public static void wipeLocalData(Context c) {
        Context app = c.getApplicationContext();
        SyncService.stop(app);
        MessageStore.clearAll(app);
        ConversationStore.clearAll(app);
        ProfileStore.clearAll(app);
        StatusStore.clearAll(app);
        SyncStore.clearAll(app);
        VynkDatabase.db(app).delete("kv", null, null);
        VynkNotificationManager.cancelAllMessages(app);
        Prefs.settings(app).edit().remove("last_sync").commit();
        Prefs.clearDrafts(app);
    }
}
