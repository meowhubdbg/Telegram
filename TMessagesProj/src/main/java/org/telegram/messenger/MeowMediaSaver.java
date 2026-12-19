package org.telegram.messenger;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import org.telegram.messenger.secretmedia.EncryptedFileInputStream;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;

/**
 * MeowGram: save view-once / restricted media to the system gallery
 * (Pictures/MeowGram, Movies/MeowGram or Download/MeowGram) so the user
 * can actually find it, instead of the app-private folder used before.
 * If the file has not downloaded yet, starts the download and waits for it
 * in the background, then saves. Every outcome is toasted in Hebrew.
 */
public class MeowMediaSaver {

    public static void save(final Context context, final int currentAccount, final MessageObject messageObject) {
        save(context, currentAccount, messageObject, null);
    }

    // In-flight auto-saves, so a second open does not start a duplicate
    // while the first is still downloading (P3).
    private static final HashSet<String> pendingAutoSaves = new HashSet<>();

    /**
     * Auto-save on open: only the first successful save per message.
     * MeowGram P3: the "saved" flag is written only after the copy to the
     * gallery actually succeeded, so a failed download can be retried on the
     * next open instead of being lost forever. Own (outgoing) and non
     * view-once media are never auto-saved (P23).
     */
    public static synchronized void saveOnce(final Context context, final int currentAccount, final MessageObject messageObject) {
        if (messageObject == null || messageObject.isOut()) return;
        if (!messageObject.isSecretMediaRaw() && !messageObject.isVoiceOnceRaw()
                && !messageObject.isRoundOnceRaw()) {
            return;
        }
        final long dialogId = messageObject.getDialogId();
        final int messageId = messageObject.getId();
        if (MeowSettings.wasAutoSaved(currentAccount, dialogId, messageId)) return;
        final String key = currentAccount + ":" + dialogId + ":" + messageId;
        if (!pendingAutoSaves.add(key)) return;
        saveInternal(context, currentAccount, messageObject, null, success -> {
            synchronized (MeowMediaSaver.class) {
                pendingAutoSaves.remove(key);
            }
            if (success) {
                MeowSettings.markAutoSaved(currentAccount, dialogId, messageId);
            }
        });
    }

    private interface SaveCallback {
        void onResult(boolean success);
    }

    // Pending save-as request, completed in onSaveAsResult.
    private static int pendingSaveAsAccount;
    private static MessageObject pendingSaveAsMessage;

    public static final int REQUEST_SAVE_AS = 7712;

    /** Save-as: system picker choosing file name and folder together. */
    public static void saveAs(final BaseFragment fragment, final int currentAccount, final MessageObject messageObject) {
        if (fragment == null || messageObject == null) return;
        pendingSaveAsAccount = currentAccount;
        pendingSaveAsMessage = messageObject;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        String mime = messageObject.getMimeType();
        intent.setType(TextUtils.isEmpty(mime) ? "*/*" : mime);
        intent.putExtra(Intent.EXTRA_TITLE, suggestedName(messageObject));
        String last = MeowSettings.lastSaveAsUri();
        if (!TextUtils.isEmpty(last)) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(last));
        }
        try {
            fragment.startActivityForResult(intent, REQUEST_SAVE_AS);
        } catch (Exception e) {
            FileLog.e(e);
            pendingSaveAsMessage = null;
            Context context = fragment.getParentActivity();
            if (context != null) {
                Toast.makeText(context, "לא ניתן לפתוח את בורר הקבצים", Toast.LENGTH_LONG).show();
            }
        }
    }

    public static void onSaveAsResult(final Context context, int resultCode, Intent data) {
        MessageObject messageObject = pendingSaveAsMessage;
        int currentAccount = pendingSaveAsAccount;
        pendingSaveAsMessage = null;
        if (context == null || messageObject == null || resultCode != Activity.RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        Uri dest = data.getData();
        MeowSettings.setLastSaveAsUri(dest.toString());
        saveToUri(context, currentAccount, messageObject, dest);
    }

    private static void saveToUri(final Context context, final int currentAccount,
                                  final MessageObject messageObject, final Uri dest) {
        File source = findSource(currentAccount, messageObject);
        if (source == null) {
            startDownload(currentAccount, messageObject);
            Toast.makeText(context, "מוריד את המדיה ושומר…", Toast.LENGTH_LONG).show();
        }
        new Thread(() -> {
            String result;
            try {
                File file = waitForSource(currentAccount, messageObject, source);
                if (file == null) {
                    result = "השמירה נכשלה: המדיה לא ירדה למכשיר. פתח אותה קודם ונסה שוב";
                } else {
                    healEncIfNeeded(currentAccount, messageObject, file);
                    try (InputStream in = openSource(file);
                         OutputStream out = context.getContentResolver().openOutputStream(dest)) {
                        if (out == null) throw new IllegalStateException("openOutputStream returned null");
                        copy(in, out);
                    }
                    result = "נשמר לתיקייה שבחרת";
                }
            } catch (Exception e) {
                FileLog.e(e);
                result = e.getMessage() != null && e.getMessage().startsWith("השמירה")
                        ? e.getMessage()
                        : "השמירה נכשלה. נסה לפתוח את המדיה קודם ואז לשמור שוב";
            }
            final String message = result;
            AndroidUtilities.runOnUIThread(() ->
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show());
        }).start();
    }

    private static File waitForSource(int currentAccount, MessageObject messageObject, File source) throws Exception {
        // MeowGram P3: a file that merely exists may still be downloading.
        // Require the size to be stable across two checks (findSource also
        // rejects files FileLoader still reports as loading / undersized).
        long deadline = System.currentTimeMillis() + 180_000;
        File file = source != null && isCompleteSource(currentAccount, messageObject, source) ? source : null;
        while (System.currentTimeMillis() < deadline) {
            if (file == null) {
                Thread.sleep(1000);
                file = findSource(currentAccount, messageObject);
                continue;
            }
            long length = file.length();
            Thread.sleep(700);
            if (file.exists() && file.length() == length && length > 0
                    && isCompleteSource(currentAccount, messageObject, file)) {
                return file;
            }
            file = findSource(currentAccount, messageObject);
        }
        return null;
    }

    private static boolean isCompleteSource(int currentAccount, MessageObject messageObject, File file) {
        if (file == null || !file.exists() || file.length() == 0
                || file.getName().endsWith(".temp") || file.getName().endsWith(".part")) {
            return false;
        }
        try {
            if (FileLoader.getInstance(currentAccount).isLoadingFile(file.getName())) {
                return false;
            }
        } catch (Exception ignore) {
        }
        TLRPC.Document document = messageObject.getDocument();
        if (document != null && document.size > 0 && !file.getName().endsWith(".enc")
                && file.length() < document.size) {
            return false;
        }
        return true;
    }

    /**
     * Media downloaded as .enc before ignore-view-once was turned on sits in
     * the cache while the chat now looks in the regular folder (spinner).
     * Decrypt a copy to the regular path so one open heals the item.
     */
    private static void healEncIfNeeded(int currentAccount, MessageObject messageObject, File file) {
        try {
            if (file == null || !file.getName().endsWith(".enc") || !MeowSettings.ignoreViewOnce()
                    || messageObject.messageOwner == null) {
                return;
            }
            File target = FileLoader.getInstance(currentAccount).getPathToMessage(messageObject.messageOwner);
            if (target == null || target.getName().isEmpty() || target.exists()) return;
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            File tmp = new File(target.getAbsolutePath() + ".meowtmp");
            try (InputStream in = openSource(file);
                 OutputStream out = new FileOutputStream(tmp)) {
                copy(in, out);
            }
            if (!tmp.renameTo(target)) tmp.delete();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static String suggestedName(MessageObject messageObject) {
        String name = "";
        try {
            TLRPC.Document document = messageObject.getDocument();
            if (document != null) name = FileLoader.getDocumentFileName(document);
        } catch (Exception ignore) {}
        if (TextUtils.isEmpty(name)) {
            name = "meowgram"
                    + (messageObject.isPhoto() ? ".jpg" : messageObject.isVideo() || messageObject.isRoundVideo() ? ".mp4" : messageObject.isVoice() ? ".ogg" : "");
        }
        return name;
    }

    public static void save(final Context context, final int currentAccount, final MessageObject messageObject, final String customName) {
        saveInternal(context, currentAccount, messageObject, customName, null);
    }

    private static void saveInternal(final Context context, final int currentAccount, final MessageObject messageObject, final String customName, final SaveCallback callback) {
        if (context == null || messageObject == null || messageObject.messageOwner == null) {
            if (callback != null) callback.onResult(false);
            return;
        }
        File source = findSource(currentAccount, messageObject);
        if (source == null) {
            startDownload(currentAccount, messageObject);
            Toast.makeText(context, "מוריד את המדיה ושומר לגלריה…", Toast.LENGTH_LONG).show();
        }
        new Thread(() -> {
            String result;
            boolean success = false;
            try {
                File file = waitForSource(currentAccount, messageObject, source);
                if (file == null) {
                    result = "השמירה נכשלה: המדיה לא ירדה למכשיר. פתח אותה קודם ונסה שוב";
                } else {
                    healEncIfNeeded(currentAccount, messageObject, file);
                    result = copyToGallery(context, messageObject, file, customName);
                    success = true;
                }
            } catch (Exception e) {
                FileLog.e(e);
                result = e.getMessage() != null && e.getMessage().startsWith("השמירה")
                        ? e.getMessage()
                        : "השמירה נכשלה. נסה לפתוח את המדיה קודם ואז לשמור שוב";
            }
            if (callback != null) callback.onResult(success);
            final String message = result;
            AndroidUtilities.runOnUIThread(() ->
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show());
        }).start();
    }

    private static File findSource(int currentAccount, MessageObject messageObject) {
        ArrayList<File> candidates = new ArrayList<>();
        if (!TextUtils.isEmpty(messageObject.messageOwner.attachPath)) {
            candidates.add(new File(messageObject.messageOwner.attachPath));
        }
        File path = FileLoader.getInstance(currentAccount).getPathToMessage(messageObject.messageOwner);
        if (path != null) {
            candidates.add(path);
            candidates.add(new File(path.getAbsolutePath() + ".enc"));
        }
        TLRPC.Document document = messageObject.getDocument();
        if (document != null) {
            File attach = FileLoader.getInstance(currentAccount).getPathToAttach(document, true);
            if (attach != null) {
                candidates.add(attach);
                candidates.add(new File(attach.getAbsolutePath() + ".enc"));
            }
            File attachCache = FileLoader.getInstance(currentAccount).getPathToAttach(document, false);
            if (attachCache != null) {
                candidates.add(attachCache);
                candidates.add(new File(attachCache.getAbsolutePath() + ".enc"));
            }
        }
        if (messageObject.photoThumbs != null && !messageObject.photoThumbs.isEmpty()) {
            TLRPC.PhotoSize photo = FileLoader.getClosestPhotoSizeWithSize(messageObject.photoThumbs, AndroidUtilities.getPhotoSize(true));
            if (photo != null) {
                File attach = FileLoader.getInstance(currentAccount).getPathToAttach(photo, null, true, true);
                if (attach != null) {
                    candidates.add(attach);
                    candidates.add(new File(attach.getAbsolutePath() + ".enc"));
                }
                File attachMedia = FileLoader.getInstance(currentAccount).getPathToAttach(photo, null, false, true);
                if (attachMedia != null) {
                    candidates.add(attachMedia);
                    candidates.add(new File(attachMedia.getAbsolutePath() + ".enc"));
                }
            }
        }
        for (File candidate : candidates) {
            if (isCompleteSource(currentAccount, messageObject, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static void startDownload(int currentAccount, MessageObject messageObject) {
        try {
            TLRPC.Document document = messageObject.getDocument();
            if (document != null) {
                int encrypt = (MessageObject.isVideoDocument(document) || messageObject.isVoiceOnceRaw() || messageObject.isRoundOnceRaw())
                        && messageObject.shouldEncryptPhotoOrVideo() ? 2 : 0;
                FileLoader.getInstance(currentAccount).loadFile(document, messageObject, FileLoader.PRIORITY_NORMAL, encrypt);
            } else if (messageObject.photoThumbs != null && !messageObject.photoThumbs.isEmpty()) {
                TLRPC.PhotoSize photo = FileLoader.getClosestPhotoSizeWithSize(messageObject.photoThumbs, AndroidUtilities.getPhotoSize(true));
                if (photo != null) {
                    FileLoader.getInstance(currentAccount).loadFile(
                            ImageLocation.getForObject(photo, messageObject.photoThumbsObject),
                            messageObject, null, FileLoader.PRIORITY_NORMAL,
                            messageObject.shouldEncryptPhotoOrVideo() ? 2 : 0);
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static InputStream openSource(File source) throws Exception {
        if (!source.getName().endsWith(".enc")) {
            return new FileInputStream(source);
        }
        String plainName = source.getName().substring(0, source.getName().length() - 4);
        File[] keyCandidates = new File[]{
                new File(FileLoader.getInternalCacheDir(), plainName + ".enc.key"),
                new File(FileLoader.getInternalCacheDir(), source.getName() + ".key"),
                new File(source.getParentFile(), plainName + ".enc.key"),
                new File(source.getParentFile(), source.getName() + ".key"),
        };
        for (File key : keyCandidates) {
            if (key != null && key.exists()) {
                return new EncryptedFileInputStream(source, key);
            }
        }
        throw new IllegalStateException("מפתח הפענוח של המדיה לא נמצא במכשיר");
    }

    private static String copyToGallery(Context context, MessageObject messageObject, File source, String customName) throws Exception {
        // MeowGram P24: honour strip-EXIF for saved images too, fail-closed:
        // if stripping was requested for an image and did not succeed, do
        // not save the original with its location/device tags.
        File stripped = null;
        File decrypted = null;
        if (MeowSettings.stripExif()) {
            String name = source.getName();
            if (name.endsWith(".enc")) {
                name = name.substring(0, name.length() - 4);
            }
            int dot = name.lastIndexOf('.');
            String ext = dot >= 0 ? name.substring(dot + 1) : "";
            if (MeowPrivacy.isImageExt(ext)) {
                File plain = source;
                if (source.getName().endsWith(".enc")) {
                    // Encrypted cache file: decrypt to a temp copy first so
                    // the tags can actually be stripped before saving.
                    decrypted = File.createTempFile("meow_dec_", "." + ext,
                            FileLoader.getInternalCacheDir());
                    try (InputStream in = openSource(source);
                         OutputStream out = new FileOutputStream(decrypted)) {
                        copy(in, out);
                    }
                    plain = decrypted;
                }
                String strippedPath = MeowPrivacy.stripExifCopy(plain.getAbsolutePath());
                if (strippedPath == null) {
                    if (decrypted != null) {
                        decrypted.delete();
                    }
                    throw new IllegalStateException("השמירה בוטלה: לא הצלחנו להסיר מיקום ופרטי מכשיר מהתמונה, אז היא לא נשמרה כדי לא לחשוף אותם. אפשר לכבות את ״הסרת מיקום ופרטי מכשיר״ בהגדרות MeowGram ולנסות שוב");
                }
                stripped = new File(strippedPath);
            }
        }
        try {
            return copyToGalleryInternal(context, messageObject, stripped != null ? stripped : source, customName);
        } finally {
            if (stripped != null) {
                stripped.delete();
            }
            if (decrypted != null) {
                decrypted.delete();
            }
        }
    }

    private static String copyToGalleryInternal(Context context, MessageObject messageObject, File source, String customName) throws Exception {
        String name = source.getName();
        if (name.endsWith(".enc")) {
            name = name.substring(0, name.length() - 4);
        }
        if (!name.contains(".")) {
            name += messageObject.isPhoto() ? ".jpg" : messageObject.isVideo() || messageObject.isRoundVideo() ? ".mp4" : messageObject.isVoice() ? ".ogg" : "";
        }
        // MeowGram P24: neutral name (no dialog/message ids, no original
        // file name), deterministic so a repeat save can be de-duplicated.
        String displayName = !TextUtils.isEmpty(customName) ? customName
                : "meowgram_" + Integer.toHexString((messageObject.getDialogId() + ":" + messageObject.getId()).hashCode())
                + (name.contains(".") ? name.substring(name.lastIndexOf('.')) : "");
        if (!displayName.contains(".") && name.contains(".")) {
            displayName += name.substring(name.lastIndexOf('.'));
        }
        String extension = "";
        int dot = displayName.lastIndexOf('.');
        if (dot >= 0) {
            extension = displayName.substring(dot + 1).toLowerCase();
        }
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        if (TextUtils.isEmpty(mime)) {
            mime = messageObject.getMimeType();
        }
        boolean isImage = mime != null && mime.startsWith("image/");
        boolean isVideo = mime != null && mime.startsWith("video/");

        String folderUri = MeowSettings.saveFolderUri();
        if (!TextUtils.isEmpty(folderUri)) {
            try {
                Uri treeUri = Uri.parse(folderUri);
                String treeId = DocumentsContract.getTreeDocumentId(treeUri);
                Uri parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId);
                Uri dest = DocumentsContract.createDocument(context.getContentResolver(), parent,
                        TextUtils.isEmpty(mime) ? "application/octet-stream" : mime, displayName);
                if (dest == null) throw new IllegalStateException("createDocument returned null");
                try (InputStream in = openSource(source);
                     OutputStream out = context.getContentResolver().openOutputStream(dest)) {
                    if (out == null) throw new IllegalStateException("openOutputStream returned null");
                    copy(in, out);
                }
                return "נשמר לתיקייה שבחרת: " + displayName;
            } catch (Exception e) {
                FileLog.e(e);
                // MeowGram P24: never silently fall back to the public
                // gallery when the user chose a private folder.
                throw new IllegalStateException("השמירה נכשלה: לא ניתן לכתוב לתיקייה שבחרת. בחר תיקייה מחדש בהגדרות");
            }
        }

        if (Build.VERSION.SDK_INT >= 29) {
            Uri collection = isImage ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    : isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            String relativePath = (isImage ? Environment.DIRECTORY_PICTURES
                    : isVideo ? Environment.DIRECTORY_MOVIES
                    : Environment.DIRECTORY_DOWNLOADS) + "/MeowGram";
            // MeowGram P24: repeat manual save of the same message is a no-op.
            try (android.database.Cursor cursor = context.getContentResolver().query(collection,
                    new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + " IN (?,?)",
                    // MediaStore keeps RELATIVE_PATH with a trailing slash.
                    new String[]{displayName, relativePath, relativePath + "/"}, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    return "כבר נשמר לגלריה בתיקייה MeowGram";
                }
            } catch (Exception ignore) {
            }
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
            if (!TextUtils.isEmpty(mime)) {
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            }
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = context.getContentResolver().insert(collection, values);
            if (uri == null) {
                throw new IllegalStateException("הגלריה סירבה ליצור קובץ");
            }
            try (InputStream in = openSource(source);
                 OutputStream out = context.getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new IllegalStateException("לא ניתן לכתוב לגלריה");
                }
                copy(in, out);
            } catch (Exception e) {
                // MeowGram P24: do not leave an invisible IS_PENDING row.
                try {
                    context.getContentResolver().delete(uri, null, null);
                } catch (Exception ignore) {
                }
                throw e;
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            context.getContentResolver().update(uri, done, null, null);
            return "נשמר לגלריה בתיקייה MeowGram";
        }

        File dir = new File(context.getExternalFilesDir(null), "MeowGram");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File dest = new File(dir, displayName);
        if (dest.exists() && dest.length() > 0) {
            return "כבר נשמר ל־" + dest.getAbsolutePath();
        }
        try (InputStream in = openSource(source);
             OutputStream out = new FileOutputStream(dest)) {
            copy(in, out);
        } catch (Exception e) {
            dest.delete();
            throw e;
        }
        return "נשמר ל־" + dest.getAbsolutePath();
    }

    private static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        out.flush();
    }
}
