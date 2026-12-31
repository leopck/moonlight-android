package com.limelight.productivity;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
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
    private volatile NvConnection connection;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicInteger pasteGeneration = new AtomicInteger();

    public ClipboardController(Activity activity, NvConnection connection) {
        this.activity = activity;
        this.connection = connection;
    }

    public void setConnection(NvConnection connection) {
        this.connection = connection;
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
        String text = null;
        byte[] png = null;
        ClipboardManager manager = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        try {
            ClipData clip = manager.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                ClipData.Item item = clip.getItemAt(0);
                CharSequence clipboardText = item.getText();
                if (clipboardText != null) {
                    text = clipboardText.toString();
                }
                Uri uri = item.getUri();
                if (uri != null) {
                    png = readImageAsPng(uri);
                }
            }
        } catch (Exception e) {
            Toast.makeText(activity, "Clipboard could not be read", Toast.LENGTH_SHORT).show();
            return;
        }

        if (text == null && png == null) {
            Toast.makeText(activity, "Clipboard has no text or image", Toast.LENGTH_SHORT).show();
            return;
        }

        final String clipboardText = text;
        final byte[] clipboardPng = png;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final NvConnection conn = connection;
                if (conn == null || generation != pasteGeneration.get()) {
                    return;
                }
                boolean nativeSent = false;
                if (MoonBridge.isClipboardNegotiated()) {
                    nativeSent = MoonBridge.sendClipboardSnapshot(clipboardText, clipboardPng);
                }
                if (!nativeSent && clipboardText != null) {
                    conn.sendUtf8Text(clipboardText);
                }
                if (!nativeSent && clipboardText == null) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(activity, "This host cannot receive clipboard images", Toast.LENGTH_SHORT).show();
                        }
                    });
                    return;
                }

                // There is no apply acknowledgement in clipboard v1. Give the
                // encrypted control transfer a short fixed head start before Ctrl+V.
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (generation == pasteGeneration.get()) {
                            if (!physicalCtrlHeld) {
                                conn.sendKeyboardInput((short) 0x11, KeyboardPacket.KEY_DOWN,
                                        KeyboardPacket.MODIFIER_CTRL, (byte) 0);
                            }
                            conn.sendKeyboardInput((short) 0x56, KeyboardPacket.KEY_DOWN,
                                    KeyboardPacket.MODIFIER_CTRL, (byte) 0);
                            conn.sendKeyboardInput((short) 0x56, KeyboardPacket.KEY_UP,
                                    KeyboardPacket.MODIFIER_CTRL, (byte) 0);
                            if (!physicalCtrlHeld) {
                                conn.sendKeyboardInput((short) 0x11, KeyboardPacket.KEY_UP,
                                        (byte) 0, (byte) 0);
                            }
                        }
                    }
                }, 150);
            }
        }, "Clipboard paste").start();
    }

    private byte[] readImageAsPng(Uri uri) throws IOException {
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
    public void clipboardReceived(final String text, final byte[] image, final String mimeType) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    ArrayList<String> mimeTypes = new ArrayList<>();
                    if (text != null) {
                        mimeTypes.add(ClipDescription.MIMETYPE_TEXT_PLAIN);
                    }
                    if (image != null) {
                        mimeTypes.add(mimeType);
                    }
                    ClipData clip = new ClipData(new ClipDescription("Remote clipboard",
                            mimeTypes.toArray(new String[0])), new ClipData.Item(text == null ? "" : text));
                    if (image != null) {
                        Uri uri = ClipboardContentProvider.publish(activity, image, mimeType);
                        clip.addItem(new ClipData.Item(uri));
                    }
                    ClipboardManager manager = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    manager.setPrimaryClip(clip);
                } catch (Exception e) {
                    Toast.makeText(activity, "Remote clipboard could not be applied", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    public void close() {
        pasteGeneration.incrementAndGet();
        handler.removeCallbacksAndMessages(null);
    }
}
