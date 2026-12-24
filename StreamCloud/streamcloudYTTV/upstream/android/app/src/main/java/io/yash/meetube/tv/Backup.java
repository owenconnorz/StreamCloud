// The settings in a file on the device (Settings › About › Back up settings, issue #32): Documents/MeeTubeTV, where they
// outlive the app, each backup a file of its own named by its date, the newest the one restored. What is in it the page
// says (src/youtube/api/backup.ts). Android 11 and up lets an app write there but hides the files of an earlier
// installation from it (hidden), until the viewer gives it access to all files.

package io.yash.meetube.tv;

import android.os.Build;
import android.os.Environment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class Backup {
    private static final String FOLDER = "StreamCloud";
    private static final String NAME = "settings-";
    private static final String END = ".json";
    /** A file past this is not one of the app's */
    private static final int MOST = 4 * 1024 * 1024;

    private Backup() {
    }

    private static File folder() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), FOLDER);
    }

    /** Writes text as a new backup; where it is, as the viewer finds it in a file manager */
    static String save(String text) throws IOException {
        File dir = folder();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("no folder " + dir);
        }
        File file = new File(dir, NAME + new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(new Date()) + END);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes("UTF-8"));
        } catch (IOException e) {
            // (half a backup, the storage full, is none)
            file.delete();
            throw e;
        }
        return Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER + "/" + file.getName();
    }

    /** The newest backup the app may see (their names sort by date); null: none */
    static File newest() {
        File newest = null;
        File[] files = folder().listFiles();
        for (File file : files != null ? files : new File[0]) {
            if (file.getName().startsWith(NAME) && file.getName().endsWith(END) && file.length() <= MOST
                    && (newest == null || file.getName().compareTo(newest.getName()) > 0)) {
                newest = file;
            }
        }
        return newest;
    }

    /** Whether there may be backups Android hides from this installation */
    static boolean hidden() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager();
    }

    static String read(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
            }
            return out.toString("UTF-8");
        }
    }
}
