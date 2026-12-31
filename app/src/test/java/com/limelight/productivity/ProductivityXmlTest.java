package com.limelight.productivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.List;

public class ProductivityXmlTest {
    @Test
    public void parsesPinnedGeometryAndMapsNegativeDesktopOrigin() throws Exception {
        String xml = "<root><ProductivityDisplay><Name>\\\\.\\DISPLAY2</Name>" +
                "<X>-1920</X><Y>100</Y><Width>1920</Width><Height>1080</Height>" +
                "<DesktopX>-1920</DesktopX><DesktopY>100</DesktopY>" +
                "<DesktopWidth>3840</DesktopWidth><DesktopHeight>1180</DesktopHeight>" +
                "</ProductivityDisplay></root>";
        DisplayInfo display = ProductivityXml.parsePinnedDisplay(xml);
        assertEquals("\\\\.\\DISPLAY2", display.name);
        int[] topLeft = display.mapMouse(0, 0, 1920, 1080);
        assertEquals(0, topLeft[0]);
        assertEquals(0, topLeft[1]);
        int[] bottomRight = display.mapMouse(1920, 1080, 1920, 1080);
        assertEquals(1920, bottomRight[0]);
        assertEquals(1080, bottomRight[1]);
    }

    @Test
    public void missingAssignmentKeepsStockHostCoordinates() throws Exception {
        assertNull(ProductivityXml.parsePinnedDisplay("<root><gamesession>1</gamesession></root>"));
    }

    @Test
    public void parsesActiveDisplaysAndUnknownElements() throws Exception {
        String xml = "<root status_code=\"200\">" +
                "<Display><Name>one</Name><Active>1</Active><FriendlyName>Studio</FriendlyName>" +
                "<X>0</X><Y>0</Y><Width>1920</Width><Height>1080</Height><Primary>1</Primary>" +
                "<Rotation>0</Rotation><Future>ignored</Future></Display>" +
                "<Display><Name>inactive</Name><Active>0</Active><X>0</X><Y>0</Y>" +
                "<Width>1</Width><Height>1</Height></Display></root>";
        List<DisplayInfo> displays = ProductivityXml.parseDisplayList(xml);
        assertEquals(1, displays.size());
        assertEquals("Studio", displays.get(0).friendlyName);
        assertTrue(displays.get(0).primary);
        assertTrue(ProductivityXml.isRetryableDisplayListStatus(503));
        assertTrue(ProductivityXml.hidesDisplayPicker(404));
        assertTrue(ProductivityXml.hidesDisplayPicker(403));
    }

    @Test
    public void malformedPinnedFieldsNeverFailLaunch() {
        assertNull(ProductivityXml.parsePinnedDisplay("not XML"));
        assertNull(ProductivityXml.parsePinnedDisplay(
                "<root><ProductivityDisplay><Name>two</Name></ProductivityDisplay></root>"));
    }

    @Test(expected = IOException.class)
    public void malformedDisplayHidesPicker() throws Exception {
        ProductivityXml.parseDisplayList("<root><Display><Name>bad</Name>" +
                "<X>0</X><Y>0</Y><Width>zero</Width><Height>1080</Height>" +
                "</Display></root>");
    }

    @Test(expected = IOException.class)
    public void entityDeclarationsAreRejected() throws Exception {
        ProductivityXml.parseDisplayList("<!DOCTYPE root [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>" +
                "<root>&xxe;</root>");
    }
}
