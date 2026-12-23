package com.vynk.app.messaging;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.ProfileStore;
import com.vynk.app.media.GifView;
import com.vynk.app.media.ImageLoader;
import com.vynk.app.ui.AvatarView;
import com.vynk.app.ui.BaseActivity;
import com.vynk.app.ui.Palette;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Draws chat bubbles: text, replies, photos, GIFs, videos, voice notes, files and ticks. */
public class MessageAdapter extends BaseAdapter {
    public interface Callbacks {
        void onMessageClick(Message m);

        void onMessageLongClick(Message m);

        void onVoiceToggle(Message m);

        void onVoiceSeek(Message m, int positionMs);

        void onFailedClick(Message m);

        void onAvatarClick(Message m);
    }

    private final BaseActivity activity;
    private final Palette colors;
    private final Callbacks callbacks;
    private final List<Message> items = new ArrayList<Message>();
    private final String myId;
    private boolean group;

    private String playKey;
    private boolean playPlaying;
    private int playPos;
    private int playDur;

    public MessageAdapter(BaseActivity activity, Palette colors, boolean group, Callbacks callbacks) {
        this.activity = activity;
        this.colors = colors;
        this.group = group;
        this.callbacks = callbacks;
        this.myId = AuthManager.get().userId();
    }

    public void setGroup(boolean group) {
        this.group = group;
    }

    public void setItems(List<Message> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public Message findById(String id) {
        if (id == null) return null;
        for (Message m : items) {
            if (id.equals(m.id) || id.equals(m.clientUuid)) return m;
        }
        return null;
    }

    public void setPlayback(String key, boolean playing, int positionMs, int durationMs) {
        playKey = key;
        playPlaying = playing;
        playPos = positionMs;
        playDur = durationMs;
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
        final Message m = items.get(position);
        float d = activity.getResources().getDisplayMetrics().density;
        boolean mine = m.isMine(myId);
        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int bubbleMax = (int) Math.min(screenW * 0.74f, screenW - 96 * d);

        LinearLayout wrapper = new LinearLayout(activity);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding((int) (8 * d), (int) (3 * d), (int) (8 * d), (int) (3 * d));
        wrapper.setBackgroundColor(0x00000000);

        // Day separator
        if (position == 0 || !sameDay(items.get(position - 1).createdAt, m.createdAt)) {
            TextView day = new TextView(activity);
            day.setText(TimeUtils.formatDay(m.createdAt));
            day.setTextSize(11);
            day.setTextColor(colors.textSecondary);
            day.setGravity(Gravity.CENTER);
            day.setPadding((int) (10 * d), (int) (3 * d), (int) (10 * d), (int) (3 * d));
            day.setBackgroundDrawable(Ui.roundRect(colors.bgSecondary, 10, activity));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlp.gravity = Gravity.CENTER_HORIZONTAL;
            dlp.topMargin = (int) (6 * d);
            dlp.bottomMargin = (int) (6 * d);
            wrapper.addView(day, dlp);
        }

        if (m.isSystem()) {
            TextView sys = new TextView(activity);
            sys.setText(m.body == null ? "" : m.body);
            sys.setTextSize(11.5f);
            sys.setTextColor(colors.textSecondary);
            sys.setGravity(Gravity.CENTER);
            sys.setPadding((int) (12 * d), (int) (5 * d), (int) (12 * d), (int) (5 * d));
            sys.setBackgroundDrawable(Ui.roundRect(colors.bgSecondary, 10, activity));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.gravity = Gravity.CENTER_HORIZONTAL;
            slp.topMargin = (int) (2 * d);
            slp.bottomMargin = (int) (2 * d);
            wrapper.addView(sys, slp);
            return wrapper;
        }

        LinearLayout line = new LinearLayout(activity);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(mine ? Gravity.END : Gravity.START);
        wrapper.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (group && !mine) {
            AvatarView av = new AvatarView(activity);
            av.setSizeDp(30);
            String sname = ProfileStore.name(activity, m.senderId);
            String savatar = ProfileStore.avatar(activity, m.senderId);
            av.setAvatar(savatar, sname, false, colors);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams((int) (30 * d), (int) (30 * d));
            alp.topMargin = (int) (14 * d);
            alp.rightMargin = (int) (6 * d);
            av.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    callbacks.onAvatarClick(m);
                }
            });
            line.addView(av, alp);
        }

        int bubbleBg = mine ? colors.bubbleMine : colors.bubbleOther;
        int textColor = mine ? colors.bubbleMineText : colors.bubbleOtherText;
        int subColor = mine ? 0xCCFFFFFF : colors.textSecondary;

        LinearLayout bubble = new LinearLayout(activity);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding((int) (10 * d), (int) (7 * d), (int) (10 * d), (int) (6 * d));
        android.graphics.drawable.GradientDrawable bg = Ui.roundRect(bubbleBg, 14, activity);
        if (!mine && !colors.dark) bg.setStroke(Math.max(1, (int) d), colors.divider);
        bubble.setBackgroundDrawable(bg);
        int innerMax = bubbleMax - (int) (20 * d);
        line.addView(bubble, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (m.isDeleted()) {
            TextView del = new TextView(activity);
            del.setText("This message was deleted");
            del.setTextSize(14);
            del.setTypeface(Typeface.DEFAULT, Typeface.ITALIC);
            del.setTextColor(subColor);
            del.setMaxWidth(innerMax);
            bubble.addView(del);
        } else {
            if (group && !mine) {
                TextView sender = new TextView(activity);
                String sname = ProfileStore.name(activity, m.senderId);
                sender.setText(sname);
                sender.setTextSize(12);
                sender.setTypeface(Typeface.DEFAULT_BOLD);
                sender.setTextColor(colors.dark ? Ui.mixColor(Ui.avatarColor(sname + m.senderId), 0xFFFFFFFF, 0.6f)
                        : Ui.mixColor(Ui.avatarColor(sname + m.senderId), 0xFF000000, 0.8f));
                bubble.addView(sender);
            }

            // Reply quote
            if (m.replyToId != null) {
                final Message target = findById(m.replyToId);
                LinearLayout quote = new LinearLayout(activity);
                quote.setOrientation(LinearLayout.VERTICAL);
                quote.setPadding((int) (8 * d), (int) (4 * d), (int) (8 * d), (int) (4 * d));
                quote.setBackgroundDrawable(Ui.roundRect(mine ? 0x33FFFFFF : (colors.dark ? 0xFF0C1F38 : 0xFFE9F0F9), 6, activity));
                LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                qlp.bottomMargin = (int) (5 * d);
                TextView qname = new TextView(activity);
                String qn = target == null ? "Reply" : (target.isMine(myId) ? "You" : ProfileStore.name(activity, target.senderId));
                qname.setText(qn);
                qname.setTextSize(12);
                qname.setTypeface(Typeface.DEFAULT_BOLD);
                qname.setTextColor(mine ? 0xFFFFFFFF : colors.primary);
                quote.addView(qname);
                TextView qtext = new TextView(activity);
                qtext.setText(target == null ? "Original message is not loaded" : Message.previewText(activity, target));
                qtext.setTextSize(13);
                qtext.setTextColor(subColor);
                qtext.setSingleLine(true);
                qtext.setEllipsize(TextUtils.TruncateAt.END);
                qtext.setMaxWidth(innerMax);
                quote.addView(qtext);
                bubble.addView(quote, qlp);
            }

            buildContent(m, bubble, mine, textColor, subColor, innerMax, d, bubbleBg);
        }

        // Footer: time, edited, ticks
        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        footer.setPadding(0, (int) (3 * d), 0, 0);
        TextView time = new TextView(activity);
        time.setText(TimeUtils.formatTime(m.createdAt));
        time.setTextSize(10.5f);
        time.setTextColor(subColor);
        footer.addView(time);
        if (m.editedAt > 0 && !m.isDeleted()) {
            TextView edited = new TextView(activity);
            edited.setText(" · edited");
            edited.setTextSize(10.5f);
            edited.setTextColor(subColor);
            footer.addView(edited);
        }
        if (mine) {
            View tick = buildTick(m, subColor);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (tick instanceof ImageView) {
                // The pending clock is a 64px bitmap: give it an explicit small size.
                tlp.width = (int) (12 * d);
                tlp.height = (int) (12 * d);
                tlp.gravity = Gravity.CENTER_VERTICAL;
            }
            tlp.leftMargin = (int) (5 * d);
            footer.addView(tick, tlp);
        }
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        footer.setLayoutParams(flp);
        bubble.addView(footer, flp);

        final View bubbleRef = bubble;
        bubble.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                callbacks.onMessageClick(m);
            }
        });
        bubble.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                callbacks.onMessageLongClick(m);
                return true;
            }
        });
        return wrapper;
    }

    private static boolean sameDay(long a, long b) {
        java.util.Calendar ca = java.util.Calendar.getInstance();
        java.util.Calendar cb = java.util.Calendar.getInstance();
        ca.setTimeInMillis(a);
        cb.setTimeInMillis(b);
        return ca.get(java.util.Calendar.YEAR) == cb.get(java.util.Calendar.YEAR)
                && ca.get(java.util.Calendar.DAY_OF_YEAR) == cb.get(java.util.Calendar.DAY_OF_YEAR);
    }

    private View buildTick(final Message m, int subColor) {
        String state = m.tickState(myId);
        float d = activity.getResources().getDisplayMetrics().density;
        if ("pending".equals(state)) {
            ImageView clock = new ImageView(activity);
            clock.setImageResource(R.drawable.ic_clock);
            clock.setColorFilter(subColor);
            clock.setLayoutParams(new LinearLayout.LayoutParams((int) (12 * d), (int) (12 * d)));
            return clock;
        }
        if ("failed".equals(state)) {
            TextView fail = new TextView(activity);
            fail.setText("Not sent · tap");
            fail.setTextSize(10.5f);
            fail.setTypeface(Typeface.DEFAULT_BOLD);
            fail.setTextColor(colors.dark ? 0xFFFF6B6B : 0xFFB91C1C);
            fail.setPadding((int) (4 * d), (int) (2 * d), (int) (4 * d), (int) (2 * d));
            fail.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    callbacks.onFailedClick(m);
                }
            });
            return fail;
        }
        TextView ticks = new TextView(activity);
        String glyph;
        int color;
        if ("read".equals(state)) {
            glyph = "✓✓";
            color = colors.dark ? 0xFF9CD3FF : 0xFF0F55D6;
        } else if ("delivered".equals(state)) {
            glyph = "✓✓";
            color = subColor;
        } else {
            glyph = "✓";
            color = subColor;
        }
        ticks.setText(glyph);
        ticks.setTextSize(11);
        ticks.setTextColor(color);
        ticks.setTypeface(Typeface.DEFAULT_BOLD);
        return ticks;
    }

    private void buildContent(final Message m, LinearLayout bubble, final boolean mine, int textColor, int subColor, int innerMax, float d, int bubbleBg) {
        String kind = m.kind == null ? Message.KIND_TEXT : m.kind;
        if (Message.KIND_IMAGE.equals(kind)) {
            buildImage(m, bubble, innerMax, d);
            buildCaption(m, bubble, textColor, innerMax);
        } else if (Message.KIND_VIDEO.equals(kind)) {
            buildVideo(m, bubble, innerMax, d);
            buildCaption(m, bubble, textColor, innerMax);
        } else if (Message.KIND_VOICE.equals(kind) || Message.KIND_AUDIO.equals(kind)) {
            buildVoice(m, bubble, mine, textColor, subColor, d, innerMax);
        } else if (Message.KIND_FILE.equals(kind)) {
            buildFile(m, bubble, mine, textColor, subColor, d, innerMax);
        } else {
            TextView body = new TextView(activity);
            body.setText(m.body == null ? "" : m.body);
            body.setTextSize(15);
            body.setTextColor(textColor);
            body.setMaxWidth(innerMax);
            body.setLineSpacing(2f, 1.12f);
            bubble.addView(body);
        }
    }

    private void buildCaption(Message m, LinearLayout bubble, int textColor, int innerMax) {
        if (m.body == null || m.body.trim().length() == 0) return;
        TextView cap = new TextView(activity);
        cap.setText(m.body);
        cap.setTextSize(14.5f);
        cap.setTextColor(textColor);
        cap.setMaxWidth(innerMax);
        cap.setPadding(0, (int) (5 * activity.getResources().getDisplayMetrics().density), 0, 0);
        bubble.addView(cap);
    }

    private void buildImage(final Message m, LinearLayout bubble, int innerMax, float d) {
        int w = Math.min(innerMax, Math.max((int) (170 * d), Math.min(innerMax, (int) (230 * d))));
        int h;
        if (m.mediaWidth > 0 && m.mediaHeight > 0) {
            h = (int) ((long) w * m.mediaHeight / m.mediaWidth);
            if (h > (int) (250 * d)) h = (int) (250 * d);
            if (h < (int) (90 * d)) h = (int) (90 * d);
        } else {
            h = (int) (170 * d);
        }
        if ("image/gif".equals(m.mediaMime)) {
            final int gifW = w;
            final GifView gif = new GifView(activity);
            gif.setBackgroundDrawable(Ui.roundRect(colors.inputBg, 8, activity));
            bubble.addView(gif, new LinearLayout.LayoutParams(w, h));
            loadBytes(m, new BytesCallback() {
                public void onBytes(byte[] data) {
                    if (data == null || gif.setGifBytes(data)) return;
                    Bitmap bmp = ImageLoader.decodeSampled(data, Math.max(gifW, 400));
                    if (bmp != null) gif.setBackgroundDrawable(null);
                }
            });
            return;
        }
        final ImageView iv = new ImageView(activity);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundDrawable(Ui.roundRect(colors.inputBg, 8, activity));
        iv.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        bubble.addView(iv, new LinearLayout.LayoutParams(w, h));
        loadImageInto(iv, m, Math.max(w, 420));
    }

    private void buildVideo(final Message m, LinearLayout bubble, int innerMax, float d) {
        int w = Math.min(innerMax, (int) (220 * d));
        int h;
        if (m.mediaWidth > 0 && m.mediaHeight > 0) {
            h = (int) ((long) w * m.mediaHeight / m.mediaWidth);
            if (h > (int) (240 * d)) h = (int) (240 * d);
            if (h < (int) (100 * d)) h = (int) (100 * d);
        } else {
            h = (int) (125 * d);
        }
        FrameLayout frame = new FrameLayout(activity);
        frame.setBackgroundDrawable(Ui.roundRect(colors.inputBg, 8, activity));
        bubble.addView(frame, new LinearLayout.LayoutParams(w, h));

        final ImageView thumb = new ImageView(activity);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(thumb, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        String path = m.thumbPath != null ? m.thumbPath : (m.localMediaPath != null ? null : m.mediaPath);
        if (path != null) {
            ImageLoader.loadBitmap(activity, thumb, Math.max(w, 420), "media", path, new ImageLoader.OnBitmap() {
                public void onBitmap(boolean ok) {
                    if (!ok) thumb.setImageResource(R.drawable.ic_video);
                }
            });
        } else {
            thumb.setImageResource(R.drawable.ic_video);
        }

        View circle = new View(activity);
        circle.setBackgroundDrawable(Ui.circle(0x99000000));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams((int) (42 * d), (int) (42 * d));
        clp.gravity = Gravity.CENTER;
        frame.addView(circle, clp);
        ImageView play = new ImageView(activity);
        play.setImageResource(R.drawable.ic_play);
        play.setColorFilter(Color.WHITE);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams((int) (22 * d), (int) (22 * d));
        plp.gravity = Gravity.CENTER;
        frame.addView(play, plp);

        if (m.mediaDurationMs > 0) {
            TextView dur = new TextView(activity);
            dur.setText(TimeUtils.duration(m.mediaDurationMs));
            dur.setTextSize(11);
            dur.setTextColor(Color.WHITE);
            dur.setPadding((int) (6 * d), (int) (2 * d), (int) (6 * d), (int) (2 * d));
            dur.setBackgroundDrawable(Ui.roundRect(0xAA000000, 6, activity));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            dlp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
            dlp.setMargins(0, 0, (int) (6 * d), (int) (6 * d));
            frame.addView(dur, dlp);
        }
    }

    private void buildVoice(final Message m, LinearLayout bubble, boolean mine, int textColor, int subColor, float d, int innerMax) {
        final String key = m.clientUuid;
        boolean active = key != null && key.equals(playKey);
        boolean playing = active && playPlaying;
        boolean loading = active && playDur == 0 && playPlaying;
        int dur = active && playDur > 0 ? playDur : m.mediaDurationMs;
        int pos = active ? playPos : 0;

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumWidth((int) Math.min(innerMax, 190 * d));

        ImageView play = new ImageView(activity);
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setColorFilter(textColor);
        play.setPadding((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (4 * d));
        play.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                callbacks.onVoiceToggle(m);
            }
        });
        row.addView(play, new LinearLayout.LayoutParams((int) (34 * d), (int) (34 * d)));

        SeekBar bar = new SeekBar(activity);
        bar.setMax(1000);
        bar.setProgress(dur > 0 ? Math.max(0, Math.min(1000, (int) ((long) pos * 1000 / dur))) : 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        blp.leftMargin = (int) (4 * d);
        blp.rightMargin = (int) (4 * d);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    int total = playDur > 0 ? playDur : m.mediaDurationMs;
                    callbacks.onVoiceSeek(m, (int) ((long) progress * total / 1000));
                }
            }

            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        row.addView(bar, blp);

        TextView durView = new TextView(activity);
        durView.setTextSize(12);
        durView.setTextColor(subColor);
        durView.setText(loading ? "…" : (active && pos > 0 ? TimeUtils.duration(pos) + " / " : "") + TimeUtils.duration(dur));
        row.addView(durView);
        bubble.addView(row);

        if (Message.KIND_AUDIO.equals(m.kind) && m.mediaName != null) {
            TextView name = new TextView(activity);
            name.setText(m.mediaName);
            name.setTextSize(11.5f);
            name.setTextColor(subColor);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            name.setMaxWidth(innerMax);
            bubble.addView(name);
        }
    }

    private void buildFile(final Message m, LinearLayout bubble, final boolean mine, int textColor, int subColor, float d, int innerMax) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_file);
        icon.setColorFilter(textColor);
        row.addView(icon, new LinearLayout.LayoutParams((int) (30 * d), (int) (30 * d)));
        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = (int) (8 * d);
        row.addView(text, tlp);
        TextView name = new TextView(activity);
        name.setText(m.mediaName == null ? "File" : m.mediaName);
        name.setTextSize(14);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(textColor);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        name.setMaxWidth(Math.min(innerMax, (int) (190 * d)));
        text.addView(name);
        TextView meta = new TextView(activity);
        meta.setText((m.mediaSize > 0 ? TimeUtils.fileSize(m.mediaSize) + " · " : "") + (m.mediaPath != null || m.localMediaPath != null ? "Tap to open" : "Waiting to upload"));
        meta.setTextSize(11.5f);
        meta.setTextColor(subColor);
        text.addView(meta);
        ImageView dl = new ImageView(activity);
        dl.setImageResource(R.drawable.ic_download);
        dl.setColorFilter(subColor);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams((int) (20 * d), (int) (20 * d));
        dlp.leftMargin = (int) (6 * d);
        row.addView(dl, dlp);
        bubble.addView(row);
    }

    // ------------------------------------------------------------------
    // Image helpers
    // ------------------------------------------------------------------

    public interface BytesCallback {
        void onBytes(byte[] data);
    }

    private void loadBytes(final Message m, final BytesCallback cb) {
        Task.run(new Task.Work<byte[]>() {
            public byte[] run() throws Exception {
                if (m.localMediaPath != null) {
                    File f = new File(m.localMediaPath);
                    if (f.exists()) return ImageLoader.readFile(f);
                }
                if (m.mediaPath != null) {
                    File cached = ImageLoader.cachedFile(activity, "media/" + m.mediaPath);
                    if (cached.exists() && cached.length() > 0) return ImageLoader.readFile(cached);
                    byte[] data = com.vynk.app.networking.VynkApi.download("media", m.mediaPath);
                    ImageLoader.writeFile(cached, data);
                    return data;
                }
                return null;
            }
        }, new Task.Done<byte[]>() {
            public void onSuccess(byte[] value) {
                cb.onBytes(value);
            }

            public void onError(String message) {
                cb.onBytes(null);
            }
        });
    }

    private void loadImageInto(final ImageView iv, final Message m, final int targetPx) {
        final String local = m.localMediaPath;
        if (local != null) {
            final File f = new File(local);
            if (f.exists()) {
                Task.run(new Task.Work<Bitmap>() {
                    public Bitmap run() throws Exception {
                        return ImageLoader.decodeSampled(ImageLoader.readFile(f), targetPx);
                    }
                }, new Task.Done<Bitmap>() {
                    public void onSuccess(Bitmap value) {
                        if (value != null) iv.setImageBitmap(value);
                    }

                    public void onError(String message) {
                    }
                });
                return;
            }
        }
        String path = m.thumbPath != null ? m.thumbPath : m.mediaPath;
        if (path != null) {
            ImageLoader.loadBitmap(activity, iv, targetPx, "media", path, null);
        }
    }
}
