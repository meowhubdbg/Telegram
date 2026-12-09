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
            "LensMake", "LensModel", "LensSerialNumber"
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
        return e.equals("jpg") || e.equals("jpeg") || e.equals("png") || e.equals("webp");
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

    /** Random offset within radiusMeters; returns {lat, lon}. */
    public static double[] offsetLocation(double lat, double lon, int radiusMeters) {
        double angle = RANDOM.nextDouble() * Math.PI * 2;
        double dist = radiusMeters * Math.sqrt(RANDOM.nextDouble());
        double dLat = dist * Math.cos(angle) / 111320.0;
        double dLon = dist * Math.sin(angle) / (111320.0 * Math.max(0.01, Math.cos(Math.toRadians(lat))));
        return new double[]{lat + dLat, lon + dLon};
    }

    public static double[] maybeOffset(double lat, double lon) {
        if (!MeowSettings.fakeLocation()) return new double[]{lat, lon};
        return offsetLocation(lat, lon, MeowSettings.fakeLocationRadius());
    }
}
