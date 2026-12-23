package com.vynk.app.ui;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.vynk.app.media.ImageLoader;

/** Square profile picture with an initial fallback and an optional green online dot. */
public class AvatarView extends FrameLayout {
    private ImageView image;
    private TextView letter;
    private View dot;
    private int sizeDp = 44;
    private String currentPath;
    private String currentName;

    public AvatarView(Context context) {
        super(context);
        init();
    }

    public AvatarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        int pad = Ui.dp(getContext(), 0);
        setPadding(pad, pad, pad, pad);
        image = new ImageView(getContext());
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(image, new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.FILL_PARENT));

        letter = new TextView(getContext());
        letter.setGravity(Gravity.CENTER);
        letter.setTextColor(Color.WHITE);
        letter.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        addView(letter, new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.FILL_PARENT));

        dot = new View(getContext());
        LayoutParams dlp = new LayoutParams(Ui.dp(getContext(), 11), Ui.dp(getContext(), 11));
        dlp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
        addView(dot, dlp);
        dot.setVisibility(GONE);
    }

    public void setSizeDp(int dp) {
        sizeDp = dp;
        int px = Ui.dp(getContext(), dp);
        LayoutParams lp = new LayoutParams(px, px);
        setLayoutParams(lp);
        requestLayout();
    }

    public void setAvatar(String path, String displayName, boolean online, Palette p) {
        currentPath = path;
        currentName = displayName;
        int px = Ui.dp(getContext(), sizeDp);
        setBackgroundDrawable(Ui.roundRect(Ui.avatarColor(displayName), sizeDp * 0.28f, getContext()));
        if (path == null || path.length() == 0) {
            image.setVisibility(GONE);
            image.setImageDrawable(null);
            letter.setVisibility(VISIBLE);
            letter.setText(Ui.initialOf(displayName));
            letter.setTextSize(Math.max(12, sizeDp * 0.4f));
        } else {
            letter.setVisibility(VISIBLE);
            letter.setText(Ui.initialOf(displayName));
            letter.setTextSize(Math.max(12, sizeDp * 0.4f));
            image.setVisibility(GONE);
            final String expected = path;
            ImageLoader.loadAvatar(getContext(), image, px, "avatars", path, new ImageLoader.OnBitmap() {
                public void onBitmap(boolean ok) {
                    if (expected.equals(currentPath)) {
                        if (ok) {
                            image.setVisibility(VISIBLE);
                            letter.setVisibility(GONE);
                        } else {
                            image.setVisibility(GONE);
                            letter.setVisibility(VISIBLE);
                        }
                    }
                }
            });
        }
        if (dot != null) {
            dot.setBackgroundDrawable(Ui.circle(0xFF22C55E));
            dot.setVisibility(online ? VISIBLE : GONE);
        }
    }

    /** Shows a locally chosen bitmap (used for the registration preview). */
    public void setLocalBitmap(android.graphics.Bitmap bmp, String displayName) {
        currentPath = null;
        currentName = displayName;
        setBackgroundDrawable(Ui.roundRect(Ui.avatarColor(displayName), 20, getContext()));
        if (bmp != null) {
            image.setImageBitmap(bmp);
            image.setVisibility(VISIBLE);
            letter.setVisibility(GONE);
        } else {
            image.setImageDrawable(null);
            image.setVisibility(GONE);
            letter.setVisibility(VISIBLE);
            letter.setText(Ui.initialOf(displayName));
        }
        dot.setVisibility(GONE);
    }

    public void reuse() {
        currentPath = null;
        currentName = null;
        if (image != null) {
            image.setImageDrawable(null);
            image.setVisibility(GONE);
        }
        if (letter != null) {
            letter.setVisibility(VISIBLE);
        }
    }
}
