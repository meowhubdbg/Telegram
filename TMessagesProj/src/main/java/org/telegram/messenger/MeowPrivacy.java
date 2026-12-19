package org.telegram.messenger;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.SecureRandom;

/** MeowGram privacy helpers: random file names, EXIF stripping, location offset. */
public class MeowPrivacy {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String[] EXIF_TAGS = {
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION,
            ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL, ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
            ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_USER_COMMENT,
            "CameraOwnerName", "BodySerialNumber",
            "LensMake", "LensModel", "LensSerialNumber",
            // XMP can carry GPS too; XP* are Windows Explorer fields.
            ExifInterface.TAG_XMP, "IPTC",
            "XPTitle", "XPComment", "XPAuthor", "XPKeywords", "XPSubject"
    };

    private MeowPrivacy() {}

    public static String randomName(String original) {
        String ext = "";
        if (original != null) {
            int idx = original.lastIndexOf('.');
            if (idx > 0 && idx < original.length() - 1) ext = original.substring(idx);
        }
        StringBuilder sb = new StringBuilder("file_");
        for (int i = 0; i < 16; i++) sb.append("0123456789abcdef".charAt(RANDOM.nextInt(16)));
        return sb.append(ext.toLowerCase()).toString();
    }

    public static boolean isImageExt(String ext) {
        if (ext == null) return false;
        String e = ext.toLowerCase();
        // heic/heif/gif/tiff can also carry GPS/XMP. ExifInterface may not be
        // able to rewrite them; stripExifCopy then returns null and the
        // caller must fail closed instead of sending the original (P10/P26).
        return e.equals("jpg") || e.equals("jpeg") || e.equals("png") || e.equals("webp")
                || e.equals("heic") || e.equals("heif") || e.equals("gif")
                || e.equals("tiff") || e.equals("tif");
    }

    /** Copy image to cache with location/device EXIF removed; returns new path or null. */
    public static String stripExifCopy(String path) {
        try {
            File src = new File(path);
            String name = src.getName();
            int idx = name.lastIndexOf('.');
            String ext = idx >= 0 ? name.substring(idx) : ".jpg";
            File dir = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), "meow_strip");
            if (!dir.exists()) dir.mkdirs();
            pruneStripCache(dir);
            File dst = new File(dir, randomName("x" + ext));
            try (FileInputStream in = new FileInputStream(src);
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            ExifInterface exif = new ExifInterface(dst.getAbsolutePath());
            for (String tag : EXIF_TAGS) exif.setAttribute(tag, null);
            exif.saveAttributes();
            return dst.getAbsolutePath();
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    /** Stripped copies are sensitive duplicates; do not keep them forever. */
    private static void pruneStripCache(File dir) {
        try {
            File[] files = dir.listFiles();
            if (files == null) return;
            long cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
            for (File file : files) {
                if (file.isFile() && file.lastModified() < cutoff) {
                    file.delete();
                }
            }
        } catch (Exception ignore) {
        }
    }

    /**
     * Random offset within radiusMeters; returns {lat, lon}. The distance is
     * at least 40% of the radius so the offset is never ~zero (P27).
     */
    public static double[] offsetLocation(double lat, double lon, int radiusMeters) {
        double[] vector = randomVector(radiusMeters);
        return applyVector(lat, lon, vector[0], vector[1]);
    }

    private static double[] randomVector(int radiusMeters) {
        double angle = RANDOM.nextDouble() * Math.PI * 2;
        double dist = radiusMeters * (0.4 + 0.6 * Math.sqrt(RANDOM.nextDouble()));
        return new double[]{dist * Math.cos(angle), dist * Math.sin(angle)};
    }

    private static double[] applyVector(double lat, double lon, double northMeters, double eastMeters) {
        double dLat = northMeters / 111320.0;
        double dLon = eastMeters / (111320.0 * Math.max(0.01, Math.cos(Math.toRadians(lat))));
        return new double[]{lat + dLat, lon + dLon};
    }

    // One offset vector per process session (P27): re-rolling on every live
    // update let the recipient average the points back to the real location.
    // A fixed vector keeps the whole track shifted by the same amount.
    private static double[] sessionVector;
    private static int sessionRadius;

    public static synchronized double[] maybeOffset(double lat, double lon) {
        if (!MeowSettings.fakeLocation()) {
            sessionVector = null;
            sessionRadius = 0;
            return new double[]{lat, lon};
        }
        int radius = MeowSettings.fakeLocationRadius();
        if (sessionVector == null || sessionRadius != radius) {
            sessionVector = randomVector(radius);
            sessionRadius = radius;
        }
        return applyVector(lat, lon, sessionVector[0], sessionVector[1]);
    }
}
