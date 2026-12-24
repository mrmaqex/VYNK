package com.vynk.app.status;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vynk.app.R;
import com.vynk.app.auth.AuthManager;
import com.vynk.app.database.StatusStore;
import com.vynk.app.media.MediaCompressor;
import com.vynk.app.networking.VynkApi;
import com.vynk.app.ui.ShellActivity;
import com.vynk.app.ui.Ui;
import com.vynk.app.util.Errors;
import com.vynk.app.util.Prefs;
import com.vynk.app.util.Task;
import com.vynk.app.util.TimeUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.UUID;

/** Compose a text, photo or video status with privacy controls and a 24 hour lifetime. */
public class StatusComposeActivity extends ShellActivity {
    private static final int REQ_PICK_IMAGE = 71;
    private static final int REQ_PICK_VIDEO = 72;
    private static final int REQ_AUDIENCE = 73;

    private static final String[] COLOR_HEX = {"#176BFF", "#0E7490", "#15803D", "#7C3AED", "#B91C1C", "#9A3412", "#0F172A"};
    private static final String[] PRIVACY_LABELS = {"My contacts", "Selected contacts", "Excluded contacts"};
    private static final String[] PRIVACY_VALUES = {"contacts", "selected", "excluded"};

    private String mode = "text";
    private String background = "#176BFF";
    private String privacy = "contacts";
    /** Privacy choice before the audience picker opened; restored if the user goes back. */
    private String privacyBeforeAudience;
    private final ArrayList<String> audience = new ArrayList<String>();
    private boolean publishing;

    // Selected media for image / video mode
    private File pickedFile;
    private String pickedMime;
    private String pickedName;
    private File pickedThumb;
    /** Decoded once when the photo is picked, so typing a caption does not decode it again. */
    private Bitmap pickedPreview;
    private int pickedDurationMs;
    private int pickedWidth;
    private int pickedHeight;

    private FrameLayout preview;
    private TextView previewText;
    private ImageView previewImage;
    private LinearLayout colorRow;
    private TextView[] modeButtons = new TextView[3];
    private TextView privacyLabel;
    private EditText etText;
    private TextView tvCounter;

    @Override
    protected void onCreateShell(Bundle savedInstanceState) {
        setTitle("New status");
        privacy = Prefs.defaultStatusPrivacy(this);
        if (!"selected".equals(privacy) && !"excluded".equals(privacy)) privacy = "contacts";
        float d = getResources().getDisplayMetrics().density;

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (26 * d));

        // Preview card
        preview = new FrameLayout(this);
        preview.setBackgroundDrawable(Ui.roundRect(Color.parseColor(background), 14, this));
        previewText = new TextView(this);
        previewText.setTextColor(Color.WHITE);
        previewText.setTextSize(22);
        previewText.setTypeface(Typeface.DEFAULT_BOLD);
        previewText.setGravity(Gravity.CENTER);
        previewText.setPadding((int) (16 * d), (int) (16 * d), (int) (16 * d), (int) (16 * d));
        preview.addView(previewText, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        previewImage = new ImageView(this);
        previewImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        previewImage.setVisibility(View.GONE);
        preview.addView(previewImage, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        preview.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if ("image".equals(mode)) pick(REQ_PICK_IMAGE, "image/*");
                else if ("video".equals(mode)) pick(REQ_PICK_VIDEO, "video/*");
                else {
                    etText.requestFocus();
                    android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        try {
                            imm.showSoftInput(etText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });
        root.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, (int) (190 * d)));

        // Mode buttons
        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = (int) (10 * d);
        String[] modeLabels = {"Text", "Photo", "Video"};
        for (int i = 0; i < 3; i++) {
            TextView b = new TextView(this);
            b.setText(modeLabels[i]);
            b.setGravity(Gravity.CENTER);
            b.setTextSize(13.5f);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setPadding((int) (8 * d), (int) (9 * d), (int) (8 * d), (int) (9 * d));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = (int) (6 * d);
            final int idx = i;
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    onModeTapped(idx);
                }
            });
            modeButtons[i] = b;
            modes.addView(b, lp);
        }
        root.addView(modes, mlp);

        // Color row (text mode only)
        colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        crlp.topMargin = (int) (10 * d);
        for (int i = 0; i < COLOR_HEX.length; i++) {
            final String hex = COLOR_HEX[i];
            View swatch = new View(this);
            swatch.setBackgroundDrawable(Ui.circle(Color.parseColor(hex)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (30 * d), (int) (30 * d));
            lp.leftMargin = (int) (4 * d);
            lp.rightMargin = (int) (4 * d);
            swatch.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    background = hex;
                    renderPreview();
                }
            });
            colorRow.addView(swatch, lp);
        }
        root.addView(colorRow, crlp);

        // Text / caption
        etText = new EditText(this);
        etText.setHint("What's on your mind?");
        etText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etText.setTextSize(15.5f);
        etText.setTextColor(colors.textPrimary);
        etText.setHintTextColor(colors.textSecondary);
        etText.setBackgroundDrawable(Ui.roundRectStroke(colors.inputBg, 10, colors.divider));
        etText.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        etText.setMaxLines(6);
        etText.setMinLines(2);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.topMargin = (int) (12 * d);
        root.addView(etText, elp);

        tvCounter = new TextView(this);
        tvCounter.setTextSize(11.5f);
        tvCounter.setTextColor(colors.textSecondary);
        tvCounter.setGravity(Gravity.RIGHT);
        root.addView(tvCounter);
        etText.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            public void afterTextChanged(android.text.Editable s) {
                renderPreview();
                updateCounter();
            }
        });

        // Privacy row
        LinearLayout privRow = new LinearLayout(this);
        privRow.setOrientation(LinearLayout.HORIZONTAL);
        privRow.setGravity(Gravity.CENTER_VERTICAL);
        privRow.setPadding(0, (int) (10 * d), 0, 0);
        TextView privTitle = new TextView(this);
        privTitle.setText("Who can see this");
        privTitle.setTextColor(colors.textPrimary);
        privTitle.setTextSize(14.5f);
        privRow.addView(privTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        privacyLabel = new TextView(this);
        privacyLabel.setTextSize(13);
        privacyLabel.setTypeface(Typeface.DEFAULT_BOLD);
        privacyLabel.setTextColor(colors.primary);
        privacyLabel.setPadding((int) (8 * d), (int) (6 * d), 0, (int) (6 * d));
        privacyLabel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                choosePrivacy();
            }
        });
        privRow.addView(privacyLabel);
        root.addView(privRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        android.widget.Button publish = Ui.button(this, colors, "Publish status", "primary");
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = (int) (18 * d);
        publish.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                publish();
            }
        });
        root.addView(publish, plp);

        TextView note = new TextView(this);
        note.setText("Statuses disappear automatically after 24 hours.");
        note.setTextColor(colors.textSecondary);
        note.setTextSize(12);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, (int) (10 * d), 0, 0);
        root.addView(note);

        sv.addView(root);
        container.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        renderModes();
        renderPrivacyLabel();
        renderPreview();
        updateCounter();
    }

    private void onModeTapped(int idx) {
        if (idx == 0) {
            mode = "text";
            renderModes();
            renderPreview();
            updateCounter();
        } else if (idx == 1) {
            pick(REQ_PICK_IMAGE, "image/*");
        } else {
            pick(REQ_PICK_VIDEO, "video/*");
        }
    }

    private void pick(int req, String mime) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType(mime);
        try {
            startActivityForResult(Intent.createChooser(i, "Choose"), req);
        } catch (Throwable t) {
            showBanner("No gallery app found on this device.", true);
        }
    }

    private void renderModes() {
        int[] resources = {R.drawable.ic_file, R.drawable.ic_gallery, R.drawable.ic_video};
        for (int i = 0; i < 3; i++) {
            boolean active = (i == 0 && "text".equals(mode)) || (i == 1 && "image".equals(mode)) || (i == 2 && "video".equals(mode));
            modeButtons[i].setTextColor(active ? 0xFFFFFFFF : colors.primary);
            modeButtons[i].setBackgroundDrawable(active ? Ui.roundRect(colors.primary, 10, this) : Ui.roundRectStroke(0x00000000, 10, colors.divider, this));
            modeButtons[i].setText(i == 0 ? "Aa  Text" : (i == 1 ? "Photo" : "Video"));
        }
        colorRow.setVisibility("text".equals(mode) ? View.VISIBLE : View.GONE);
        etText.setHint("text".equals(mode) ? "What's on your mind?" : "Add a caption (optional)");
    }

    private void renderPreview() {
        if ("text".equals(mode)) {
            previewText.setVisibility(View.VISIBLE);
            previewImage.setVisibility(View.GONE);
            previewText.setText(etText.getText().toString());
            try {
                preview.setBackgroundDrawable(Ui.roundRect(Color.parseColor(background), 14, this));
            } catch (Throwable ignored) {
            }
            previewImage.setImageDrawable(null);
        } else if ("image".equals(mode)) {
            preview.setBackgroundDrawable(Ui.roundRect(0xFF000000, 14, this));
            previewText.setVisibility(View.GONE);
            previewImage.setVisibility(View.VISIBLE);
            if (pickedPreview == null && pickedFile != null && pickedFile.exists()) {
                pickedPreview = com.vynk.app.media.ImageLoader.decodeSampled(readQuiet(pickedFile), 640);
            }
            if (pickedPreview != null) previewImage.setImageBitmap(pickedPreview);
            else previewImage.setImageDrawable(null);
        } else {
            preview.setBackgroundDrawable(Ui.roundRect(0xFF000000, 14, this));
            previewText.setVisibility(View.VISIBLE);
            previewText.setText("Video selected\nTap to change");
            previewImage.setImageDrawable(null);
        }
    }

    private static byte[] readQuiet(File f) {
        try {
            return com.vynk.app.media.ImageLoader.readFile(f);
        } catch (Throwable t) {
            return null;
        }
    }

    private void updateCounter() {
        String t = etText.getText().toString();
        int max = "text".equals(mode) ? 700 : 300;
        tvCounter.setText(t.length() + " / " + max);
        tvCounter.setTextColor(t.length() > max ? colors.error : colors.textSecondary);
    }

    private void renderPrivacyLabel() {
        String label = PRIVACY_LABELS[0];
        if ("selected".equals(privacy)) label = "Selected (" + audience.size() + ")";
        else if ("excluded".equals(privacy)) label = "Excluded (" + audience.size() + ")";
        privacyLabel.setText(label + " ▾");
    }

    private void choosePrivacy() {
        int checked = 0;
        for (int i = 0; i < PRIVACY_VALUES.length; i++) {
            if (PRIVACY_VALUES[i].equals(privacy)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Who can see this status")
                .setSingleChoiceItems(PRIVACY_LABELS, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        privacyBeforeAudience = privacy;
                        privacy = PRIVACY_VALUES[which];
                        if (!"contacts".equals(privacy)) {
                            pickAudience();
                        } else {
                            privacyBeforeAudience = null;
                            audience.clear();
                            renderPrivacyLabel();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickAudience() {
        Intent i = new Intent(this, StatusAudienceActivity.class);
        i.putExtra(StatusAudienceActivity.EXTRA_PRIVACY, privacy);
        startActivityForResult(i, REQ_AUDIENCE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_AUDIENCE) {
            if (resultCode != RESULT_OK) {
                // Back was pressed in the audience picker: keep the earlier privacy choice and list.
                if (privacyBeforeAudience != null) privacy = privacyBeforeAudience;
                privacyBeforeAudience = null;
                renderPrivacyLabel();
                return;
            }
            privacyBeforeAudience = null;
            audience.clear();
            String[] ids = data == null ? null : data.getStringArrayExtra(StatusAudienceActivity.EXTRA_IDS);
            if (ids != null) for (String id : ids) audience.add(id);
            if (audience.isEmpty() && !"contacts".equals(privacy)) {
                privacy = "contacts";
                toast("No contacts selected. Visible to all your contacts.");
            }
            renderPrivacyLabel();
            return;
        }
        if (resultCode != RESULT_OK) return;
        if ((requestCode != REQ_PICK_IMAGE && requestCode != REQ_PICK_VIDEO) || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final int req = requestCode;
        final String resolvedMime = getContentResolver().getType(uri);
        final String resolvedName = queryDisplayName(uri);
        showBanner("Preparing status…", false);
        Task.run(new Task.Work<Boolean>() {
            public Boolean run() throws Exception {
                byte[] raw = readUri(uri, 15 * 1024 * 1024);
                if (raw == null || raw.length == 0) throw new Exception("Could not read the file");
                File dir = new File(getCacheDir(), "status");
                if (!dir.exists()) dir.mkdirs();
                long stamp = System.currentTimeMillis();
                if (req == REQ_PICK_IMAGE) {
                    byte[] jpg;
                    File rawFile = new File(dir, "raw_" + stamp + ".img");
                    try {
                        write(rawFile, raw);
                        // The temp file lets the compressor apply the camera rotation from EXIF.
                        jpg = MediaCompressor.compressChatImage(raw, rawFile.getAbsolutePath());
                    } finally {
                        try {
                            rawFile.delete();
                        } catch (Throwable ignored) {
                        }
                    }
                    if (jpg == null || jpg.length == 0) throw new Exception("Could not read this image.");
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(jpg, 0, jpg.length, o);
                    File f = new File(dir, "status_" + stamp + ".jpg");
                    write(f, jpg);
                    pickedFile = f;
                    pickedMime = "image/jpeg";
                    pickedName = "status.jpg";
                    pickedWidth = Math.max(0, o.outWidth);
                    pickedHeight = Math.max(0, o.outHeight);
                    pickedDurationMs = 0;
                    pickedThumb = null;
                    pickedPreview = com.vynk.app.media.ImageLoader.decodeSampled(jpg, 640);
                    return Boolean.TRUE;
                } else {
                    String mime = resolvedMime == null || resolvedMime.length() == 0 ? "video/mp4" : resolvedMime;
                    // Statuses bucket accepts video/mp4 and video/3gpp only
                    String ext = mime.contains("3gpp") ? ".3gp" : ".mp4";
                    if (!"video/mp4".equals(mime) && !"video/3gpp".equals(mime)) {
                        mime = "video/mp4";
                        ext = ".mp4";
                    }
                    File f = new File(dir, "status_" + stamp + ext);
                    write(f, raw);
                    pickedFile = f;
                    pickedMime = mime;
                    pickedName = "status" + ext;
                    pickedDurationMs = 0;
                    pickedWidth = 0;
                    pickedHeight = 0;
                    pickedThumb = null;
                    if (Build.VERSION.SDK_INT >= 10) {
                        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                        try {
                            mmr.setDataSource(f.getAbsolutePath());
                            String dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                            if (dur != null) pickedDurationMs = Integer.parseInt(dur);
                            Bitmap frame = mmr.getFrameAtTime(1000000L);
                            if (frame != null) {
                                int max = Math.max(frame.getWidth(), frame.getHeight());
                                Bitmap small = frame;
                                if (max > 480) {
                                    float sc = 480f / max;
                                    small = Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(frame.getWidth() * sc)), Math.max(1, Math.round(frame.getHeight() * sc)), true);
                                }
                                File tf = new File(dir, "status_" + stamp + "_thumb.jpg");
                                FileOutputStream out = new FileOutputStream(tf);
                                small.compress(Bitmap.CompressFormat.JPEG, 72, out);
                                out.close();
                                pickedThumb = tf;
                                if (small != frame) small.recycle();
                                frame.recycle();
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            try {
                                mmr.release();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    return Boolean.TRUE;
                }
            }
        }, new Task.Done<Boolean>() {
            public void onSuccess(Boolean ok) {
                if (isFinishing()) return;
                hideBanner();
                mode = req == REQ_PICK_IMAGE ? "image" : "video";
                etText.setHint("image".equals(mode) ? "Add a caption (optional)" : "Add a caption (optional)");
                renderModes();
                renderPreview();
                updateCounter();
                showBanner(req == REQ_PICK_IMAGE ? "Photo ready." : "Video ready" + (pickedDurationMs > 0 ? " (" + TimeUtils.duration(pickedDurationMs) + ")" : "") + ".", false);
            }

            public void onError(String message) {
                showBanner(message, true);
            }
        });
    }

    private static void write(File f, byte[] data) throws Exception {
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(data);
            out.flush();
        } finally {
            try {
                out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private byte[] readUri(Uri uri, int maxBytes) throws Exception {
        InputStream in = "content".equals(uri.getScheme()) ? getContentResolver().openInputStream(uri) : new java.io.FileInputStream(uri.getPath());
        if (in == null) throw new Exception("Could not open the file");
        try {
            return MediaCompressor.readLimited(in, maxBytes);
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().contains("too large")) {
                throw new Exception("File is too large. Maximum size is 15 MB.");
            }
            throw e;
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private String queryDisplayName(Uri uri) {
        android.database.Cursor cur = null;
        try {
            cur = getContentResolver().query(uri, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return cur.getString(idx);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cur != null) try {
                cur.close();
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private void publish() {
        if (publishing) return;
        final String caption = etText.getText().toString().trim();
        if ("text".equals(mode)) {
            if (caption.length() == 0) {
                showBanner("Write something for your status first.", true);
                return;
            }
            if (caption.length() > 700) {
                showBanner("Text statuses can have up to 700 characters.", true);
                return;
            }
        } else {
            if (pickedFile == null || !pickedFile.exists()) {
                showBanner("Choose a photo or video first.", true);
                return;
            }
            if (caption.length() > 300) {
                showBanner("Captions can have up to 300 characters.", true);
                return;
            }
        }
        if ("selected".equals(privacy) && audience.isEmpty()) {
            showBanner("Select at least one contact for this status.", true);
            return;
        }
        publishing = true;
        showBanner("Publishing status…", false);
        final String myId = AuthManager.get().userId();
        final String useMode = mode;
        final String usePrivacy = privacy;
        final String useBackground = "text".equals(mode) ? background : "#176BFF";
        Task.run(new Task.Work<Status>() {
            public Status run() throws Exception {
                String mediaPath = null;
                String thumbPath = null;
                String mime = null;
                int duration = 0;
                if (!"text".equals(useMode)) {
                    String tmp = UUID.randomUUID().toString();
                    mediaPath = myId + "/" + tmp + "/" + pickedName;
                    VynkApi.upload("statuses", mediaPath, com.vynk.app.media.ImageLoader.readFile(pickedFile), pickedMime, false);
                    mime = pickedMime;
                    duration = pickedDurationMs;
                    if (pickedThumb != null && pickedThumb.exists()) {
                        thumbPath = myId + "/" + tmp + "/thumb.jpg";
                        VynkApi.upload("statuses", thumbPath, com.vynk.app.media.ImageLoader.readFile(pickedThumb), "image/jpeg", false);
                    }
                }
                JSONObject a = new JSONObject();
                a.put("p_kind", useMode);
                a.put("p_body", "text".equals(useMode) ? caption : JSONObject.NULL);
                a.put("p_caption", "text".equals(useMode) ? JSONObject.NULL : (caption.length() == 0 ? JSONObject.NULL : caption));
                a.put("p_media_path", mediaPath == null ? JSONObject.NULL : mediaPath);
                a.put("p_media_mime", mime == null ? JSONObject.NULL : mime);
                a.put("p_thumb_path", thumbPath == null ? JSONObject.NULL : thumbPath);
                a.put("p_background", useBackground);
                a.put("p_privacy", usePrivacy);
                JSONArray arr = new JSONArray();
                if (!"contacts".equals(usePrivacy)) {
                    for (String id : audience) arr.put(id);
                }
                a.put("p_audience", arr);
                JSONObject row = VynkApi.rpcObject("create_status", a);
                Status s = Status.fromJson(row);
                if (s == null || s.id == null) throw new Exception("Status was not saved");
                s.viewed = true;
                return s;
            }
        }, new Task.Done<Status>() {
            public void onSuccess(Status value) {
                publishing = false;
                if (isFinishing()) return;
                StatusStore.upsertLocal(StatusComposeActivity.this, value);
                Prefs.setDefaultStatusPrivacy(StatusComposeActivity.this, usePrivacy);
                toast("Status published");
                finish();
            }

            public void onError(String message) {
                publishing = false;
                if (!isFinishing()) showBanner(Errors.friendly(new Exception(message)), true);
            }
        });
    }
}
