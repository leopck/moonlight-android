package com.limelight.productivity;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

@RunWith(AndroidJUnit4.class)
public class ClipboardProviderInstrumentedTest {
    @Test
    public void clipboardImageIsReadOnlyAndRoundTripsThroughContentUri() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        byte[] png = { (byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a };
        Uri uri = ClipboardContentProvider.publish(context, png, "image/png");
        assertEquals("image/png", context.getContentResolver().getType(uri));
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[32];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            assertArrayEquals(png, output.toByteArray());
        }
        try {
            context.getContentResolver().openOutputStream(uri);
            throw new AssertionError("Clipboard provider must reject writes");
        } catch (java.io.FileNotFoundException expected) {
            // Read permission is deliberately temporary and does not imply write access.
        }
    }

    @Test
    public void pinnedDisplayInputUsesVirtualDesktopReferenceOnDevice() throws Exception {
        DisplayInfo parsed = ProductivityXml.parsePinnedDisplay("<root><ProductivityDisplay>" +
                "<Name>two</Name><X>-1920</X><Y>0</Y><Width>1920</Width><Height>1080</Height>" +
                "<DesktopX>-1920</DesktopX><DesktopY>0</DesktopY>" +
                "<DesktopWidth>3840</DesktopWidth><DesktopHeight>1080</DesktopHeight>" +
                "</ProductivityDisplay></root>");
        assertEquals("two", parsed.name);
        DisplayInfo display = new DisplayInfo("two", "Second", -1920, 0, 1920, 1080,
                false, -1920, 0, 3840, 1080);
        int[] position = display.mapMouse(960, 540, 1920, 1080);
        assertEquals(960, position[0]);
        assertEquals(540, position[1]);
    }
}
