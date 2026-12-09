package org.telegram.messenger;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.Toast;

import org.telegram.messenger.secretmedia.EncryptedFileInputStream;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;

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

    /** Auto-save on open: only the first time per message, never duplicates. */
    public static void saveOnce(final Context context, final int currentAccount, final MessageObject messageObject) {
        if (messageObject == null) return;
        if (MeowSettings.wasAutoSaved(messageObject.getDialogId(), messageObject.getId())) return;
        MeowSettings.markAutoSaved(messageObject.getDialogId(), messageObject.getId());
        save(context, currentAccount, messageObject, null);
    }

    /** Save-as: ask for a file name first, then save under that name. */
    public static void saveAs(final Context context, final int currentAccount, final MessageObject messageObject) {
        if (context == null || messageObject == null) return;
        final EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setText(suggestedName(messageObject));
        input.setSelection(input.getText().length());
        new android.app.AlertDialog.Builder(context)
                .setTitle("שמור בשם")
                .setView(input)
                .setPositiveButton("שמור", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    save(context, currentAccount, messageObject, name.isEmpty() ? null : name);
                })
                .setNegativeButton("ביטול", null)
                .show();
    }

    private static String suggestedName(MessageObject messageObject) {
        String name = "";
        try {
            TLRPC.Document document = messageObject.getDocument();
            if (document != null) name = FileLoader.getDocumentFileName(document);
        } catch (Exception ignore) {}
        if (TextUtils.isEmpty(name)) {
            name = "meowgram_" + messageObject.getId()
                    + (messageObject.isPhoto() ? ".jpg" : messageObject.isVideo() || messageObject.isRoundVideo() ? ".mp4" : messageObject.isVoice() ? ".ogg" : "");
        }
        return name;
    }

    public static void save(final Context context, final int currentAccount, final MessageObject messageObject, final String customName) {
        if (context == null || messageObject == null || messageObject.messageOwner == null) {
            return;
        }
        File source = findSource(currentAccount, messageObject);
        if (source == null) {
            startDownload(currentAccount, messageObject);
            Toast.makeText(context, "מוריד את המדיה ושומר לגלריה…", Toast.LENGTH_LONG).show();
        }
        new Thread(() -> {
            String result;
            try {
                File file = source;
                long deadline = System.currentTimeMillis() + 180_000;
                while (file == null && System.currentTimeMillis() < deadline) {
                    Thread.sleep(1000);
                    file = findSource(currentAccount, messageObject);
                }
                if (file == null) {
                    result = "השמירה נכשלה: המדיה לא ירדה למכשיר. פתח אותה קודם ונסה שוב";
                } else {
                    result = copyToGallery(context, messageObject, file, customName);
                }
            } catch (Exception e) {
                FileLog.e(e);
                result = "השמירה נכשלה: " + e.getClass().getSimpleName();
            }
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
            }
        }
        for (File candidate : candidates) {
            // Skip partial downloads (.temp / .part) and empty files.
            if (candidate != null && candidate.exists() && candidate.length() > 0
                    && !candidate.getName().endsWith(".temp") && !candidate.getName().endsWith(".part")) {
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
        String name = source.getName();
        if (name.endsWith(".enc")) {
            name = name.substring(0, name.length() - 4);
        }
        if (!name.contains(".")) {
            name += messageObject.isPhoto() ? ".jpg" : messageObject.isVideo() || messageObject.isRoundVideo() ? ".mp4" : messageObject.isVoice() ? ".ogg" : "";
        }
        String displayName = !TextUtils.isEmpty(customName) ? customName
                : "meowgram_" + Math.abs(messageObject.getDialogId()) + "_" + messageObject.getId() + "_" + name;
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
                // fall through to the default gallery folder below
            }
        }

        if (Build.VERSION.SDK_INT >= 29) {
            Uri collection = isImage ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    : isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            String relativePath = (isImage ? Environment.DIRECTORY_PICTURES
                    : isVideo ? Environment.DIRECTORY_MOVIES
                    : Environment.DIRECTORY_DOWNLOADS) + "/MeowGram";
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
        try (InputStream in = openSource(source);
             OutputStream out = new FileOutputStream(dest)) {
            copy(in, out);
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
