package com.limelight.productivity;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.jni.MoonBridge;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public final class ClipboardController implements MoonBridge.ClipboardListener {
    private static final int MAX_LOCAL_IMAGE_BYTES = 32 * 1024 * 1024;
    private final Activity activity;
    private final ClipboardManager clipboardManager;
    private final ClipboardFreshness freshness = new ClipboardFreshness();
    private volatile NvConnection connection;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicInteger pasteGeneration = new AtomicInteger();
    private final ClipboardManager.OnPrimaryClipChangedListener localChangeListener =
            new ClipboardManager.OnPrimaryClipChangedListener() {
                @Override
                public void onPrimaryClipChanged() {
                    if (applyingRemote) {
                        applyingRemote = false;
                        lastSeenTimestamp = System.currentTimeMillis();
                        return;
                    }
                    freshness.onPhoneClipboardChanged();
                }
            };
    private volatile boolean applyingRemote;
    private long lastSeenTimestamp = -1;

    public ClipboardController(Activity activity, NvConnection connection) {
        this.activity = activity;
        this.connection = connection;
        this.clipboardManager = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        freshness.onSessionStarted();
        clipboardManager.addPrimaryClipChangedListener(localChangeListener);
    }

    public void setConnection(NvConnection connection) {
        this.connection = connection;
    }

    public void onFocusGained() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !clipboardManager.hasPrimaryClip()) {
            return;
        }
        // Reading the description does not trigger Android's clipboard-read warning.
        ClipDescription description = clipboardManager.getPrimaryClipDescription();
        if (description == null) {
            return;
        }
        long timestamp = description.getTimestamp();
        if (timestamp > 0 && timestamp > lastSeenTimestamp && !applyingRemote) {
            freshness.onPhoneClipboardChanged();
        }
        lastSeenTimestamp = timestamp;
    }

    public void pasteFromUserAction() {
        pasteFromUserAction(false);
    }

    public void pasteFromUserAction(final boolean physicalCtrlHeld) {
        if (!activity.hasWindowFocus()) {
            Toast.makeText(activity, "Bring SecondDesk to the front to paste", Toast.LENGTH_SHORT).show();
            return;
        }
        final int generation = pasteGeneration.incrementAndGet();
        new Thread(new Runnable() {
            @Override
            public void run() {
                NvConnection conn = connection;
                if (conn == null || generation != pasteGeneration.get() || !activity.hasWindowFocus()) {
                    return;
                }
                if (!freshness.shouldSendPhoneClipboard() || !clipboardManager.hasPrimaryClip()) {
                    sendCtrlV(conn, physicalCtrlHeld);
                    return;
                }

                String text = null;
                byte[] png = null;
                try {
                    ClipData clip = clipboardManager.getPrimaryClip();
                    if (clip != null) {
                        for (int i = 0; i < clip.getItemCount(); i++) {
                            ClipData.Item item = clip.getItemAt(i);
                            if (text == null && item.getText() != null && item.getText().length() != 0) {
                                text = item.getText().toString();
                            }
                            if (png == null && item.getUri() != null) {
                                png = readImageAsPng(item.getUri());
                            }
                        }
                    }
                } catch (Exception e) {
                    sendCtrlV(conn, physicalCtrlHeld);
                    return;
                }
                if (text == null && png == null) {
                    sendCtrlV(conn, physicalCtrlHeld);
                    return;
                }

                boolean nativeSent = MoonBridge.isClipboardNegotiated() &&
                        MoonBridge.sendClipboardSnapshot(text, png);
                if (!nativeSent && text != null) {
                    conn.sendUtf8Text(text);
                    freshness.onPhoneClipboardSent();
                    return; // Typed text is the whole fallback. Never paste a second time.
                }
                if (!nativeSent) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(activity, "This host cannot receive clipboard images", Toast.LENGTH_SHORT).show();
                        }
                    });
                    return;
                }

                freshness.onPhoneClipboardSent();
                // Clipboard v1 has no apply acknowledgement. Give the encrypted
                // control transfer a short fixed head start before Ctrl+V.
                final NvConnection pasteConnection = conn;
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (generation == pasteGeneration.get()) {
                            sendCtrlV(pasteConnection, physicalCtrlHeld);
                        }
                    }
                }, 150);
            }
        }, "Clipboard paste").start();
    }

    private static void sendCtrlV(NvConnection conn, boolean physicalCtrlHeld) {
        if (!physicalCtrlHeld) {
            conn.sendKeyboardInput((short) 0x11, KeyboardPacket.KEY_DOWN,
                    KeyboardPacket.MODIFIER_CTRL, (byte) 0);
        }
        conn.sendKeyboardInput((short) 0x56, KeyboardPacket.KEY_DOWN,
                KeyboardPacket.MODIFIER_CTRL, (byte) 0);
        conn.sendKeyboardInput((short) 0x56, KeyboardPacket.KEY_UP,
                KeyboardPacket.MODIFIER_CTRL, (byte) 0);
        if (!physicalCtrlHeld) {
            conn.sendKeyboardInput((short) 0x11, KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
        }
    }

    private byte[] readImageAsPng(Uri uri) throws IOException {
        // This method is called only from the clipboard worker, never the UI thread.
        try (InputStream input = activity.getContentResolver().openInputStream(uri)) {
            if (input == null) {
                throw new IOException("No clipboard image stream");
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (bytes.size() + read > MAX_LOCAL_IMAGE_BYTES) {
                    throw new IOException("Clipboard image too large");
                }
                bytes.write(buffer, 0, read);
            }
            byte[] encoded = bytes.toByteArray();
            Bitmap bitmap = BitmapFactory.decodeByteArray(encoded, 0, encoded.length);
            if (bitmap == null) {
                throw new IOException("Unsupported clipboard image");
            }
            try {
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, png)) {
                    throw new IOException("Clipboard image encoding failed");
                }
                return png.toByteArray();
            } finally {
                bitmap.recycle();
            }
        }
    }

    @Override
    public void hostClipboardChanged() {
        freshness.onHostClipboardReceived();
    }

    @Override
    public void clipboardReceived(final String text, final byte[] image, final String mimeType) {
        // Every host format, including an unusable one, wins over older phone content.
        freshness.onHostClipboardReceived();
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Uri imageUri = image == null ? null : ClipboardContentProvider.publish(activity, image, mimeType);
                    ArrayList<String> mimeTypes = new ArrayList<>();
                    if (text != null) {
                        mimeTypes.add(ClipDescription.MIMETYPE_TEXT_PLAIN);
                    }
                    if (imageUri != null) {
                        mimeTypes.add(mimeType);
                    }
                    ClipData clip;
                    applyingRemote = true;
                    if (text != null) {
                        clip = new ClipData(new ClipDescription("Remote clipboard",
                                mimeTypes.toArray(new String[0])), new ClipData.Item(text));
                        if (imageUri != null) {
                            clip.addItem(new ClipData.Item(imageUri));
                        }
                    }
                    else {
                        // An image-only clipboard must not acquire a leading empty text item.
                        clip = new ClipData(new ClipDescription("Remote clipboard",
                                mimeTypes.toArray(new String[0])), new ClipData.Item(imageUri));
                    }
                    lastSeenTimestamp = System.currentTimeMillis();
                    clipboardManager.setPrimaryClip(clip);
                } catch (Exception e) {
                    applyingRemote = false;
                    lastSeenTimestamp = System.currentTimeMillis();
                    Toast.makeText(activity, "Remote clipboard could not be applied", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    public void close() {
        pasteGeneration.incrementAndGet();
        handler.removeCallbacksAndMessages(null);
        clipboardManager.removePrimaryClipChangedListener(localChangeListener);
    }
}
