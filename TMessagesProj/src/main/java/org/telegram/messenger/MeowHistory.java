package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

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

    private static final String[] FAKE_VERSION_NOTES = {
            MEDIA_PLACEHOLDER,
            "[המדיה בהודעה הוחלפה]",
            "[המדיה או העיצוב בהודעה שונו]"
    };

    /** Version text with our own media/formatting notes removed. */
    public static String versionText(String version) {
        String v = strip(version).trim();
        for (String note : FAKE_VERSION_NOTES) {
            if (v.equals(note)) {
                return "";
            }
            if (v.endsWith("\n" + note)) {
                v = v.substring(0, v.length() - note.length() - 1).trim();
            }
        }
        return v;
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
                // A version whose real text equals the current text is fake,
                // even if older builds appended a media/formatting note to it
                // (that note alone used to keep the pencil alive).
                String v = versionText(version);
                if (v.isEmpty() || v.equals(current)
                        || (current.isEmpty() && "[הודעה בלי טקסט]".equals(v))) {
                    continue;
                }
                if (!cleaned.isEmpty() && versionText(cleaned.get(cleaned.size() - 1)).equals(v)) {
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
                // Drop note-only entries: the old text was never stored
                // for them, so they are not a previous version.
                if (!versionText(version).isEmpty()) {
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
        if (dialogId == 0 || mid == 0 || !enabled() || versionText(versionText).isEmpty()) {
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

    /** True when the server itself marks this message as edited. */
    public static boolean isServerEdited(TLRPC.Message message) {
        return message != null && !message.edit_hide
                && (message.edit_date != 0
                || (message.flags & TLRPC.MESSAGE_FLAG_EDITED) != 0);
    }

    /**
     * The one edit-history dialog, used by the pencil in the message cell
     * and by the message menu alike, so the design never differs by entry
     * point. A truly edited message whose previous version was never
     * recorded on this device still gets the dialog, saying so honestly.
     */
    public static void showEditHistory(Context context, Theme.ResourcesProvider resourcesProvider,
                                       int account, long dialogId, int mid, String currentText) {
        if (context == null) {
            return;
        }
        ArrayList<String> history = history(account, dialogId, mid);
        StringBuilder sb = new StringBuilder();
        if (history.isEmpty()) {
            sb.append("ההודעה נערכה, אבל הגרסה הקודמת לא נשמרה במכשיר הזה.");
        } else {
            // No timestamps are stored, so label order explicitly: oldest
            // first, then the current text. Hebrew-first labels avoid
            // bidi number jumps.
            for (int i = 0; i < history.size(); i++) {
                if (i > 0) {
                    sb.append("\n\n");
                }
                sb.append("גרסה קודמת ").append(i + 1);
                if (history.size() > 1 && i == 0) {
                    sb.append(" (הישנה ביותר)");
                } else if (i == history.size() - 1) {
                    sb.append(" (האחרונה לפני הנוכחית)");
                }
                sb.append(":\n").append(history.get(i));
            }
        }
        String current = strip(currentText);
        if (!current.trim().isEmpty()) {
            sb.append("\n\nהגרסה הנוכחית:\n").append(current);
        }

        TextView textView = new TextView(context);
        textView.setText(sb.toString());
        textView.setTextSize(15);
        textView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        textView.setTextIsSelectable(true);
        textView.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = AndroidUtilities.dp(24);
        textView.setPadding(pad, AndroidUtilities.dp(8), pad, AndroidUtilities.dp(8));
        ScrollView scrollView = new ScrollView(context);
        scrollView.addView(textView);

        new AlertDialog.Builder(context, resourcesProvider)
                .setTitle("היסטוריית עריכות")
                .setView(scrollView)
                .setPositiveButton("סגור", null)
                .show();
    }

    /** One recorded deletion and/or edit history, for the history center. */
    public static class Entry {
        public long dialogId;
        public int mid;
        public boolean deleted;
        public long deletedAt;
        public ArrayList<String> versions = new ArrayList<>();
    }

    /**
     * Everything recorded for this account, newest deletions first, then
     * edited messages by message id. Capped so a huge store cannot freeze
     * the history center; the cap is far above normal use.
     */
    public static ArrayList<Entry> allEntries(int account) {
        ArrayList<Entry> result = new ArrayList<>();
        try {
            SharedPreferences p = prefs(account);
            if (p == null) return result;
            java.util.HashMap<String, Entry> byKey = new java.util.HashMap<>();
            for (Map.Entry<String, ?> item : p.getAll().entrySet()) {
                String key = item.getKey();
                boolean isDeleted = key.startsWith("d:");
                boolean isEdited = key.startsWith("e:");
                if (!isDeleted && !isEdited) continue;
                String[] parts = key.split(":");
                if (parts.length != 3) continue;
                long dialogId;
                int mid;
                try {
                    dialogId = Long.parseLong(parts[1]);
                    mid = Integer.parseInt(parts[2]);
                } catch (NumberFormatException e) {
                    continue;
                }
                if (dialogId == 0 || mid == 0) continue;
                String mapKey = dialogId + ":" + mid;
                Entry entry = byKey.get(mapKey);
                if (entry == null) {
                    entry = new Entry();
                    entry.dialogId = dialogId;
                    entry.mid = mid;
                    byKey.put(mapKey, entry);
                }
                if (isDeleted) {
                    entry.deleted = true;
                    if (item.getValue() instanceof Long) {
                        entry.deletedAt = (Long) item.getValue();
                    }
                } else {
                    entry.versions = readHistory(p, dialogId, mid);
                }
            }
            for (Entry entry : byKey.values()) {
                if (entry.deleted || !entry.versions.isEmpty()) result.add(entry);
            }
            result.sort((a, b) -> {
                if (a.deletedAt != b.deletedAt) return Long.compare(b.deletedAt, a.deletedAt);
                return Integer.compare(b.mid, a.mid);
            });
            while (result.size() > 1000) result.remove(result.size() - 1);
        } catch (Throwable ignored) {
        }
        return result;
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
