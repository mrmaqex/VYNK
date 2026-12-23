package com.vynk.app.database;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/** SQLite cache for offline use (conversations, messages, profiles, statuses, outbox state). */
public class VynkDatabase extends SQLiteOpenHelper {
    private static final String NAME = "vynk.db";
    private static final int VERSION = 1;
    private static VynkDatabase instance;

    private VynkDatabase(Context context) {
        super(context.getApplicationContext(), NAME, null, VERSION);
    }

    public static synchronized VynkDatabase get(Context context) {
        if (instance == null) {
            instance = new VynkDatabase(context);
        }
        return instance;
    }

    public static SQLiteDatabase db(Context context) {
        return get(context).getWritableDatabase();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS profiles (" +
                "id TEXT PRIMARY KEY, username TEXT, display_name TEXT, bio TEXT, avatar_url TEXT, " +
                "is_online INTEGER, last_seen_at INTEGER, created_at INTEGER, is_self INTEGER DEFAULT 0, " +
                "privacy_last_seen TEXT, privacy_online TEXT, privacy_profile TEXT, privacy_read_receipts INTEGER, updated_at INTEGER)");

        db.execSQL("CREATE TABLE IF NOT EXISTS conversations (" +
                "id TEXT PRIMARY KEY, type TEXT, name TEXT, description TEXT, avatar_url TEXT, created_by TEXT, " +
                "peer_id TEXT, role TEXT, members_count INTEGER DEFAULT 0, muted INTEGER DEFAULT 0, pinned INTEGER DEFAULT 0, " +
                "archived INTEGER DEFAULT 0, marked_unread INTEGER DEFAULT 0, unread_count INTEGER DEFAULT 0, " +
                "joined_at INTEGER, last_read_at INTEGER, updated_at INTEGER, last_message_id TEXT, " +
                "last_message_sender_id TEXT, last_message_kind TEXT, last_message_body TEXT, " +
                "last_message_media_name TEXT, last_message_duration INTEGER DEFAULT 0, last_message_at INTEGER DEFAULT 0)");

        db.execSQL("CREATE TABLE IF NOT EXISTS messages (" +
                "local_id INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT, client_uuid TEXT UNIQUE, conversation_id TEXT, " +
                "sender_id TEXT, kind TEXT, body TEXT, reply_to_id TEXT, media_path TEXT, media_mime TEXT, " +
                "media_size INTEGER DEFAULT 0, media_name TEXT, media_duration_ms INTEGER DEFAULT 0, " +
                "media_width INTEGER DEFAULT 0, media_height INTEGER DEFAULT 0, thumb_path TEXT, edited_at INTEGER DEFAULT 0, " +
                "deleted_at INTEGER DEFAULT 0, created_at INTEGER, updated_at INTEGER, status TEXT DEFAULT 'sent', " +
                "local_media_path TEXT, receipt_delivered INTEGER DEFAULT 0, receipt_read INTEGER DEFAULT 0, error TEXT)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_messages_conv_created ON messages (conversation_id, created_at DESC)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_messages_server ON messages (id)");

        db.execSQL("CREATE TABLE IF NOT EXISTS contacts (contact_id TEXT PRIMARY KEY, favorite INTEGER DEFAULT 0, created_at INTEGER DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS blocked (user_id TEXT PRIMARY KEY, username TEXT, display_name TEXT, avatar_url TEXT, blocked_at INTEGER DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS typing (conversation_id TEXT, user_id TEXT, updated_at INTEGER, PRIMARY KEY (conversation_id, user_id))");

        db.execSQL("CREATE TABLE IF NOT EXISTS statuses (" +
                "id TEXT PRIMARY KEY, user_id TEXT, kind TEXT, body TEXT, caption TEXT, background TEXT, " +
                "media_path TEXT, media_mime TEXT, thumb_path TEXT, privacy TEXT, created_at INTEGER, expires_at INTEGER, viewed INTEGER DEFAULT 0)");

        db.execSQL("CREATE TABLE IF NOT EXISTS calls (" +
                "id TEXT PRIMARY KEY, caller_id TEXT, callee_id TEXT, kind TEXT, status TEXT, relay TEXT, " +
                "created_at INTEGER, answered_at INTEGER, ended_at INTEGER, end_reason TEXT, updated_at INTEGER)");

        db.execSQL("CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Version 1 is the first public schema; future versions add ALTER TABLE migrations here.
    }
}
