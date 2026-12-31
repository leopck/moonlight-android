package com.limelight.productivity;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

public final class ProductivityXml {
    private ProductivityXml() {}

    private static Document parse(String xml) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            Document document = factory.newDocumentBuilder().parse(
                    new InputSource(new StringReader(xml)));
            if (document.getDocumentElement() == null ||
                    !"root".equals(document.getDocumentElement().getTagName())) {
                throw new IOException("Invalid productivity XML root");
            }
            return document;
        } catch (ParserConfigurationException e) {
            throw new IOException("Secure XML parser unavailable", e);
        } catch (Exception e) {
            if (e instanceof IOException) {
                throw (IOException) e;
            }
            throw new IOException("Malformed productivity XML", e);
        }
    }

    private static Element directChild(Element parent, String name) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE && name.equals(child.getNodeName())) {
                return (Element) child;
            }
        }
        return null;
    }

    private static String optionalText(Element parent, String name) {
        Element element = directChild(parent, name);
        return element == null ? null : element.getTextContent();
    }

    private static String requiredText(Element parent, String name) throws IOException {
        String value = optionalText(parent, name);
        if (value == null) {
            throw new IOException("Missing " + name);
        }
        return value;
    }

    private static int integer(Element parent, String name) throws IOException {
        try {
            return Integer.parseInt(requiredText(parent, name).trim());
        } catch (NumberFormatException e) {
            throw new IOException("Invalid " + name, e);
        }
    }

    private static int optionalInteger(Element parent, String name, int fallback) throws IOException {
        String text = optionalText(parent, name);
        if (text == null || text.trim().isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IOException("Invalid " + name, e);
        }
    }

    public static DisplayInfo parsePinnedDisplay(String launchXml) throws IOException {
        Element assignment = directChild(parse(launchXml).getDocumentElement(), "ProductivityDisplay");
        if (assignment == null) {
            return null;
        }
        return readDisplay(assignment, false, true);
    }

    public static List<DisplayInfo> parseDisplayList(String xml) throws IOException {
        Element root = parse(xml).getDocumentElement();
        NodeList children = root.getChildNodes();
        ArrayList<DisplayInfo> displays = new ArrayList<>();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE || !"Display".equals(node.getNodeName())) {
                continue;
            }
            DisplayInfo display = readDisplay((Element) node, true, false);
            if (optionalText((Element) node, "Active") == null ||
                    !"0".equals(optionalText((Element) node, "Active").trim())) {
                displays.add(display);
            }
        }
        return displays;
    }

    private static DisplayInfo readDisplay(Element element, boolean listElement,
                                           boolean requireDesktop) throws IOException {
        String name = requiredText(element, "Name");
        if (name.isEmpty()) {
            throw new IOException("Empty display name");
        }
        int x = integer(element, "X");
        int y = integer(element, "Y");
        int width = integer(element, "Width");
        int height = integer(element, "Height");
        if (width <= 0 || height <= 0) {
            throw new IOException("Invalid display size");
        }
        boolean primary = listElement && optionalInteger(element, "Primary", 0) != 0;
        int desktopX = requireDesktop ? integer(element, "DesktopX") : x;
        int desktopY = requireDesktop ? integer(element, "DesktopY") : y;
        int desktopWidth = requireDesktop ? integer(element, "DesktopWidth") : width;
        int desktopHeight = requireDesktop ? integer(element, "DesktopHeight") : height;
        return new DisplayInfo(name, optionalText(element, "FriendlyName"), x, y, width, height,
                primary, desktopX, desktopY, desktopWidth, desktopHeight);
    }

    public static boolean isRetryableDisplayListStatus(int statusCode) {
        return statusCode == 503;
    }

    public static boolean hidesDisplayPicker(int statusCode) {
        return statusCode == 403 || statusCode == 404;
    }
}
