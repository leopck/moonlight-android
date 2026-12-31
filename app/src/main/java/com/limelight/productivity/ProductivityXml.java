package com.limelight.productivity;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ProductivityXml {
    private static final Set<String> DISPLAY_FIELDS = new HashSet<>();
    static {
        String[] fields = { "Name", "FriendlyName", "Active", "X", "Y", "Width", "Height", "Primary",
                "DesktopX", "DesktopY", "DesktopWidth", "DesktopHeight" };
        java.util.Collections.addAll(DISPLAY_FIELDS, fields);
    }

    private ProductivityXml() {}

    private static XmlPullParser parser(String xml) throws XmlPullParserException {
        XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
        XmlPullParser parser = factory.newPullParser();
        parser.setInput(new StringReader(xml));
        return parser;
    }

    private static Map<String, String> readDisplayFields(XmlPullParser parser, String wrapper)
            throws XmlPullParserException, IOException {
        HashMap<String, String> values = new HashMap<>();
        int depth = 1;
        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.DOCDECL) {
                throw new IOException("DTD in productivity XML");
            }
            if (event == XmlPullParser.START_TAG) {
                String name = parser.getName();
                if (depth == 1 && DISPLAY_FIELDS.contains(name)) {
                    values.put(name, parser.nextText());
                }
                else {
                    depth++;
                }
            }
            else if (event == XmlPullParser.END_TAG) {
                depth--;
                if (depth == 0) {
                    return values;
                }
            }
            else if (event == XmlPullParser.END_DOCUMENT) {
                throw new IOException("Truncated " + wrapper);
            }
        }
    }

    private static Map<String, String> findDisplayElement(XmlPullParser parser, String wanted)
            throws XmlPullParserException, IOException {
        int depth = 0;
        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.DOCDECL) {
                throw new IOException("DTD in productivity XML");
            }
            if (event == XmlPullParser.END_DOCUMENT) {
                return null;
            }
            if (event == XmlPullParser.START_TAG) {
                if (depth == 0) {
                    if (!"root".equals(parser.getName())) {
                        throw new IOException("Invalid productivity XML root");
                    }
                    depth++;
                }
                else if (depth == 1 && wanted.equals(parser.getName())) {
                    return readDisplayFields(parser, wanted);
                }
                else {
                    depth++;
                }
            }
            else if (event == XmlPullParser.END_TAG && depth > 0) {
                depth--;
            }
        }
    }

    private static int integer(Map<String, String> fields, String name) throws IOException {
        try {
            String value = fields.get(name);
            if (value == null) {
                throw new IOException("Missing " + name);
            }
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IOException("Invalid " + name, e);
        }
    }

    private static int optionalInteger(Map<String, String> fields, String name, int fallback)
            throws IOException {
        if (!fields.containsKey(name) || fields.get(name).trim().isEmpty()) {
            return fallback;
        }
        return integer(fields, name);
    }

    private static DisplayInfo makeDisplay(Map<String, String> fields, boolean pinned,
                                           boolean listElement) throws IOException {
        if (!fields.containsKey("Name") || fields.get("Name").isEmpty()) {
            throw new IOException("Missing display name");
        }
        int x = integer(fields, "X");
        int y = integer(fields, "Y");
        int width = integer(fields, "Width");
        int height = integer(fields, "Height");
        int desktopX = pinned ? integer(fields, "DesktopX") : x;
        int desktopY = pinned ? integer(fields, "DesktopY") : y;
        int desktopWidth = pinned ? integer(fields, "DesktopWidth") : width;
        int desktopHeight = pinned ? integer(fields, "DesktopHeight") : height;
        return new DisplayInfo(fields.get("Name"), fields.get("FriendlyName"), x, y, width, height,
                listElement && optionalInteger(fields, "Primary", 0) != 0,
                desktopX, desktopY, desktopWidth, desktopHeight);
    }

    /** An unreadable assignment means stock-host behavior; it never fails the launch. */
    public static DisplayInfo parsePinnedDisplay(String launchXml) {
        try {
            Map<String, String> fields = findDisplayElement(parser(launchXml), "ProductivityDisplay");
            return fields == null ? null : makeDisplay(fields, true, false);
        } catch (XmlPullParserException | IOException | RuntimeException e) {
            return null;
        }
    }

    private static void requireRoot(XmlPullParser parser) throws XmlPullParserException, IOException {
        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.DOCDECL) {
                throw new IOException("DTD in productivity XML");
            }
            if (event == XmlPullParser.START_TAG) {
                if (!"root".equals(parser.getName())) {
                    throw new IOException("Invalid productivity XML root");
                }
                return;
            }
            if (event == XmlPullParser.END_DOCUMENT) {
                throw new IOException("Missing productivity XML root");
            }
        }
    }

    public static List<DisplayInfo> parseDisplayList(String xml) throws IOException {
        try {
            XmlPullParser parser = parser(xml);
            requireRoot(parser);
            ArrayList<DisplayInfo> displays = new ArrayList<>();
            int depth = 1;
            while (depth != 0) {
                int event = parser.next();
                if (event == XmlPullParser.DOCDECL) {
                    throw new IOException("DTD in productivity XML");
                }
                if (event == XmlPullParser.START_TAG) {
                    if (depth == 1 && "Display".equals(parser.getName())) {
                        Map<String, String> fields = readDisplayFields(parser, "Display");
                        String active = fields.get("Active");
                        if (active == null || !"0".equals(active.trim())) {
                            displays.add(makeDisplay(fields, false, true));
                        }
                    }
                    else {
                        depth++;
                    }
                }
                else if (event == XmlPullParser.END_TAG) {
                    depth--;
                }
                else if (event == XmlPullParser.END_DOCUMENT) {
                    throw new IOException("Truncated root");
                }
            }
            return displays;
        } catch (XmlPullParserException e) {
            throw new IOException("Malformed productivity XML", e);
        }
    }

    public static boolean isRetryableDisplayListStatus(int statusCode) {
        return statusCode == 503;
    }

    public static boolean hidesDisplayPicker(int statusCode) {
        return statusCode == 403 || statusCode == 404;
    }
}
