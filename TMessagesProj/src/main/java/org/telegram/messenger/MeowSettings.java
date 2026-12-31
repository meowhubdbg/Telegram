package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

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
    public static final String KEY_FORWARD_NO_AUTHOR = "forward_no_author";
    public static final String KEY_HIDE_SENDER_NAME = "hide_sender_name";
    public static final String KEY_ANTI_DELETE = "anti_delete";
    public static final String KEY_HIDE_MESSAGE_PREVIEW = "hide_message_preview";
    public static final String KEY_HIDE_AVATARS_IN_LIST = "hide_avatars_in_list";
    public static final String KEY_HIDE_PREMIUM_STAR = "hide_premium_star";
    public static final String KEY_UPDATE_AUTO_CHECK = "update_auto_check";
    public static final String KEY_GLASS_DESIGN = "glass_design";
    public static final String KEY_HIDE_TIME_IN_LIST = "hide_time_in_list";
    public static final String KEY_HIDE_MUTE_ICON_IN_LIST = "hide_mute_icon_in_list";
    public static final String KEY_HIDE_VERIFIED_IN_LIST = "hide_verified_in_list";
    public static final String KEY_HIDE_REACTIONS_IN_CHAT = "hide_reactions_in_chat";
    public static final String KEY_HIDE_COMMENTS_BUTTON = "hide_comments_button";
    public static final String KEY_HIDE_MENTION_BADGE_IN_LIST = "hide_mention_badge_in_list";
    public static final String KEY_HIDE_PINNED_BAR = "hide_pinned_bar";
    public static final String KEY_HIDE_PIN_ICON_IN_LIST = "hide_pin_icon_in_list";
    public static final String KEY_HIDE_TIME_IN_CHAT = "hide_time_in_chat";
    public static final String KEY_HIDE_DRAFT_IN_LIST = "hide_draft_in_list";
    public static final String KEY_HIDE_EMOJI_STATUS_IN_LIST = "hide_emoji_status_in_list";
    public static final String KEY_HIDE_CHAT_HEADER_STATUS = "hide_chat_header_status";
    public static final String KEY_HIDE_EDITED_LABEL = "hide_edited_label";
    public static final String KEY_HIDE_VIA_BOT_LABEL = "hide_via_bot_label";
    public static final String KEY_HIDE_REACTION_BADGE_IN_LIST = "hide_reaction_badge_in_list";
    public static final String KEY_HIDE_ADMIN_TAG = "hide_admin_tag";
    public static final String KEY_HIDE_POST_AUTHOR = "hide_post_author";
    public static final String KEY_HIDE_POLL_VOTES_BADGE_IN_LIST = "hide_poll_votes_badge_in_list";
    public static final String KEY_HIDE_BOT_VERIFIED_IN_LIST = "hide_bot_verified_in_list";
    public static final String KEY_HIDE_SECRET_LOCK_IN_LIST = "hide_secret_lock_in_list";
    public static final String KEY_HIDE_FORWARD_ICON_IN_LIST = "hide_forward_icon_in_list";
    public static final String KEY_HIDE_GIFT_ICON_IN_LIST = "hide_gift_icon_in_list";
    private static final String KEY_AUTO_REACT_DELAY_SEC = "auto_react_delay_sec";
    private static final String KEY_UPDATE_FREQ = "update_freq";
    private static final String KEY_UPDATE_LAST_CHECK = "update_last_check";
    private static final String KEY_UPDATE_LAST_NOTIFIED = "update_last_notified";
    private static final String KEY_FAKE_LOCATION_RADIUS = "fake_location_radius";
    private static final String KEY_SAVE_FOLDER_URI = "save_folder_uri";
    private static final String KEY_LAST_SAVE_AS_URI = "last_save_as_uri";

    private static final String PREFS_NAME = "meow_settings";
    private static final String KEY_FAKE_FROM_HOUR = "fake_from_hour";
    private static final String KEY_FAKE_TO_HOUR = "fake_to_hour";
    private static final String KEY_EMERGENCY_CODE_HASH = "emergency_code_sha256"; // legacy, migrated on first successful check
    private static final String KEY_EMERGENCY_CODE_PBKDF2 = "emergency_code_pbkdf2";
    private static final String KEY_DIALOG_KEYS_MIGRATED = "meow_dialog_keys_migrated_v2";
    public static final int EMERGENCY_CODE_MIN_LENGTH = 6;
    private static final int EMERGENCY_PBKDF2_ITERATIONS = 120000;
    private static volatile boolean dialogKeysMigrationChecked;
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
        try {
            SharedPreferences p = prefs();
            return p != null && key != null && p.getBoolean(key, false);
        } catch (Throwable ignored) {
            return false; // corrupted/wrong-type local value must never crash startup
        }
    }

    // ---- startup crash guard (7446, reworked 7448) ----
    // If the previous process died during startup (marker never cleared),
    // this launch runs in safe mode: glass is suppressed for THIS launch
    // only and update check / auto-react init are skipped. The user's
    // glass preference is kept (7446 erased it silently, so the toggle
    // looked dead), a notice is left for the settings screen, and turning
    // the toggle on by hand overrides the suppression immediately. Only
    // two startup deaths in a row turn the preference itself off.
    private static final String KEY_STARTUP_PENDING = "startup_pending_v1";
    private static final String KEY_STARTUP_CRASH_STREAK = "startup_crash_streak_v1";
    private static final String KEY_GLASS_NOTICE = "glass_disabled_notice_v1";
    private static volatile boolean startupGuardChecked;
    private static volatile boolean safeModeThisLaunch;
    private static volatile boolean glassSuppressedThisLaunch;

    public static synchronized boolean beginStartupGuard() {
        if (startupGuardChecked) {
            return safeModeThisLaunch;
        }
        startupGuardChecked = true;
        try {
            SharedPreferences p = prefs();
            if (p == null) {
                return false;
            }
            boolean previousCrashed = false;
            int streak = 0;
            try {
                previousCrashed = p.getBoolean(KEY_STARTUP_PENDING, false);
                streak = p.getInt(KEY_STARTUP_CRASH_STREAK, 0);
            } catch (Throwable ignored) {
            }
            safeModeThisLaunch = previousCrashed;
            SharedPreferences.Editor editor = p.edit().putBoolean(KEY_STARTUP_PENDING, true);
            if (previousCrashed) {
                streak++;
                editor.putInt(KEY_STARTUP_CRASH_STREAK, streak);
                glassSuppressedThisLaunch = true;
                if (glassDesign()) {
                    editor.putBoolean(KEY_GLASS_NOTICE, true);
                    if (streak >= 2) {
                        editor.putBoolean(KEY_GLASS_DESIGN, false);
                    }
                }
            }
            editor.commit();
            if (previousCrashed) {
                try {
                    LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS | LiteMode.FLAG_CHAT_BLUR, false);
                    org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
                } catch (Throwable ignored) {
                }
            }
            // Startup is proven once the UI thread is still alive a few
            // seconds in; a quick swipe-kill after that is not a crash.
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    SharedPreferences prefs = prefs();
                    if (prefs != null) {
                        prefs.edit()
                            .putBoolean(KEY_STARTUP_PENDING, false)
                            .putInt(KEY_STARTUP_CRASH_STREAK, 0)
                            .apply();
                    }
                } catch (Throwable ignored) {
                }
            }, 6000);
        } catch (Throwable ignored) {
        }
        return safeModeThisLaunch;
    }

    public static boolean safeModeThisLaunch() {
        return safeModeThisLaunch;
    }

    /** Glass is on in settings but suppressed for this launch after a startup crash. */
    public static boolean glassSuppressedThisLaunch() {
        return glassSuppressedThisLaunch;
    }

    /** One-shot: true if the user should be told glass was suppressed/off after a crash. */
    public static boolean consumeGlassDisabledNotice() {
        try {
            SharedPreferences p = prefs();
            if (p != null && p.getBoolean(KEY_GLASS_NOTICE, false)) {
                p.edit().putBoolean(KEY_GLASS_NOTICE, false).apply();
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static void setBool(String key, boolean v) {
        SharedPreferences p = prefs();
        if (p == null || key == null) {
            return;
        }
        p.edit().putBoolean(key, v).apply();
        if (KEY_GLASS_DESIGN.equals(key)) {
            if (v) {
                // The user turned it on by hand: that beats safe mode.
                glassSuppressedThisLaunch = false;
                try {
                    p.edit().putBoolean(KEY_GLASS_NOTICE, false).apply();
                } catch (Throwable ignored) {
                }
            }
            applyGlassDesign(v);
        }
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
        return wasAutoSaved(UserConfig.selectedAccount, dialogId, messageId);
    }

    public static boolean wasAutoSaved(int account, long dialogId, int messageId) {
        SharedPreferences p = prefs();
        if (p == null) return false;
        ensureDialogKeysMigrated(p);
        return p.getBoolean("autosaved:" + account + ":" + messageId + ":" + dialogId, false)
                || p.getBoolean("autosaved:" + messageId + ":" + dialogId, false);
    }

    public static void markAutoSaved(long dialogId, int messageId) {
        markAutoSaved(UserConfig.selectedAccount, dialogId, messageId);
    }

    public static void markAutoSaved(int account, long dialogId, int messageId) {
        SharedPreferences p = prefs();
        if (p == null) return;
        ensureDialogKeysMigrated(p);
        // commit (not apply) so killing the app right after opening cannot lose the flag
        p.edit().putBoolean("autosaved:" + account + ":" + messageId + ":" + dialogId, true)
                .remove("autosaved:" + messageId + ":" + dialogId).commit();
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
    public static boolean forwardNoAuthor() { return getBool(KEY_FORWARD_NO_AUTHOR); }
    public static boolean hideSenderName() { return getBool(KEY_HIDE_SENDER_NAME); }
    public static boolean hideMessagePreview() { return getBool(KEY_HIDE_MESSAGE_PREVIEW); }
    public static boolean hideAvatarsInList() { return getBool(KEY_HIDE_AVATARS_IN_LIST); }
    public static boolean hidePremiumStar() { return getBool(KEY_HIDE_PREMIUM_STAR); }
    public static boolean glassDesign() { return getBool(KEY_GLASS_DESIGN); }
    public static boolean hideTimeInList() { return getBool(KEY_HIDE_TIME_IN_LIST); }
    public static boolean hideMuteIconInList() { return getBool(KEY_HIDE_MUTE_ICON_IN_LIST); }
    public static boolean hideVerifiedInList() { return getBool(KEY_HIDE_VERIFIED_IN_LIST); }
    public static boolean hideReactionsInChat() { return getBool(KEY_HIDE_REACTIONS_IN_CHAT); }
    public static boolean hideCommentsButton() { return getBool(KEY_HIDE_COMMENTS_BUTTON); }
    public static boolean hideMentionBadgeInList() { return getBool(KEY_HIDE_MENTION_BADGE_IN_LIST); }
    public static boolean hidePinnedBar() { return getBool(KEY_HIDE_PINNED_BAR); }
    public static boolean hidePinIconInList() { return getBool(KEY_HIDE_PIN_ICON_IN_LIST); }
    public static boolean hideTimeInChat() { return getBool(KEY_HIDE_TIME_IN_CHAT); }
    public static boolean hideDraftInList() { return getBool(KEY_HIDE_DRAFT_IN_LIST); }
    public static boolean hideEmojiStatusInList() { return getBool(KEY_HIDE_EMOJI_STATUS_IN_LIST); }
    public static boolean hideChatHeaderStatus() { return getBool(KEY_HIDE_CHAT_HEADER_STATUS); }
    public static boolean hideEditedLabel() { return getBool(KEY_HIDE_EDITED_LABEL); }
    public static boolean hideViaBotLabel() { return getBool(KEY_HIDE_VIA_BOT_LABEL); }
    public static boolean hideReactionBadgeInList() { return getBool(KEY_HIDE_REACTION_BADGE_IN_LIST); }
    public static boolean hideAdminTag() { return getBool(KEY_HIDE_ADMIN_TAG); }
    public static boolean hidePostAuthor() { return getBool(KEY_HIDE_POST_AUTHOR); }
    public static boolean hidePollVotesBadgeInList() { return getBool(KEY_HIDE_POLL_VOTES_BADGE_IN_LIST); }
    public static boolean hideBotVerifiedInList() { return getBool(KEY_HIDE_BOT_VERIFIED_IN_LIST); }
    public static boolean hideSecretLockInList() { return getBool(KEY_HIDE_SECRET_LOCK_IN_LIST); }
    public static boolean hideForwardIconInList() { return getBool(KEY_HIDE_FORWARD_ICON_IN_LIST); }
    public static boolean hideGiftIconInList() { return getBool(KEY_HIDE_GIFT_ICON_IN_LIST); }

    /**
     * Liquid-glass design: drives Telegram's own glass engine (real blur
     * behind the chat bars, message input, menus and dialogs where the
     * upstream blurred-background providers are used), plus MeowGram's
     * stronger tint/rim in BlurredBackgroundDrawable so the difference is
     * actually visible (upstream alone looked identical, 7445-7447).
     * Turning it on also enables chat blur, which the glass needs;
     * turning it off removes only the glass flag and leaves the user's
     * blur choice alone.
     */
    public static void applyGlassDesign(boolean on) {
        try {
            if (on) {
                LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS | LiteMode.FLAG_CHAT_BLUR, true);
            } else {
                LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, false);
            }
            org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
        } catch (Throwable ignored) {
        }
    }

    /** Automatic update check, on by default (user asked for it). */
    public static boolean updateAutoCheck() {
        try {
            SharedPreferences p = prefs();
            return p == null || p.getBoolean(KEY_UPDATE_AUTO_CHECK, true);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 0 = every launch, 1 = daily, 2 = weekly. */
    public static int updateFreq() {
        try {
            SharedPreferences p = prefs();
            int v = p == null ? 1 : p.getInt(KEY_UPDATE_FREQ, 1);
            return v < 0 || v > 2 ? 1 : v;
        } catch (Throwable ignored) {
            return 1;
        }
    }

    public static void setUpdateFreq(int v) {
        SharedPreferences p = prefs();
        if (p != null) p.edit().putInt(KEY_UPDATE_FREQ, v < 0 || v > 2 ? 1 : v).apply();
    }

    public static long lastUpdateCheck() {
        try {
            SharedPreferences p = prefs();
            return p == null ? 0 : p.getLong(KEY_UPDATE_LAST_CHECK, 0);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static void setLastUpdateCheck(long when) {
        SharedPreferences p = prefs();
        if (p != null) p.edit().putLong(KEY_UPDATE_LAST_CHECK, when).apply();
    }

    public static int lastNotifiedUpdate() {
        try {
            SharedPreferences p = prefs();
            return p == null ? 0 : p.getInt(KEY_UPDATE_LAST_NOTIFIED, 0);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static void setLastNotifiedUpdate(int code) {
        SharedPreferences p = prefs();
        if (p != null) p.edit().putInt(KEY_UPDATE_LAST_NOTIFIED, code).apply();
    }

    /** Global default auto-reaction delay in seconds, 0..60, default 3. */
    public static int autoReactDelaySec() {
        try {
            SharedPreferences p = prefs();
            int v = p == null ? 3 : p.getInt(KEY_AUTO_REACT_DELAY_SEC, 3);
            return Math.max(0, Math.min(60, v));
        } catch (Throwable ignored) {
            return 3;
        }
    }

    public static void setAutoReactDelaySec(int v) {
        SharedPreferences p = prefs();
        if (p != null) p.edit().putInt(KEY_AUTO_REACT_DELAY_SEC, Math.max(0, Math.min(60, v))).apply();
    }

    /** Per-chat delay override in seconds, or -1 to use the global default. */
    public static int autoReactDelayOverride(int account, long dialogId) {
        SharedPreferences p = prefs();
        if (p == null) return -1;
        ensureDialogKeysMigrated(p);
        String key = dialogKey("autoreact_delay:", account, dialogId);
        if (!p.contains(key)) return -1;
        int v = p.getInt(key, -1);
        return v < 0 ? -1 : Math.min(60, v);
    }

    public static void setAutoReactDelayOverride(int account, long dialogId, int v) {
        SharedPreferences p = prefs();
        if (p == null) return;
        ensureDialogKeysMigrated(p);
        SharedPreferences.Editor editor = p.edit();
        if (v < 0) editor.remove(dialogKey("autoreact_delay:", account, dialogId));
        else editor.putInt(dialogKey("autoreact_delay:", account, dialogId), Math.min(60, v));
        editor.apply();
    }

    public static int effectiveAutoReactDelaySec(int account, long dialogId) {
        int override = autoReactDelayOverride(account, dialogId);
        return override >= 0 ? override : autoReactDelaySec();
    }

    /** Anti-delete / edit-history master switch. Defaults ON (unlike the rest). */
    public static boolean antiDelete() {
        try {
            SharedPreferences p = prefs();
            return p == null || p.getBoolean(KEY_ANTI_DELETE, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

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

    /** Human-readable name of the chosen SAF save folder, or "" for the default. */
    public static String saveFolderDisplayName() {
        String uri = saveFolderUri();
        if (uri.isEmpty()) return "";
        try {
            String segment = Uri.parse(uri).getLastPathSegment();
            if (segment == null || segment.isEmpty()) return "";
            // SAF tree ids look like "primary:Download/MeowGram" or "1234-5678:DCIM"
            int colon = segment.indexOf(':');
            if (colon >= 0) segment = segment.substring(colon + 1);
            int slash = segment.lastIndexOf('/');
            if (slash >= 0 && slash + 1 < segment.length()) segment = segment.substring(slash + 1);
            return segment.trim();
        } catch (Exception e) {
            return "";
        }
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

    // ---- per-dialog flags (account-scoped keys, legacy keys migrated) ----
    //
    // Keys look like "ghost:<account>:<dialogId>". The no-account overloads
    // use the currently selected account; callers that run for a specific
    // account (notifications, background controllers) should use the
    // account overloads so the same dialogId in two accounts never collides.

    private static String dialogKey(String prefix, int account, long dialogId) {
        return prefix + account + ":" + dialogId;
    }

    /**
     * One-time migration of pre-account keys ("ghost:<dialogId>") to the
     * account selected at first run after the update. Until an account is
     * activated the legacy keys are left in place and still read as fallback.
     */
    private static void ensureDialogKeysMigrated(SharedPreferences p) {
        if (dialogKeysMigrationChecked || p == null) return;
        synchronized (MeowSettings.class) {
            if (dialogKeysMigrationChecked) return;
            try {
                if (p.getBoolean(KEY_DIALOG_KEYS_MIGRATED, false)) {
                    dialogKeysMigrationChecked = true;
                    return;
                }
                int account = UserConfig.selectedAccount;
                if (!UserConfig.getInstance(account).isClientActivated()) {
                    return; // retry later, once we know whose keys these are
                }
                SharedPreferences.Editor editor = p.edit();
                for (Map.Entry<String, ?> entry : p.getAll().entrySet()) {
                    String key = entry.getKey();
                    String scoped = scopedLegacyKey(key, account);
                    if (scoped != null && !p.contains(scoped)) {
                        Object value = entry.getValue();
                        if (value instanceof Boolean) editor.putBoolean(scoped, (Boolean) value);
                        else if (value instanceof String) editor.putString(scoped, (String) value);
                    }
                    if (scoped != null) editor.remove(key);
                }
                editor.putBoolean(KEY_DIALOG_KEYS_MIGRATED, true).apply();
                dialogKeysMigrationChecked = true;
            } catch (Exception ignore) {
                // legacy fallback reads keep working; migration retries next call
            }
        }
    }

    /** Scoped form of a legacy per-dialog key, or null if not a legacy key. */
    private static String scopedLegacyKey(String key, int account) {
        String[] prefixes = {"ghost:", "typing_hidden:", "locked:", "alias:", "autoreact_bg:", "autoreact:"};
        for (String prefix : prefixes) {
            if (key.startsWith(prefix)) {
                String rest = key.substring(prefix.length());
                if (isLong(rest)) return prefix + account + ":" + rest;
                return null; // already scoped (contains another ':') or unrelated
            }
        }
        if (key.startsWith("autosaved:")) {
            String rest = key.substring("autosaved:".length());
            int colon = rest.indexOf(':');
            if (colon > 0 && isLong(rest.substring(0, colon)) && isLong(rest.substring(colon + 1))) {
                return "autosaved:" + account + ":" + rest;
            }
        }
        return null;
    }

    private static boolean isLong(String value) {
        if (value == null || value.isEmpty()) return false;
        try {
            Long.parseLong(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean getDialogBool(String prefix, int account, long dialogId) {
        try {
            SharedPreferences p = prefs();
            if (p == null) return false;
            ensureDialogKeysMigrated(p);
            return p.getBoolean(dialogKey(prefix, account, dialogId), false)
                    || p.getBoolean(prefix + dialogId, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void setDialogBool(String prefix, int account, long dialogId, boolean v) {
        SharedPreferences p = prefs();
        if (p == null) return;
        ensureDialogKeysMigrated(p);
        SharedPreferences.Editor editor = p.edit().remove(prefix + dialogId);
        if (v) editor.putBoolean(dialogKey(prefix, account, dialogId), true);
        else editor.remove(dialogKey(prefix, account, dialogId));
        editor.apply();
    }

    /** How many dialogs of this account have the given boolean flag on. */
    public static int countDialogFlag(String prefix, int account) {
        SharedPreferences p = prefs();
        if (p == null) return 0;
        ensureDialogKeysMigrated(p);
        String scopedPrefix = prefix + account + ":";
        int count = 0;
        for (Map.Entry<String, ?> entry : p.getAll().entrySet()) {
            String key = entry.getKey();
            if (key.startsWith(scopedPrefix) && Boolean.TRUE.equals(entry.getValue())) count++;
            else if (key.startsWith(prefix) && isLong(key.substring(prefix.length()))
                    && Boolean.TRUE.equals(entry.getValue())) count++; // not yet migrated
        }
        return count;
    }

    public static boolean isGhostDialog(long dialogId) {
        return isGhostDialog(UserConfig.selectedAccount, dialogId);
    }

    public static boolean isGhostDialog(int account, long dialogId) {
        return getDialogBool("ghost:", account, dialogId);
    }

    public static void setGhostDialog(long dialogId, boolean v) {
        setGhostDialog(UserConfig.selectedAccount, dialogId, v);
    }

    public static void setGhostDialog(int account, long dialogId, boolean v) {
        setDialogBool("ghost:", account, dialogId, v);
    }

    public static boolean isTypingHiddenDialog(long dialogId) {
        return isTypingHiddenDialog(UserConfig.selectedAccount, dialogId);
    }

    public static boolean isTypingHiddenDialog(int account, long dialogId) {
        return getDialogBool("typing_hidden:", account, dialogId);
    }

    public static void setTypingHiddenDialog(long dialogId, boolean v) {
        setTypingHiddenDialog(UserConfig.selectedAccount, dialogId, v);
    }

    public static void setTypingHiddenDialog(int account, long dialogId, boolean v) {
        setDialogBool("typing_hidden:", account, dialogId, v);
    }

    /** Auto-reaction config for a dialog: ""=off, "all"=random from all, else comma-separated emojis. */
    public static String autoReact(long dialogId) {
        return autoReact(UserConfig.selectedAccount, dialogId);
    }

    public static String autoReact(int account, long dialogId) {
        SharedPreferences p = prefs();
        if (p == null) return "";
        ensureDialogKeysMigrated(p);
        String v = p.getString(dialogKey("autoreact:", account, dialogId), null);
        if (v == null) v = p.getString("autoreact:" + dialogId, "");
        return v == null ? "" : v;
    }

    /** Auto-reaction also in background (chat not open). Default ON (user-chosen in 7441). */
    public static boolean autoReactBackground(long dialogId) {
        return autoReactBackground(UserConfig.selectedAccount, dialogId);
    }

    public static boolean autoReactBackground(int account, long dialogId) {
        SharedPreferences p = prefs();
        if (p == null) return true;
        ensureDialogKeysMigrated(p);
        String key = dialogKey("autoreact_bg:", account, dialogId);
        if (p.contains(key)) return p.getBoolean(key, true);
        return p.getBoolean("autoreact_bg:" + dialogId, true);
    }

    public static void setAutoReactBackground(long dialogId, boolean v) {
        setAutoReactBackground(UserConfig.selectedAccount, dialogId, v);
    }

    public static void setAutoReactBackground(int account, long dialogId, boolean v) {
        SharedPreferences p = prefs();
        if (p == null) return;
        ensureDialogKeysMigrated(p);
        p.edit().putBoolean(dialogKey("autoreact_bg:", account, dialogId), v)
                .remove("autoreact_bg:" + dialogId).apply();
    }

    public static void setAutoReact(long dialogId, String v) {
        setAutoReact(UserConfig.selectedAccount, dialogId, v);
    }

    public static void setAutoReact(int account, long dialogId, String v) {
        SharedPreferences p = prefs();
        if (p == null) return;
        ensureDialogKeysMigrated(p);
        SharedPreferences.Editor editor = p.edit().remove("autoreact:" + dialogId);
        if (v == null || v.isEmpty()) editor.remove(dialogKey("autoreact:", account, dialogId));
        else editor.putString(dialogKey("autoreact:", account, dialogId), v);
        editor.apply();
    }

    public static boolean isLockedDialog(long dialogId) {
        return isLockedDialog(UserConfig.selectedAccount, dialogId);
    }

    public static boolean isLockedDialog(int account, long dialogId) {
        return getDialogBool("locked:", account, dialogId);
    }

    public static void setLockedDialog(long dialogId, boolean v) {
        setLockedDialog(UserConfig.selectedAccount, dialogId, v);
    }

    public static void setLockedDialog(int account, long dialogId, boolean v) {
        setDialogBool("locked:", account, dialogId, v);
    }

    // ---- local aliases ----

    /** Local alias for a dialog, or "" when none is set. */
    public static String alias(long dialogId) {
        return alias(UserConfig.selectedAccount, dialogId);
    }

    public static String alias(int account, long dialogId) {
        SharedPreferences p = prefs();
        if (p == null) return "";
        ensureDialogKeysMigrated(p);
        String value = p.getString(dialogKey("alias:", account, dialogId), null);
        if (value == null) value = p.getString("alias:" + dialogId, "");
        return value == null ? "" : value;
    }

    /** Set a local alias; an empty (or null) value deletes it. */
    public static void setAlias(long dialogId, String alias) {
        setAlias(UserConfig.selectedAccount, dialogId, alias);
    }

    public static void setAlias(int account, long dialogId, String alias) {
        SharedPreferences p = prefs();
        if (p == null) return;
        ensureDialogKeysMigrated(p);
        String value = alias == null ? "" : alias.trim();
        SharedPreferences.Editor editor = p.edit().remove("alias:" + dialogId);
        if (value.isEmpty()) editor.remove(dialogKey("alias:", account, dialogId));
        else editor.putString(dialogKey("alias:", account, dialogId), value);
        editor.apply();
    }

    /** How many dialogs of this account have a local alias. */
    public static int countAliases(int account) {
        SharedPreferences p = prefs();
        if (p == null) return 0;
        ensureDialogKeysMigrated(p);
        String scopedPrefix = "alias:" + account + ":";
        int count = 0;
        for (Map.Entry<String, ?> entry : p.getAll().entrySet()) {
            String key = entry.getKey();
            boolean scoped = key.startsWith(scopedPrefix);
            boolean legacy = !scoped && key.startsWith("alias:") && isLong(key.substring(6));
            if ((scoped || legacy) && entry.getValue() instanceof String
                    && !((String) entry.getValue()).isEmpty()) count++;
        }
        return count;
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

    // ---- emergency code (PBKDF2-HmacSHA256 + random salt, never the code) ----

    private static byte[] pbkdf2(String code, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(code.toCharArray(), salt, iterations, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean storeEmergencyCodePbkdf2(SharedPreferences p, String code) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] hash = pbkdf2(code, salt, EMERGENCY_PBKDF2_ITERATIONS);
        if (hash == null) return false;
        String stored = EMERGENCY_PBKDF2_ITERATIONS + ":"
                + Base64.encodeToString(salt, Base64.NO_WRAP) + ":"
                + Base64.encodeToString(hash, Base64.NO_WRAP);
        p.edit().putString(KEY_EMERGENCY_CODE_PBKDF2, stored)
                .remove(KEY_EMERGENCY_CODE_HASH).apply();
        return true;
    }

    /**
     * Store a new emergency code (trimmed, at least
     * {@link #EMERGENCY_CODE_MIN_LENGTH} characters). Returns false and
     * changes nothing when the code is too short. Use
     * {@link #clearEmergencyCode()} to delete it.
     */
    public static boolean setEmergencyCode(String code) {
        SharedPreferences p = prefs();
        if (p == null) return false;
        String trimmed = code == null ? "" : code.trim();
        if (trimmed.length() < EMERGENCY_CODE_MIN_LENGTH) return false;
        return storeEmergencyCodePbkdf2(p, trimmed);
    }

    public static void clearEmergencyCode() {
        SharedPreferences p = prefs();
        if (p == null) return;
        p.edit().remove(KEY_EMERGENCY_CODE_PBKDF2).remove(KEY_EMERGENCY_CODE_HASH).apply();
    }

    public static boolean hasEmergencyCode() {
        SharedPreferences p = prefs();
        if (p == null) return false;
        String v = p.getString(KEY_EMERGENCY_CODE_PBKDF2, null);
        if (v != null && !v.isEmpty()) return true;
        String legacy = p.getString(KEY_EMERGENCY_CODE_HASH, null);
        return legacy != null && !legacy.isEmpty();
    }

    /** True when the stored code still uses the old unsalted SHA-256 format. */
    public static boolean hasLegacyEmergencyCode() {
        SharedPreferences p = prefs();
        if (p == null) return false;
        String v = p.getString(KEY_EMERGENCY_CODE_PBKDF2, null);
        if (v != null && !v.isEmpty()) return false;
        String legacy = p.getString(KEY_EMERGENCY_CODE_HASH, null);
        return legacy != null && !legacy.isEmpty();
    }

    public static boolean checkEmergencyCode(String code) {
        SharedPreferences p = prefs();
        if (p == null || code == null) return false;
        String trimmed = code.trim();
        if (trimmed.isEmpty()) return false;
        String stored = p.getString(KEY_EMERGENCY_CODE_PBKDF2, null);
        if (stored != null && !stored.isEmpty()) {
            try {
                String[] parts = stored.split(":");
                if (parts.length != 3) return false;
                int iterations = Integer.parseInt(parts[0]);
                byte[] salt = Base64.decode(parts[1], Base64.NO_WRAP);
                byte[] expected = Base64.decode(parts[2], Base64.NO_WRAP);
                byte[] actual = pbkdf2(trimmed, salt, iterations);
                return actual != null && MessageDigest.isEqual(expected, actual);
            } catch (Exception e) {
                return false;
            }
        }
        // Legacy unsalted SHA-256: verify once, then upgrade in place.
        String legacy = p.getString(KEY_EMERGENCY_CODE_HASH, null);
        if (legacy == null || legacy.isEmpty()) return false;
        String hash = sha256Hex(trimmed);
        boolean ok = hash != null && MessageDigest.isEqual(
                legacy.getBytes(StandardCharsets.UTF_8),
                hash.getBytes(StandardCharsets.UTF_8));
        if (ok) storeEmergencyCodePbkdf2(p, trimmed);
        return ok;
    }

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

    // ---- quick message templates (7459) ----

    private static final String KEY_QUICK_SNIPPETS = "quick_snippets";
    public static final int MAX_SNIPPETS = 50;
    public static final int MAX_SNIPPET_LENGTH = 4096;

    /** Saved quick templates, in the order they were added. */
    public static ArrayList<String> snippets() {
        ArrayList<String> result = new ArrayList<>();
        try {
            SharedPreferences p = prefs();
            if (p == null) return result;
            String raw = p.getString(KEY_QUICK_SNIPPETS, null);
            if (raw == null || raw.isEmpty()) return result;
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length() && result.size() < MAX_SNIPPETS; i++) {
                String value = array.optString(i, "").trim();
                if (!value.isEmpty()) result.add(value);
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    /** Adds a template. Returns false when empty, too long, duplicate or full. */
    public static boolean addSnippet(String text) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty() || value.length() > MAX_SNIPPET_LENGTH) return false;
        ArrayList<String> list = snippets();
        if (list.size() >= MAX_SNIPPETS || list.contains(value)) return false;
        list.add(value);
        return saveSnippets(list);
    }

    public static boolean removeSnippet(int index) {
        ArrayList<String> list = snippets();
        if (index < 0 || index >= list.size()) return false;
        list.remove(index);
        return saveSnippets(list);
    }

    private static boolean saveSnippets(ArrayList<String> list) {
        SharedPreferences p = prefs();
        if (p == null) return false;
        JSONArray array = new JSONArray();
        for (String value : list) array.put(value);
        p.edit().putString(KEY_QUICK_SNIPPETS, array.toString()).apply();
        return true;
    }

    // ---- settings backup / restore (7459) ----
    //
    // The backup is plain JSON the user copies wherever they like. Secrets
    // and device-local state never leave the device: the emergency code
    // (even hashed), startup-crash markers, the save-folder URI (a device
    // permission, meaningless elsewhere) and update-check timestamps are
    // excluded both on export and on import.

    private static boolean isBackupExcludedKey(String key) {
        return key == null
                || key.startsWith("emergency")
                || key.startsWith("startup_")
                || key.equals(KEY_GLASS_NOTICE)
                || key.equals(KEY_UPDATE_LAST_CHECK)
                || key.equals(KEY_UPDATE_LAST_NOTIFIED)
                || key.equals(KEY_SAVE_FOLDER_URI)
                || key.equals(KEY_LAST_SAVE_AS_URI)
                || key.equals(KEY_DIALOG_KEYS_MIGRATED);
    }

    /** JSON backup of all MeowGram settings, or "" when unavailable. */
    public static String exportSettingsJson() {
        try {
            SharedPreferences p = prefs();
            if (p == null) return "";
            JSONObject values = new JSONObject();
            for (Map.Entry<String, ?> entry : p.getAll().entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (isBackupExcludedKey(key) || value == null) continue;
                if (value instanceof Boolean || value instanceof Integer
                        || value instanceof Long || value instanceof Float
                        || value instanceof String) {
                    values.put(key, value);
                }
            }
            JSONObject root = new JSONObject();
            root.put("meowgram_settings", 1);
            root.put("values", values);
            return root.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static JSONObject parseBackup(String json) {
        try {
            if (json == null || json.trim().isEmpty() || json.length() > 200_000) return null;
            JSONObject root = new JSONObject(json.trim());
            if (root.optInt("meowgram_settings", 0) != 1) return null;
            JSONObject values = root.optJSONObject("values");
            return values != null && values.length() <= 1000 ? values : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** How many settings a backup text would restore, or -1 when invalid. */
    public static int countImportableSettings(String json) {
        JSONObject values = parseBackup(json);
        if (values == null) return -1;
        int count = 0;
        Iterator<String> keys = values.keys();
        while (keys.hasNext()) {
            if (!isBackupExcludedKey(keys.next())) count++;
        }
        return count;
    }

    /** Applies a backup produced by {@link #exportSettingsJson()}. */
    public static int importSettingsJson(String json) {
        JSONObject values = parseBackup(json);
        SharedPreferences p = prefs();
        if (values == null || p == null) return -1;
        try {
            SharedPreferences.Editor editor = p.edit();
            int count = 0;
            Iterator<String> keys = values.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (isBackupExcludedKey(key)) continue;
                Object value = values.opt(key);
                if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
                else if (value instanceof Integer) editor.putInt(key, (Integer) value);
                else if (value instanceof Long) editor.putLong(key, (Long) value);
                else if (value instanceof Double) editor.putFloat(key, ((Double) value).floatValue());
                else if (value instanceof String) editor.putString(key, (String) value);
                else continue;
                count++;
            }
            editor.apply();
            // A restored glass preference must take effect immediately.
            applyGlassDesign(glassDesign());
            return count;
        } catch (Throwable ignored) {
            return -1;
        }
    }
}
