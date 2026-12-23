package com.vynk.app.ui;

import android.view.View;

/** One tab panel inside MainActivity (Chats, Contacts, Status or Settings). */
public abstract class MainPanel {
    protected final BaseActivity activity;
    protected final Palette colors;
    private View root;
    private boolean built;

    protected MainPanel(BaseActivity activity, Palette colors) {
        this.activity = activity;
        this.colors = colors;
    }

    public final View getView() {
        if (!built) {
            root = build();
            built = true;
        }
        return root;
    }

    public final boolean isBuilt() {
        return built;
    }

    protected abstract View build();

    public abstract void refresh();

    public boolean hasAdd() {
        return false;
    }

    public boolean hasSearch() {
        return false;
    }

    public void onAddAction() {
    }

    public void onSearchAction() {
    }
}
