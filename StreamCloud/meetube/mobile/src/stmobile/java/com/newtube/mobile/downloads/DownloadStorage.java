package com.newtube.mobile.downloads;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaMuxer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.util.Log;

import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.helpers.FileHelpers;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Where finished downloads live, and how they are opened, shared and deleted.
 *
 * <p>Android 10+: the public media collections ({@code Movies/MeeTube}, {@code Music/MeeTube})
 * through MediaStore - no storage permission, the files show up in the gallery and any file
 * manager, and the app keeps write access to what it created. The muxer writes straight into
 * the collection's file descriptor, so a finished file is never copied.
 *
 * <p>Android 7-9: {@code Android/media/<package>/MeeTube} - the one public location an app can
 * write without a runtime permission there; a media scan makes it visible.
 */
final class DownloadStorage {
    private static final String TAG = "DownloadStorage";
    private static final String FOLDER = "StreamCloud";

    /** An output the muxer can write to, plus what is needed to finish or abandon it. */
    static final class Target {
        final Uri uri;
        @Nullable final File file;
        @Nullable final ParcelFileDescriptor pfd;

        Target(Uri uri, @Nullable File file, @Nullable ParcelFileDescriptor pfd) {
            this.uri = uri;
            this.file = file;
            this.pfd = pfd;
        }
    }

    private final Context mContext;

    DownloadStorage(Context context) {
        mContext = context.getApplicationContext();
    }

    Target create(String fileName, boolean audioOnly, String mime) throws IOException {
        if (!DownloadFolder.inGallery(mContext)) { // MEETUBE(#353): MeeTube's own storage, no folder
            File dir = privateDir(audioOnly);
            if (dir == null) {
                throw new IOException("no app storage");
            }
            File file = uniqueFile(dir, fileName);
            return new Target(Uri.fromFile(file), file, null);
        }

        // MEETUBE(download-folder): the user's own folder first; if it is gone or no longer
        // writable, the download still lands in the default place instead of failing.
        Uri tree = DownloadFolder.get(mContext, audioOnly);
        if (tree != null) {
            try {
                return createInTree(tree, fileName, mime);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "custom folder unusable, using the default: " + e);
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = mContext.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    (audioOnly ? "Music" : "Movies") + File.separator + FOLDER);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);

            Uri collection = audioOnly
                    ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    : MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            Uri uri = resolver.insert(collection, values);
            if (uri == null) {
                throw new IOException("media store refused the file");
            }
            ParcelFileDescriptor pfd = resolver.openFileDescriptor(uri, "rw");
            if (pfd == null) {
                resolver.delete(uri, null, null);
                throw new IOException("media store file not writable");
            }
            return new Target(uri, null, pfd);
        }

        File dir = legacyDir();
        if (dir == null) {
            throw new IOException("no external storage");
        }
        File file = uniqueFile(dir, fileName);
        return new Target(Uri.fromFile(file), file, null);
    }

    private Target createInTree(Uri tree, String fileName, String mime) throws IOException {
        ContentResolver resolver = mContext.getContentResolver();
        Uri dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Uri doc = DocumentsContract.createDocument(resolver, dir, mime, fileName); // renames on a clash
        if (doc == null) {
            throw new IOException("folder refused the file");
        }
        ParcelFileDescriptor pfd = resolver.openFileDescriptor(doc, "rw");
        if (pfd == null) {
            DocumentsContract.deleteDocument(resolver, doc);
            throw new IOException("folder file not writable");
        }
        return new Target(doc, null, pfd);
    }

    private boolean isDocument(Uri uri) {
        return DocumentsContract.isDocumentUri(mContext, uri);
    }

    MediaMuxer openMuxer(Target target, boolean webm) throws IOException {
        int format = webm ? MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM : MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4;
        if (target.pfd != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                return new MediaMuxer(target.pfd.getFileDescriptor(), format);
            }
            throw new IOException("descriptor muxing needs Android 8");
        }
        if (target.file == null) {
            throw new IOException("no output path");
        }
        return new MediaMuxer(target.file.getAbsolutePath(), format);
    }

    /** Publishes the finished file. */
    void commit(Target target) throws IOException {
        if (target.pfd != null) {
            target.pfd.close();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !isDocument(target.uri)) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                mContext.getContentResolver().update(target.uri, values, null, null);
            }
        } else if (target.file != null && !isPrivate(target.uri.toString())) {
            MediaScannerConnection.scanFile(mContext, new String[]{target.file.getAbsolutePath()}, null, null);
        }
    }

    /** Drops a half-written output. */
    void abandon(Target target) {
        try {
            if (target.pfd != null) {
                target.pfd.close();
            }
        } catch (IOException ignored) {
        }
        delete(target.uri.toString());
    }

    boolean delete(@Nullable String uriString) {
        if (uriString == null) {
            return false;
        }
        Uri uri = Uri.parse(uriString);
        try {
            if (isDocument(uri)) { // a file in the user's folder (download-folder)
                return DocumentsContract.deleteDocument(mContext.getContentResolver(), uri);
            }
            if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
                return mContext.getContentResolver().delete(uri, null, null) > 0;
            }
            if (ContentResolver.SCHEME_FILE.equals(uri.getScheme()) && uri.getPath() != null) {
                File file = new File(uri.getPath());
                boolean deleted = file.delete();
                MediaScannerConnection.scanFile(mContext, new String[]{file.getAbsolutePath()}, null, null);
                return deleted;
            }
        } catch (FileNotFoundException | SecurityException | IllegalArgumentException | UnsupportedOperationException e) {
            return false;
        }
        return false;
    }

    /** True when the finished file can still be opened (not removed by the user or a reinstall). */
    boolean exists(@Nullable String uriString) {
        if (uriString == null) {
            return false;
        }
        Uri uri = Uri.parse(uriString);
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme())) {
            return uri.getPath() != null && new File(uri.getPath()).exists();
        }
        try (ParcelFileDescriptor pfd = mContext.getContentResolver().openFileDescriptor(uri, "r")) {
            return pfd != null;
        } catch (FileNotFoundException | SecurityException | IllegalArgumentException e) {
            return false;
        } catch (IOException e) {
            return true; // close() failed after a successful open
        }
    }

    /**
     * MEETUBE(#551): true only when the file is certainly not there any more (the user deleted
     * it), never when it is just unreadable for now: an unmounted card or a revoked folder
     * permission is not a deleted file.
     */
    boolean gone(@Nullable String uriString) {
        if (uriString == null) {
            return false;
        }
        Uri uri = Uri.parse(uriString);
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme())) {
            if (uri.getPath() == null) {
                return false;
            }
            File file = new File(uri.getPath());
            return !file.exists() && Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState(file));
        }
        try (ParcelFileDescriptor ignored = mContext.getContentResolver().openFileDescriptor(uri, "r")) {
            return false;
        } catch (FileNotFoundException e) {
            return true;
        } catch (SecurityException | IllegalArgumentException | IOException e) {
            return false;
        }
    }

    /** Size of the finished file in bytes, or -1. */
    long sizeOf(@Nullable String uriString) {
        if (uriString == null) {
            return -1;
        }
        Uri uri = Uri.parse(uriString);
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme())) {
            return uri.getPath() != null ? new File(uri.getPath()).length() : -1;
        }
        try (ParcelFileDescriptor pfd = mContext.getContentResolver().openFileDescriptor(uri, "r")) {
            return pfd != null ? pfd.getStatSize() : -1;
        } catch (IOException | SecurityException | IllegalArgumentException e) {
            return -1;
        }
    }

    private static final String STORAGE_AUTHORITY = "com.android.externalstorage.documents";

    /**
     * The folder holding a finished file, as a storage document a file manager can open: the
     * parent of a file in the user's folder, else the default folder the file was written to.
     */
    @Nullable
    Uri folderOf(@Nullable String uriString, boolean audioOnly) {
        if (uriString == null) {
            return null;
        }
        Uri uri = Uri.parse(uriString);
        if (isDocument(uri)) {
            String id = DocumentsContract.getDocumentId(uri);
            int slash = id.lastIndexOf('/');
            String parent = slash > 0 ? id.substring(0, slash) : id.substring(0, id.indexOf(':') + 1);
            return DocumentsContract.buildDocumentUri(uri.getAuthority(), parent);
        }
        String path;
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme()) && uri.getPath() != null) {
            String root = Environment.getExternalStorageDirectory().getAbsolutePath() + "/";
            String parent = new File(uri.getPath()).getParent();
            if (parent == null || !parent.startsWith(root)) {
                return null;
            }
            path = parent.substring(root.length());
        } else {
            path = (audioOnly ? "Music" : "Movies") + "/" + FOLDER;
        }
        return DocumentsContract.buildDocumentUri(STORAGE_AUTHORITY, "primary:" + path);
    }

    /** A URI other apps may read (share sheet); MediaStore URIs already are, files go via the provider. */
    @Nullable
    Uri shareUri(@Nullable String uriString) {
        if (uriString == null) {
            return null;
        }
        Uri uri = Uri.parse(uriString);
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme()) && uri.getPath() != null) {
            return FileHelpers.getFileUri(mContext, uri.getPath());
        }
        return uri;
    }

    /** Android/data/<package>/files/Movies (or Music)/MeeTube: no gallery or file manager lists it. */
    @Nullable
    private File privateDir(boolean audioOnly) {
        File base = mContext.getExternalFilesDir(audioOnly ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_MOVIES);
        if (base == null) {
            base = new File(mContext.getFilesDir(), audioOnly ? "Music" : "Movies");
        }
        File dir = new File(base, FOLDER);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir.isDirectory() ? dir : null;
    }

    /** A file kept in MeeTube's own storage (the gallery switch off): no folder to open. */
    boolean isPrivate(@Nullable String uriString) {
        Uri uri = uriString != null ? Uri.parse(uriString) : null;
        if (uri == null || !ContentResolver.SCHEME_FILE.equals(uri.getScheme()) || uri.getPath() == null) {
            return false;
        }
        File external = mContext.getExternalFilesDir(null);
        return uri.getPath().startsWith(mContext.getFilesDir().getAbsolutePath())
                || external != null && uri.getPath().startsWith(external.getAbsolutePath());
    }

    @Nullable
    private File legacyDir() {
        File[] dirs = mContext.getExternalMediaDirs();
        File base = dirs != null && dirs.length > 0 ? dirs[0] : null;
        if (base == null) {
            return null;
        }
        File dir = new File(base, FOLDER);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir.isDirectory() ? dir : null;
    }

    private static File uniqueFile(File dir, String fileName) {
        File file = new File(dir, fileName);
        if (!file.exists()) {
            return file;
        }
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        String ext = dot > 0 ? fileName.substring(dot) : "";
        for (int i = 1; i < 1000; i++) {
            File candidate = new File(dir, base + " (" + i + ")" + ext);
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return new File(dir, base + " " + System.currentTimeMillis() + ext);
    }
}
