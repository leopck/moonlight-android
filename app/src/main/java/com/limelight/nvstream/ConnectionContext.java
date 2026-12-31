package com.limelight.nvstream;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.productivity.DisplayInfo;

import java.security.cert.X509Certificate;

import javax.crypto.SecretKey;

public class ConnectionContext {
    public ConnectionContext() {}

    public ConnectionContext(ConnectionContext other) {
        serverAddress = other.serverAddress;
        httpsPort = other.httpsPort;
        isNvidiaServerSoftware = other.isNvidiaServerSoftware;
        serverCert = other.serverCert;
        preferHttps = other.preferHttps;
        streamConfig = other.streamConfig;
        connListener = other.connListener;
        riKey = other.riKey;
        riKeyId = other.riKeyId;
        serverAppVersion = other.serverAppVersion;
        serverGfeVersion = other.serverGfeVersion;
        serverCodecModeSupport = other.serverCodecModeSupport;
        rtspSessionUrl = other.rtspSessionUrl;
        displayName = other.displayName;
        pinnedDisplay = other.pinnedDisplay;
        displayFallbackAllowed = other.displayFallbackAllowed;
        pairingLost = other.pairingLost;
        sessionEnded = other.sessionEnded;
        negotiatedWidth = other.negotiatedWidth;
        negotiatedHeight = other.negotiatedHeight;
        negotiatedHdr = other.negotiatedHdr;
        negotiatedRemoteStreaming = other.negotiatedRemoteStreaming;
        negotiatedPacketSize = other.negotiatedPacketSize;
        videoCapabilities = other.videoCapabilities;
    }

    public ComputerDetails.AddressTuple serverAddress;
    public int httpsPort;
    public boolean isNvidiaServerSoftware;
    public X509Certificate serverCert;
    public boolean preferHttps;
    public StreamConfiguration streamConfig;
    public NvConnectionListener connListener;
    public SecretKey riKey;
    public int riKeyId;
    
    // This is the version quad from the appversion tag of /serverinfo
    public String serverAppVersion;
    public String serverGfeVersion;
    public int serverCodecModeSupport;

    // This is the sessionUrl0 tag from /resume and /launch
    public String rtspSessionUrl;

    // Empty pins the default monitor. Stock hosts ignore this query parameter.
    public String displayName = "";
    public DisplayInfo pinnedDisplay;
    public boolean displayFallbackAllowed;
    public boolean pairingLost;
    public boolean sessionEnded;
    
    public int negotiatedWidth, negotiatedHeight;
    public boolean negotiatedHdr;

    public int negotiatedRemoteStreaming;
    public int negotiatedPacketSize;

    public int videoCapabilities;
}
