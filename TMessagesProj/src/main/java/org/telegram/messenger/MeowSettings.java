package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Calendar;

/**
 * MeowGram feature settings (shared contract between the settings screen and
 * the feature implementations in other parts of the fork).
 *
 * Everything lives in the "meow_settings" SharedPreferences and every
 * feature defaults to OFF. All accessors are static and null-safe: if the
 * application context is not ready yet they return the default value.
 */
public class MeowSettings {

    public static final String KEY_HIDE_ONLINE = "hide_online";
    public static final String KEY_RANDOM_READ_DELAY = "random_read_delay";
    public static final String KEY_SCREENSHOT_SECRET = "screenshot_secret";
    public static final String KEY_SAVE_VIEW_ONCE = "save_view_once";
    public static final String KEY_IGNORE_VIEW_ONCE = "ignore_view_once";
    public static final String KEY_FAKE_LAST_SEEN = "fake_last_seen";
    public static final String KEY_ALIASES = "aliases";
    public static final String KEY_EMERGENCY = "emergency";
    public static final String KEY_CHAT_LOCK = "chat_lock";
    public static final String KEY_INCOGNITO_SEARCH = "incognito_search";
    public static final String KEY_AUTO_CACHE_MEDIA = "auto_cache_media";
    public static final String KEY_RESTRICTED_SAVE = "restricted_save";
    public static final String KEY_FAST_DOWNLOAD = "fast_download";
    public static final String KEY_IGNORE_SELF_DESTRUCT = "ignore_self_destruct";
    public static final String KEY_MANUAL_READ = "manual_read";
    public static final String KEY_STORY_GHOST = "story_ghost";
    public static final String KEY_STORY_REPLY_GHOST = "story_reply_ghost";
    public static final String KEY_STRIP_EXIF = "strip_exif";
    public static final String KEY_RANDOM_FILE_NAME = "random_file_name";
    public static final String KEY_FAKE_LOCATION = "fake_location";
    public static final String KEY_CHANNEL_NO_VIEWS = "channel_no_views";
    public static final String KEY_ONE_TIME_INVITE = "one_time_invite";
    public static final String KEY_HOW_OTHERS_SEE_ME = "how_others_see_me";
    public static final String KEY_DEV_MODE = "dev_mode";
    public static final String KEY_HIDE_UNREAD_COUNT = "hide_unread_count";
    public static final String KEY_NO_LINK_PREVIEW = "no_link_preview";
    public static final String KEY_KEEP_SCREEN_ON = "keep_screen_on";
    public static final String KEY_HIDE_ONLINE_DOT = "hide_online_dot";
    public static final String KEY_HIDE_VIEWS_COUNT = "hide_views_count";
    public static final String KEY_NO_DOUBLE_TAP_REACTION = "no_double_tap_reaction";
    public static final String KEY_HIDE_TYPING_IN_LIST = "hide_typing_in_list";
    public static final String KEY_HIDE_READ_TICKS = "hide_read_ticks";
    public static final String KEY_NO_AUTOPLAY_MEDIA = "no_autoplay_media";
    public static final String KEY_HIDE_STORIES_ROW = "hide_stories_row";
    public static final String KEY_HIDE_FORWARDED_LABEL = "hide_forwarded_label";
    public static final String KEY_HIDE_SENDER_NAME = "hide_sender_name";
    private static final String KEY_FAKE_LOCATION_RADIUS = "fake_location_radius";
    private static final String KEY_SAVE_FOLDER_URI = "save_folder_uri";
    private static final String KEY_LAST_SAVE_AS_URI = "last_save_as_uri";

    private static final String PREFS_NAME = "meow_settings";
    private static final String KEY_FAKE_FROM_HOUR = "fake_from_hour";
    private static final String KEY_FAKE_TO_HOUR = "fake_to_hour";
    private static final String KEY_EMERGENCY_CODE_HASH = "emergency_code_sha256";
    private static final String KEY_VOICE_EFFECT = "voice_effect";
    private static final String KEY_CALL_VOICE_EFFECT = "call_voice_effect";
    private static final String KEY_ICON_CHOICE = "icon_choice";
    public static final String DEFAULT_ICON = "org.telegram.messenger.DefaultIcon";

    private MeowSettings() {
    }

    private static SharedPreferences prefs() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return null;
        }
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // ---- feature toggles (all default off) ----

    public static boolean getBool(String key) {
        SharedPreferences p = prefs();
        return p != null && key != null && p.getBoolean(key, false);
    }

    public static void setBool(String key, boolean v) {
        SharedPreferences p = prefs();
        if (p == null || key == null) {
            return;
        }
        p.edit().putBoolean(key, v).apply();
    }

    public static boolean hideOnline() {
        return getBool(KEY_HIDE_ONLINE);
    }

    public static boolean randomReadDelay() {
        return getBool(KEY_RANDOM_READ_DELAY);
    }

    public static boolean screenshotSecret() {
        return getBool(KEY_SCREENSHOT_SECRET);
    }

    public static boolean saveViewOnce() {
        return getBool(KEY_SAVE_VIEW_ONCE);
    }

    public static boolean ignoreViewOnce() {
        return getBool(KEY_IGNORE_VIEW_ONCE);
    }

    public static boolean fakeLastSeen() {
        return getBool(KEY_FAKE_LAST_SEEN);
    }

    public static boolean aliasesEnabled() {
        return getBool(KEY_ALIASES);
    }

    public static boolean emergencyEnabled() {
        return getBool(KEY_EMERGENCY);
    }

    public static boolean chatLockEnabled() {
        return getBool(KEY_CHAT_LOCK);
    }

    public static boolean incognitoSearch() {
        return getBool(KEY_INCOGNITO_SEARCH);
    }

    public static boolean autoCacheMedia() {
        return getBool(KEY_AUTO_CACHE_MEDIA);
    }

    public static boolean restrictedSave() {
        return getBool(KEY_RESTRICTED_SAVE);
    }

    /** True if this message was already auto-saved to the gallery once. */
    public static boolean wasAutoSaved(long dialogId, int messageId) {
        return getDialogBool("autosaved:" + messageId + ":", dialogId);
    }

    public static void markAutoSaved(long dialogId, int messageId) {
        SharedPreferences p = prefs();
        if (p == null) return;
        // commit (not apply) so killing the app right after opening cannot lose the flag
        p.edit().putBoolean("autosaved:" + messageId + ":" + dialogId, true).commit();
    }

    public static boolean ignoreSelfDestruct() {
        return getBool(KEY_IGNORE_SELF_DESTRUCT);
    }

    public static boolean fastDownload() {
        return getBool(KEY_FAST_DOWNLOAD);
    }

    public static boolean manualRead() { return getBool(KEY_MANUAL_READ); }
    public static boolean storyGhost() { return getBool(KEY_STORY_GHOST); }
    public static boolean storyReplyGhost() { return getBool(KEY_STORY_REPLY_GHOST); }
    public static boolean stripExif() { return getBool(KEY_STRIP_EXIF); }
    public static boolean randomFileName() { return getBool(KEY_RANDOM_FILE_NAME); }
    public static boolean fakeLocation() { return getBool(KEY_FAKE_LOCATION); }
    public static boolean channelNoViews() { return getBool(KEY_CHANNEL_NO_VIEWS); }
    public static boolean oneTimeInvite() { return getBool(KEY_ONE_TIME_INVITE); }
    public static boolean howOthersSeeMe() { return getBool(KEY_HOW_OTHERS_SEE_ME); }
    public static boolean devMode() { return getBool(KEY_DEV_MODE); }
    public static boolean hideUnreadCount() { return getBool(KEY_HIDE_UNREAD_COUNT); }
    public static boolean noLinkPreview() { return getBool(KEY_NO_LINK_PREVIEW); }
    public static boolean keepScreenOn() { return getBool(KEY_KEEP_SCREEN_ON); }
    public static boolean hideOnlineDot() { return getBool(KEY_HIDE_ONLINE_DOT); }
    public static boolean hideViewsCount() { return getBool(KEY_HIDE_VIEWS_COUNT); }
    public static boolean noDoubleTapReaction() { return getBool(KEY_NO_DOUBLE_TAP_REACTION); }
    public static boolean hideTypingInList() { return getBool(KEY_HIDE_TYPING_IN_LIST); }
    public static boolean hideReadTicks() { return getBool(KEY_HIDE_READ_TICKS); }
    public static boolean noAutoplayMedia() { return getBool(KEY_NO_AUTOPLAY_MEDIA); }
    public static boolean hideStoriesRow() { return getBool(KEY_HIDE_STORIES_ROW); }
    public static boolean hideForwardedLabel() { return getBool(KEY_HIDE_FORWARDED_LABEL); }
    public static boolean hideSenderName() { return getBool(KEY_HIDE_SENDER_NAME); }

    public static int fakeLocationRadius() {
        SharedPreferences p = prefs();
        int v = p == null ? 500 : p.getInt(KEY_FAKE_LOCATION_RADIUS, 500);
        return v == 100 || v == 500 || v == 1000 || v == 5000 ? v : 500;
    }
    public static void setFakeLocationRadius(int v) {
        SharedPreferences p = prefs();
        if (p != null) p.edit().putInt(KEY_FAKE_LOCATION_RADIUS, v).apply();
    }

    /** SAF tree URI of the user-chosen save folder, or "" for the default gallery folder. */
    public static String saveFolderUri() {
        SharedPreferences p = prefs();
        if (p == null) return "";
        String v = p.getString(KEY_SAVE_FOLDER_URI, "");
        return v == null ? "" : v;
    }

    public static void setSaveFolderUri(String uri) {
        SharedPreferences p = prefs();
        if (p == null) return;
        if (uri == null || uri.isEmpty()) p.edit().remove(KEY_SAVE_FOLDER_URI).apply();
        else p.edit().putString(KEY_SAVE_FOLDER_URI, uri).apply();
    }

    /** Last document URI chosen in save-as, used as the picker's starting point. */
    public static String lastSaveAsUri() {
        SharedPreferences p = prefs();
        if (p == null) return "";
        String v = p.getString(KEY_LAST_SAVE_AS_URI, "");
        return v == null ? "" : v;
    }

    public static void setLastSaveAsUri(String uri) {
        SharedPreferences p = prefs();
        if (p == null || uri == null || uri.isEmpty()) return;
        p.edit().putString(KEY_LAST_SAVE_AS_URI, uri).apply();
    }

    // ---- per-dialog flags ----

    private static boolean getDialogBool(String prefix, long dialogId) {
        SharedPreferences p = prefs();
        return p != null && p.getBoolean(prefix + dialogId, false);
    }

    private static void setDialogBool(String prefix, long dialogId, boolean v) {
        SharedPreferences p = prefs();
        if (p == null) {
            return;
        }
        if (v) {
            p.edit().putBoolean(prefix + dialogId, true).apply();
        } else {
            p.edit().remove(prefix + dialogId).apply();
        }
    }

    public static boolean isGhostDialog(long dialogId) {
        return getDialogBool("ghost:", dialogId);
    }

    public static void setGhostDialog(long dialogId, boolean v) {
        setDialogBool("ghost:", dialogId, v);
    }

    public static boolean isTypingHiddenDialog(long dialogId) {
        return getDialogBool("typing_hidden:", dialogId);
    }

    public static void setTypingHiddenDialog(long dialogId, boolean v) {
        setDialogBool("typing_hidden:", dialogId, v);
    }

    /** Auto-reaction config for a dialog: ""=off, "all"=random from all, else comma-separated emojis. */
    public static String autoReact(long dialogId) {
        SharedPreferences p = prefs();
        if (p == null) return "";
        String v = p.getString("autoreact:" + dialogId, "");
        return v == null ? "" : v;
    }

    /** Auto-reaction also in background (chat not open). Default ON. */
    public static boolean autoReactBackground(long dialogId) {
        SharedPreferences p = prefs();
        return p == null || p.getBoolean("autoreact_bg:" + dialogId, true);
    }

    public static void setAutoReactBackground(long dialogId, boolean v) {
        SharedPreferences p = prefs();
        if (p == null) return;
        p.edit().putBoolean("autoreact_bg:" + dialogId, v).apply();
    }

    public static void setAutoReact(long dialogId, String v) {
        SharedPreferences p = prefs();
        if (p == null) return;
        if (v == null || v.isEmpty()) p.edit().remove("autoreact:" + dialogId).apply();
        else p.edit().putString("autoreact:" + dialogId, v).apply();
    }

    public static boolean isLockedDialog(long dialogId) {
        return getDialogBool("locked:", dialogId);
    }

    public static void setLockedDialog(long dialogId, boolean v) {
        setDialogBool("locked:", dialogId, v);
    }

    // ---- local aliases ----

    /** Local alias for a dialog, or "" when none is set. */
    public static String alias(long dialogId) {
        SharedPreferences p = prefs();
        if (p == null) {
            return "";
        }
        String value = p.getString("alias:" + dialogId, "");
        return value == null ? "" : value;
    }

    /** Set a local alias; an empty (or null) value deletes it. */
    public static void setAlias(long dialogId, String alias) {
        SharedPreferences p = prefs();
        if (p == null) {
            return;
        }
        String value = alias == null ? "" : alias.trim();
        if (value.isEmpty()) {
            p.edit().remove("alias:" + dialogId).apply();
        } else {
            p.edit().putString("alias:" + dialogId, value).apply();
        }
    }

    // ---- fake last-seen schedule ----

    private static int normalizeHour(int hour) {
        int h = hour % 24;
        return h < 0 ? h + 24 : h;
    }

    public static int fakeFromHour() {
        SharedPreferences p = prefs();
        return p == null ? 0 : normalizeHour(p.getInt(KEY_FAKE_FROM_HOUR, 0));
    }

    public static int fakeToHour() {
        SharedPreferences p = prefs();
        return p == null ? 0 : normalizeHour(p.getInt(KEY_FAKE_TO_HOUR, 0));
    }

    public static void setFakeHours(int from, int to) {
        SharedPreferences p = prefs();
        if (p == null) {
            return;
        }
        p.edit()
                .putInt(KEY_FAKE_FROM_HOUR, normalizeHour(from))
                .putInt(KEY_FAKE_TO_HOUR, normalizeHour(to))
                .apply();
    }

    /**
     * True while the fake-last-seen feature is on and the current local hour
     * is inside the [from, to) window. Supports windows crossing midnight
     * (e.g. 23 -> 7). from == to means an empty window (never offline).
     */
    public static boolean isFakeOfflineNow() {
        if (!fakeLastSeen()) {
            return false;
        }
        int from = fakeFromHour();
        int to = fakeToHour();
        if (from == to) {
            return false;
        }
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (from < to) {
            return hour >= from && hour < to;
        }
        return hour >= from || hour < to;
    }

    // ---- emergency code (SHA-256 hash only, never the code itself) ----

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** Store the emergency code hashed; an empty (or null) code clears it. */
    public static void setEmergencyCode(String code) {
        SharedPreferences p = prefs();
        if (p == null) {
            return;
        }
        if (code == null || code.isEmpty()) {
            p.edit().remove(KEY_EMERGENCY_CODE_HASH).apply();
            return;
        }
        String hash = sha256Hex(code);
        if (hash != null) {
            p.edit().putString(KEY_EMERGENCY_CODE_HASH, hash).apply();
        }
    }

    public static boolean hasEmergencyCode() {
        SharedPreferences p = prefs();
        if (p == null) {
            return false;
        }
        String hash = p.getString(KEY_EMERGENCY_CODE_HASH, null);
        return hash != null && !hash.isEmpty();
    }

    public static boolean checkEmergencyCode(String code) {
        SharedPreferences p = prefs();
        if (p == null || code == null || code.isEmpty()) {
            return false;
        }
        String stored = p.getString(KEY_EMERGENCY_CODE_HASH, null);
        if (stored == null || stored.isEmpty()) {
            return false;
        }
        String hash = sha256Hex(code);
        if (hash == null) {
            return false;
        }
        return MessageDigest.isEqual(
                stored.getBytes(StandardCharsets.UTF_8),
                hash.getBytes(StandardCharsets.UTF_8));
    }

    // ---- voice effect: 0=off, 1=high, 2=low, 3=robot ----

    public static int voiceEffect() {
        SharedPreferences p = prefs();
        if (p == null) {
            return 0;
        }
        int v = p.getInt(KEY_VOICE_EFFECT, 0);
        return v < 0 || v > 3 ? 0 : v;
    }

    public static void setVoiceEffect(int v) {
        SharedPreferences p = prefs();
        if (p == null) {
            return;
        }
        p.edit().putInt(KEY_VOICE_EFFECT, v < 0 || v > 3 ? 0 : v).apply();
    }

    // ---- call voice changer: 0=off, 1=high, 2=low, 3=robot ----
    public static int callVoiceEffect() {
        SharedPreferences p = prefs();
        if (p == null) return 0;
        int v = p.getInt(KEY_CALL_VOICE_EFFECT, 0);
        return v < 0 || v > 3 ? 0 : v;
    }
    public static void setCallVoiceEffect(int v) {
        SharedPreferences p = prefs();
        if (p != null) p.edit().putInt(KEY_CALL_VOICE_EFFECT, v < 0 || v > 3 ? 0 : v).apply();
        MeowCallVoice.setEffect(v);
    }

    // ---- launcher icon choice (activity-alias class name) ----

    public static String iconChoice() {
        SharedPreferences p = prefs();
        if (p == null) {
            return DEFAULT_ICON;
        }
        String value = p.getString(KEY_ICON_CHOICE, DEFAULT_ICON);
        return value == null || value.isEmpty() ? DEFAULT_ICON : value;
    }

    public static void setIconChoice(String v) {
        SharedPreferences p = prefs();
        if (p == null) {
            return;
        }
        p.edit().putString(KEY_ICON_CHOICE, v == null || v.isEmpty() ? DEFAULT_ICON : v).apply();
    }
}
