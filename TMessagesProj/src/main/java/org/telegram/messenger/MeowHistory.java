package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Map;

/**
 * Anti-delete / edit-history store for this fork.
 *
 * Server-side deletions and previous versions of edited messages are kept in
 * local SharedPreferences (per account), so the marks survive restarts.
 * The UI marks deleted/edited messages with icons (ChatMessageCell), not
 * with text inside the message; {@link #apply(int, TLRPC.Message)} only
 * strips annotations written by older versions. The original server text
 * is never modified on the server and local deletion by the user is untouched.
 */
public class MeowHistory {

    private static final String DELETED_MARKER = "\n\n🗑 הודעה זו נמחקה";
    private static final String HISTORY_MARKER = "\n\n✏️ גרסאות קודמות:";
    /** Legacy placeholder written instead of the old text (pre-7449); never a real version. */
    public static final String MEDIA_PLACEHOLDER = "[המדיה או הקישורים בהודעה הוחלפו]";
    private static final int MAX_VERSIONS = 20;

    private static SharedPreferences cachedPrefs;
    private static int cachedPrefsAccount = -1;
    private static long lastPruneTime;

    /**
     * Anti-delete / anti-edit master switch (P15). Defaults ON to preserve
     * existing behaviour; the settings UI should bind a toggle to the
     * "anti_delete" key in meow_settings (true = keep deleted/edited).
     */
    public static boolean enabled() {
        return MeowSettings.antiDelete();
    }

    /** Delete all recorded deletions/edit history for an account (P15/P31). */
    public static void clear(int account) {
        SharedPreferences p = prefs(account);
        if (p != null) {
            p.edit().clear().apply();
        }
    }

    private static synchronized SharedPreferences prefs(int account) {
        if (cachedPrefs != null && cachedPrefsAccount == account) {
            return cachedPrefs;
        }
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return null;
        }
        cachedPrefs = context.getSharedPreferences("meow_history_" + account, Context.MODE_PRIVATE);
        cachedPrefsAccount = account;
        return cachedPrefs;
    }

    private static String deletedKey(long dialogId, int mid) {
        return "d:" + dialogId + ":" + mid;
    }

    private static String historyKey(long dialogId, int mid) {
        return "e:" + dialogId + ":" + mid;
    }

    /**
     * Remove our annotation (history + deleted marker) from a text.
     * MeowGram P32: the deleted marker is only stripped as a suffix, so a
     * user message merely containing that phrase is not truncated.
     */
    public static String strip(String text) {
        if (text == null) {
            return "";
        }
        String result = text;
        String trimmed = result.trim();
        if (trimmed.endsWith(DELETED_MARKER.trim())) {
            int i = result.lastIndexOf(DELETED_MARKER);
            if (i >= 0) {
                result = result.substring(0, i);
            }
        }
        int i = result.indexOf(HISTORY_MARKER);
        if (i >= 0) {
            result = result.substring(0, i);
        }
        return result;
    }

    /** Bound the store size; runs at most once a day per process (P31). */
    private static void pruneIfNeeded(SharedPreferences p) {
        long now = System.currentTimeMillis();
        synchronized (MeowHistory.class) {
            if (now - lastPruneTime < 24L * 60 * 60 * 1000) {
                return;
            }
            lastPruneTime = now;
        }
        try {
            Map<String, ?> all = p.getAll();
            if (all.size() <= 10000) {
                return;
            }
            ArrayList<Map.Entry<String, ?>> deleted = new ArrayList<>();
            for (Map.Entry<String, ?> entry : all.entrySet()) {
                if (entry.getKey().startsWith("d:") && entry.getValue() instanceof Long) {
                    deleted.add(entry);
                }
            }
            deleted.sort((a, b) -> Long.compare((Long) a.getValue(), (Long) b.getValue()));
            SharedPreferences.Editor editor = p.edit();
            int excess = all.size() - 8000;
            for (int i = 0; i < deleted.size() && excess > 0; i++, excess--) {
                editor.remove(deleted.get(i).getKey());
            }
            if (excess > 0) {
                for (String key : all.keySet()) {
                    if (excess <= 0) break;
                    if (key.startsWith("e:")) {
                        editor.remove(key);
                        excess--;
                    }
                }
            }
            editor.apply();
        } catch (Exception ignore) {
        }
    }

    public static void recordDeleted(int account, long dialogId, int mid) {
        // MeowGram P14: never record under dialog 0; that key matched every
        // chat. Negative mids are secret-chat local ids and are valid here.
        if (dialogId == 0 || mid == 0 || !enabled()) {
            return;
        }
        SharedPreferences p = prefs(account);
        if (p == null) {
            return;
        }
        pruneIfNeeded(p);
        p.edit().putLong(deletedKey(dialogId, mid), System.currentTimeMillis()).apply();
    }

    public static boolean isDeleted(int account, long dialogId, int mid) {
        if (dialogId == 0 || mid == 0) {
            return false;
        }
        SharedPreferences p = prefs(account);
        return p != null && p.contains(deletedKey(dialogId, mid));
    }

    /** True if previous versions of this message were recorded. Cheap: key lookup only. */
    public static boolean hasHistory(int account, long dialogId, int mid) {
        if (dialogId == 0 || mid == 0) {
            return false;
        }
        SharedPreferences p = prefs(account);
        return p != null && p.contains(historyKey(dialogId, mid));
    }

    private static String pruneCacheKey;
    private static boolean pruneCacheResult;

    /**
     * True if this message has real previous versions, cleaning up fake
     * records written by older builds (a "previous version" identical to the
     * current text, or consecutive duplicates). If nothing real remains the
     * record is removed, so no pencil is shown for an edit that never was.
     */
    public static synchronized boolean hasRealHistory(int account, long dialogId, int mid, String currentText) {
        try {
            return hasRealHistoryInternal(account, dialogId, mid, currentText);
        } catch (Throwable ignored) {
            return false; // corrupted local history must never crash chat opening
        }
    }

    private static boolean hasRealHistoryInternal(int account, long dialogId, int mid, String currentText) {
        if (dialogId == 0 || mid == 0) {
            return false;
        }
        String current = strip(currentText).trim();
        String cacheKey = account + ":" + dialogId + ":" + mid + ":" + current.hashCode();
        if (cacheKey.equals(pruneCacheKey)) {
            return pruneCacheResult;
        }
        boolean result = false;
        SharedPreferences p = prefs(account);
        if (p != null && p.contains(historyKey(dialogId, mid))) {
            ArrayList<String> history = readHistory(p, dialogId, mid);
            ArrayList<String> cleaned = new ArrayList<>();
            for (String version : history) {
                String v = strip(version).trim();
                if (v.isEmpty() || v.equals(current)) {
                    continue;
                }
                if (!cleaned.isEmpty() && cleaned.get(cleaned.size() - 1).trim().equals(v)) {
                    continue;
                }
                cleaned.add(version);
            }
            if (cleaned.isEmpty()) {
                p.edit().remove(historyKey(dialogId, mid)).apply();
            } else {
                if (cleaned.size() != history.size()) {
                    JSONArray array = new JSONArray();
                    for (String version : cleaned) {
                        array.put(version);
                    }
                    p.edit().putString(historyKey(dialogId, mid), array.toString()).apply();
                }
                result = true;
            }
        }
        pruneCacheKey = cacheKey;
        pruneCacheResult = result;
        return result;
    }

    /** Previous versions of this message, oldest first. Empty if none. */
    public static ArrayList<String> history(int account, long dialogId, int mid) {
        SharedPreferences p = prefs(account);
        if (p == null || mid == 0) {
            return new ArrayList<>();
        }
        return readHistory(p, dialogId, mid);
    }

    private static ArrayList<String> readHistory(SharedPreferences p, long dialogId, int mid) {
        ArrayList<String> result = new ArrayList<>();
        String raw = p.getString(historyKey(dialogId, mid), null);
        if (raw == null) {
            return result;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                String version = array.optString(i);
                // Drop legacy placeholder-only entries: the old text was never
                // stored for them, so they are not a previous version.
                if (!MEDIA_PLACEHOLDER.equals(version.trim())) {
                    result.add(version);
                }
            }
        } catch (Exception ignore) {
        }
        return result;
    }

    /** Save the previous version of a message that was just edited. */
    public static void recordEdit(int account, long dialogId, int mid, String oldText, String newText) {
        if (dialogId == 0 || mid == 0 || !enabled()) {
            return;
        }
        SharedPreferences p = prefs(account);
        if (p == null) {
            return;
        }
        pruneIfNeeded(p);
        String oldClean = strip(oldText);
        String newClean = strip(newText);
        if (oldClean.trim().equals(newClean.trim())) {
            return;
        }
        if (oldClean.trim().isEmpty()) {
            // Caption/text was added to a message that had none.
            appendVersion(p, dialogId, mid, "[הודעה בלי טקסט]");
            return;
        }
        appendVersion(p, dialogId, mid, oldClean);
    }

    /** Record a previous version unconditionally (media/entities edits, P32). */
    public static void recordVersion(int account, long dialogId, int mid, String versionText) {
        if (dialogId == 0 || mid == 0 || !enabled() || versionText == null || versionText.isEmpty()) {
            return;
        }
        SharedPreferences p = prefs(account);
        if (p == null) {
            return;
        }
        pruneIfNeeded(p);
        appendVersion(p, dialogId, mid, strip(versionText));
    }

    private static void appendVersion(SharedPreferences p, long dialogId, int mid, String oldClean) {
        ArrayList<String> history = readHistory(p, dialogId, mid);
        if (!history.isEmpty() && history.get(history.size() - 1).equals(oldClean)) {
            return;
        }
        history.add(oldClean);
        while (history.size() > MAX_VERSIONS) {
            history.remove(0);
        }
        JSONArray array = new JSONArray();
        for (String version : history) {
            array.put(version);
        }
        p.edit().putString(historyKey(dialogId, mid), array.toString()).apply();
    }

    /**
     * Strip annotations written by older versions (deleted marker / previous
     * versions appended to the text) from the message about to be displayed.
     * Deleted/edited state is now shown by ChatMessageCell icons + alpha,
     * using {@link #isDeleted} / {@link #hasHistory} / {@link #history}.
     */
    public static void apply(int account, TLRPC.Message message) {
        if (message == null || message.message == null) {
            return;
        }
        String clean = strip(message.message);
        if (!clean.equals(message.message)) {
            message.message = clean;
        }
    }
}
