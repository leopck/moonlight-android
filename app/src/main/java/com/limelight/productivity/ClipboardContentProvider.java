package com.limelight.productivity;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

public final class ClipboardContentProvider extends ContentProvider {
    public static final String FILE_PREFIX = "remote-";
    private static final String AUTHORITY_SUFFIX = ".clipboard";

    @Override
    public boolean onCreate() {
        return true;
    }

    private File directory() {
        File directory = new File(getContext().getCacheDir(), "clipboard");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IllegalStateException("Cannot create clipboard cache");
        }
        return directory;
    }

    public static Uri publish(android.content.Context context, byte[] bytes, String mimeType) throws IOException {
        String extension;
        if ("image/png".equals(mimeType)) {
            extension = ".png";
        }
        else if ("image/jpeg".equals(mimeType)) {
            extension = ".jpg";
        }
        else if ("image/bmp".equals(mimeType)) {
            extension = ".bmp";
        }
        else {
            throw new IOException("Unsupported clipboard image");
        }
        ClipboardContentProvider provider = new ClipboardContentProvider();
        provider.attachInfo(context, null);
        File directory = provider.directory();
        File[] oldFiles = directory.listFiles();
        if (oldFiles != null) {
            for (File oldFile : oldFiles) {
                if (oldFile.getName().startsWith(FILE_PREFIX)) {
                    // Each new clipboard revision supersedes the previous image.
                    //noinspection ResultOfMethodCallIgnored
                    oldFile.delete();
                }
            }
        }
        File file = new File(directory, FILE_PREFIX + UUID.randomUUID() + extension);
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(bytes);
        }
        return Uri.parse("content://" + context.getPackageName() + AUTHORITY_SUFFIX + "/" + file.getName());
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || !name.startsWith(FILE_PREFIX) || name.contains("/")) {
            throw new FileNotFoundException("Invalid clipboard URI");
        }
        File file = new File(directory(), name);
        try {
            if (!file.getCanonicalFile().getParentFile().equals(directory().getCanonicalFile())) {
                throw new FileNotFoundException("Invalid clipboard path");
            }
        } catch (IOException e) {
            throw new FileNotFoundException("Invalid clipboard path");
        }
        return file;
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name != null && name.endsWith(".png")) {
            return "image/png";
        }
        if (name != null && name.endsWith(".jpg")) {
            return "image/jpeg";
        }
        if (name != null && name.endsWith(".bmp")) {
            return "image/bmp";
        }
        return null;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) {
            throw new FileNotFoundException("Clipboard files are read-only");
        }
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        try {
            File file = resolve(uri);
            MatrixCursor cursor = new MatrixCursor(new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE });
            cursor.addRow(new Object[] { file.getName(), file.length() });
            return cursor;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }
}
