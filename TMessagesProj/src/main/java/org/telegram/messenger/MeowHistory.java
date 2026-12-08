package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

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
    private static final int MAX_VERSIONS = 20;

    private static SharedPreferences cachedPrefs;
    private static int cachedPrefsAccount = -1;

    private static SharedPreferences prefs(int account) {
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

    /** Remove our annotation (history + deleted marker) from a text. */
    public static String strip(String text) {
        if (text == null) {
            return "";
        }
        int cut = text.length();
        int i = text.indexOf(HISTORY_MARKER);
        if (i >= 0) {
            cut = Math.min(cut, i);
        }
        i = text.indexOf(DELETED_MARKER);
        if (i >= 0) {
            cut = Math.min(cut, i);
        }
        return text.substring(0, cut);
    }

    public static void recordDeleted(int account, long dialogId, int mid) {
        SharedPreferences p = prefs(account);
        if (p == null || mid <= 0) {
            return;
        }
        p.edit().putLong(deletedKey(dialogId, mid), System.currentTimeMillis()).apply();
    }

    public static boolean isDeleted(int account, long dialogId, int mid) {
        SharedPreferences p = prefs(account);
        return p != null && (p.contains(deletedKey(dialogId, mid)) || p.contains(deletedKey(0, mid)));
    }

    /** True if previous versions of this message were recorded. Cheap: key lookup only. */
    public static boolean hasHistory(int account, long dialogId, int mid) {
        SharedPreferences p = prefs(account);
        return p != null && mid > 0 && (p.contains(historyKey(dialogId, mid)) || p.contains(historyKey(0, mid)));
    }

    /** Previous versions of this message, oldest first. Empty if none. */
    public static ArrayList<String> history(int account, long dialogId, int mid) {
        SharedPreferences p = prefs(account);
        if (p == null || mid <= 0) {
            return new ArrayList<>();
        }
        return readHistory(p, dialogId, mid);
    }

    private static ArrayList<String> readHistory(SharedPreferences p, long dialogId, int mid) {
        ArrayList<String> result = new ArrayList<>();
        String raw = p.getString(historyKey(dialogId, mid), null);
        if (raw == null && dialogId != 0) {
            raw = p.getString(historyKey(0, mid), null);
        }
        if (raw == null) {
            return result;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                result.add(array.optString(i));
            }
        } catch (Exception ignore) {
        }
        return result;
    }

    /** Save the previous version of a message that was just edited. */
    public static void recordEdit(int account, long dialogId, int mid, String oldText, String newText) {
        SharedPreferences p = prefs(account);
        if (p == null || mid <= 0) {
            return;
        }
        String oldClean = strip(oldText);
        String newClean = strip(newText);
        if (oldClean.isEmpty() || oldClean.equals(newClean)) {
            return;
        }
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
