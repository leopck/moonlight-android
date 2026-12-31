package com.limelight.nvstream;

import android.app.ActivityManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.IpPrefix;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.RouteInfo;
import android.os.Build;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.Semaphore;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

import org.xmlpull.v1.XmlPullParserException;

import com.limelight.LimeLog;
import com.limelight.nvstream.av.audio.AudioRenderer;
import com.limelight.nvstream.av.video.VideoDecoderRenderer;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.HostHttpResponseException;
import com.limelight.nvstream.http.LimelightCryptoProvider;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.productivity.DisplayInfo;

public class NvConnection {
    private static final Semaphore connectionAllowed = new Semaphore(1);
    private final LimelightCryptoProvider cryptoProvider;
    private final String uniqueId;
    private final ConnectionContext baseContext;
    private final boolean isMonkey;
    private final Context appContext;
    private volatile Attempt currentAttempt;
    private Attempt preparedAttempt;
    private ComputerDetails.AddressTuple manualAddress;
    private ComputerDetails.AddressTuple localAddress;
    private ComputerDetails.AddressTuple remoteAddress;
    private ComputerDetails.AddressTuple ipv6Address;

    private static final class Attempt {
        final com.limelight.productivity.ConnectionAttemptState state =
                new com.limelight.productivity.ConnectionAttemptState();
        final ConnectionContext context;
        final boolean resumeOnly;
        volatile NvHTTP http;
        volatile Thread thread;

        Attempt(ConnectionContext context, boolean resumeOnly) {
            this.context = context;
            this.resumeOnly = resumeOnly;
        }
    }

    public NvConnection(Context appContext, ComputerDetails.AddressTuple host, int httpsPort, String uniqueId, StreamConfiguration config, LimelightCryptoProvider cryptoProvider, X509Certificate serverCert)
    {
        this(appContext, host, httpsPort, uniqueId, config, cryptoProvider, serverCert, false);
    }

    public NvConnection(Context appContext, ComputerDetails.AddressTuple host, int httpsPort, String uniqueId, StreamConfiguration config, LimelightCryptoProvider cryptoProvider, X509Certificate serverCert, boolean preferHttps)
    {
        this.appContext = appContext;
        this.cryptoProvider = cryptoProvider;
        this.uniqueId = uniqueId;

        this.baseContext = new ConnectionContext();
        this.baseContext.serverAddress = host;
        this.baseContext.httpsPort = httpsPort;
        this.baseContext.streamConfig = config;
        this.baseContext.serverCert = serverCert;
        this.baseContext.preferHttps = preferHttps;
        this.baseContext.riKey = generateRiAesKey();
        this.baseContext.riKeyId = generateRiKeyId();
        this.isMonkey = ActivityManager.isUserAMonkey();
    }

    public void setKnownAddresses(ComputerDetails.AddressTuple manual,
                                  ComputerDetails.AddressTuple local,
                                  ComputerDetails.AddressTuple remote,
                                  ComputerDetails.AddressTuple ipv6) {
        this.manualAddress = manual;
        this.localAddress = local;
        this.remoteAddress = remote;
        this.ipv6Address = ipv6;
    }
    
    private static SecretKey generateRiAesKey() {
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("AES");

            // RI keys are 128 bits
            keyGen.init(128);

            return keyGen.generateKey();
        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
            throw new RuntimeException(e);
        }
    }
    
    private static int generateRiKeyId() {
        return new SecureRandom().nextInt();
    }

    private ConnectionContext currentContext() {
        Attempt attempt = currentAttempt;
        return attempt == null ? baseContext : attempt.context;
    }

    public void setInitialDisplayName(String displayName) {
        baseContext.displayName = displayName == null ? "" : displayName;
        baseContext.displayFallbackAllowed = true;
    }

    public String getDisplayName() {
        return currentContext().displayName;
    }

    public DisplayInfo getPinnedDisplay() {
        return currentContext().pinnedDisplay;
    }

    public String getDisplayList() throws IOException {
        ConnectionContext context = currentContext();
        NvHTTP h = new NvHTTP(context.serverAddress, context.httpsPort, uniqueId,
                context.serverCert, cryptoProvider, context.preferHttps);
        return h.getDisplayList();
    }

    private Attempt newAttempt(String displayName, boolean fallback, boolean resumeOnly) {
        ConnectionContext context = new ConnectionContext(baseContext);
        context.displayName = displayName == null ? "" : displayName;
        context.displayFallbackAllowed = fallback;
        context.pinnedDisplay = null;
        context.rtspSessionUrl = null;
        context.pairingLost = false;
        context.sessionEnded = false;
        context.riKey = generateRiAesKey();
        context.riKeyId = generateRiKeyId();
        baseContext.displayName = context.displayName;
        baseContext.pinnedDisplay = null;
        return new Attempt(context, resumeOnly);
    }

    /** Creates a new token without ever clearing the old token's stopped flag. */
    public synchronized void prepareForResume(String displayName, boolean fallbackIfMissing) {
        preparedAttempt = newAttempt(displayName, fallbackIfMissing, true);
    }

    public boolean wasPairingLost() {
        return currentContext().pairingLost;
    }

    public boolean wasSessionEnded() {
        return currentContext().sessionEnded;
    }

    public void stop() {
        Attempt current = currentAttempt;
        Attempt prepared;
        synchronized (this) {
            prepared = preparedAttempt;
        }
        boolean releaseNativePermit = stopAttempt(current);
        if (prepared != current) {
            releaseNativePermit |= stopAttempt(prepared);
        }

        MoonBridge.interruptConnection();
        synchronized (MoonBridge.class) {
            MoonBridge.stopConnection();
            MoonBridge.cleanupBridge();
        }
        // Start may have completed after stopAttempt() and before the native
        // lock was acquired. Re-check before allowing any replacement attempt.
        releaseNativePermit |= stopAttempt(current);
        if (releaseNativePermit) {
            connectionAllowed.release();
        }
    }

    private static boolean stopAttempt(Attempt attempt) {
        if (attempt == null) {
            return false;
        }
        boolean release = attempt.state.stopAndShouldReleaseNativePermit();
        NvHTTP http = attempt.http;
        if (http != null) {
            http.cancel();
        }
        Thread thread = attempt.thread;
        if (thread != null) {
            thread.interrupt();
        }
        return release;
    }

    private InetAddress resolveServerAddress(ConnectionContext context) throws IOException {
        // Try to find an address that works for this host
        InetAddress[] addrs = InetAddress.getAllByName(context.serverAddress.address);
        for (InetAddress addr : addrs) {
            try (Socket s = new Socket()) {
                s.setSoLinger(true, 0);
                s.connect(new InetSocketAddress(addr, context.serverAddress.port), 1000);
                return addr;
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        // If we made it here, we didn't manage to find a working address. If DNS returned any
        // address, we'll use the first available address and hope for the best.
        if (addrs.length > 0) {
            return addrs[0];
        }
        else {
            throw new IOException("No addresses found for "+context.serverAddress);
        }
    }

    private int detectServerConnectionType(ConnectionContext context) {
        ConnectivityManager connMgr = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network activeNetwork = connMgr.getActiveNetwork();
            if (activeNetwork != null) {
                NetworkCapabilities netCaps = connMgr.getNetworkCapabilities(activeNetwork);
                if (netCaps != null) {
                    if (netCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                            !netCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                        // VPNs are treated as remote connections
                        return StreamConfiguration.STREAM_CFG_REMOTE;
                    }
                    else if (netCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        // Cellular is always treated as remote to avoid any possible
                        // issues with 464XLAT or similar technologies.
                        return StreamConfiguration.STREAM_CFG_REMOTE;
                    }
                }

                // Check if the server address is on-link
                LinkProperties linkProperties = connMgr.getLinkProperties(activeNetwork);
                if (linkProperties != null) {
                    InetAddress serverAddress;
                    try {
                        serverAddress = resolveServerAddress(context);
                    } catch (IOException e) {
                        e.printStackTrace();

                        // We can't decide without being able to resolve the server address
                        return StreamConfiguration.STREAM_CFG_AUTO;
                    }

                    // If the address is in the NAT64 prefix, always treat it as remote
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        IpPrefix nat64Prefix = linkProperties.getNat64Prefix();
                        if (nat64Prefix != null && nat64Prefix.contains(serverAddress)) {
                            return StreamConfiguration.STREAM_CFG_REMOTE;
                        }
                    }

                    for (RouteInfo route : linkProperties.getRoutes()) {
                        // Skip non-unicast routes (which are all we get prior to Android 13)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && route.getType() != RouteInfo.RTN_UNICAST) {
                            continue;
                        }

                        // Find the first route that matches this address
                        if (route.matches(serverAddress)) {
                            // If there's no gateway, this is an on-link destination
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                // We want to use hasGateway() because getGateway() doesn't adhere
                                // to documented behavior of returning null for on-link addresses.
                                if (!route.hasGateway()) {
                                    return StreamConfiguration.STREAM_CFG_LOCAL;
                                }
                            }
                            else {
                                // getGateway() is documented to return null for on-link destinations,
                                // but it actually returns the unspecified address (0.0.0.0 or ::).
                                InetAddress gateway = route.getGateway();
                                if (gateway == null || gateway.isAnyLocalAddress()) {
                                    return StreamConfiguration.STREAM_CFG_LOCAL;
                                }
                            }

                            // We _should_ stop after the first matching route, but for some reason
                            // Android doesn't always report IPv6 routes in descending order of
                            // specificity and metric. To handle that case, we enumerate all matching
                            // routes, assuming that an on-link route will always be preferred.
                        }
                    }
                }
            }
        }
        else {
            NetworkInfo activeNetworkInfo = connMgr.getActiveNetworkInfo();
            if (activeNetworkInfo != null) {
                switch (activeNetworkInfo.getType()) {
                    case ConnectivityManager.TYPE_VPN:
                    case ConnectivityManager.TYPE_MOBILE:
                    case ConnectivityManager.TYPE_MOBILE_DUN:
                    case ConnectivityManager.TYPE_MOBILE_HIPRI:
                    case ConnectivityManager.TYPE_MOBILE_MMS:
                    case ConnectivityManager.TYPE_MOBILE_SUPL:
                    case ConnectivityManager.TYPE_WIMAX:
                        // VPNs and cellular connections are always remote connections
                        return StreamConfiguration.STREAM_CFG_REMOTE;
                }
            }
        }

        // If we can't determine the connection type, let moonlight-common-c decide.
        return StreamConfiguration.STREAM_CFG_AUTO;
    }
    
    private boolean startAppOnAddress(final Attempt attempt) throws XmlPullParserException, IOException
    {
        final ConnectionContext context = attempt.context;
        NvHTTP h = new NvHTTP(context.serverAddress, context.httpsPort, uniqueId, context.serverCert, cryptoProvider, context.preferHttps);
        attempt.http = h;
        try {
        String serverInfo = h.getServerInfo(true);
        
        context.serverAppVersion = h.getServerVersion(serverInfo);
        if (context.serverAppVersion == null) {
            context.connListener.displayMessage("Server version malformed");
            return false;
        }

        ComputerDetails details = h.getComputerDetails(serverInfo);
        learnAddresses(details);
        context.httpsPort = details.httpsPort;
        context.isNvidiaServerSoftware = details.nvidiaServer;

        // May be missing for older servers
        context.serverGfeVersion = h.getGfeVersion(serverInfo);
                
        if (h.getPairState(serverInfo) != PairingManager.PairState.PAIRED) {
            context.pairingLost = true;
            context.connListener.displayMessage("Device not paired with computer");
            return false;
        }

        context.serverCodecModeSupport = (int)h.getServerCodecModeSupport(serverInfo);

        context.negotiatedHdr = (context.streamConfig.getSupportedVideoFormats() & MoonBridge.VIDEO_FORMAT_MASK_10BIT) != 0;
        if ((context.serverCodecModeSupport & 0x20200) == 0 && context.negotiatedHdr) {
            context.connListener.displayTransientMessage("Your PC GPU does not support streaming HDR. The stream will be SDR.");
            context.negotiatedHdr = false;
        }
        
        //
        // Decide on negotiated stream parameters now
        //
        
        // Check for a supported stream resolution
        if ((context.streamConfig.getWidth() > 4096 || context.streamConfig.getHeight() > 4096) &&
                (h.getServerCodecModeSupport(serverInfo) & 0x200) == 0 && context.isNvidiaServerSoftware) {
            context.connListener.displayMessage("Your host PC does not support streaming at resolutions above 4K.");
            return false;
        }
        else if ((context.streamConfig.getWidth() > 4096 || context.streamConfig.getHeight() > 4096) &&
                (context.streamConfig.getSupportedVideoFormats() & ~MoonBridge.VIDEO_FORMAT_MASK_H264) == 0) {
            context.connListener.displayMessage("Your streaming device must support HEVC or AV1 to stream at resolutions above 4K.");
            return false;
        }
        else if (context.streamConfig.getHeight() >= 2160 && !h.supports4K(serverInfo)) {
            // Client wants 4K but the server can't do it
            context.connListener.displayTransientMessage("You must update GeForce Experience to stream in 4K. The stream will be 1080p.");
            
            // Lower resolution to 1080p
            context.negotiatedWidth = 1920;
            context.negotiatedHeight = 1080;
        }
        else {
            // Take what the client wanted
            context.negotiatedWidth = context.streamConfig.getWidth();
            context.negotiatedHeight = context.streamConfig.getHeight();
        }

        // We will perform some connection type detection if the caller asked for it
        if (context.streamConfig.getRemote() == StreamConfiguration.STREAM_CFG_AUTO) {
            context.negotiatedRemoteStreaming = detectServerConnectionType(context);
            context.negotiatedPacketSize =
                    context.negotiatedRemoteStreaming == StreamConfiguration.STREAM_CFG_REMOTE ?
                            1024 : context.streamConfig.getMaxPacketSize();
        }
        else {
            context.negotiatedRemoteStreaming = context.streamConfig.getRemote();
            context.negotiatedPacketSize = context.streamConfig.getMaxPacketSize();
        }
        
        //
        // Video stream format will be decided during the RTSP handshake
        //
        
        NvApp app = context.streamConfig.getApp();
        
        // If the client did not provide an exact app ID, do a lookup with the applist
        if (!context.streamConfig.getApp().isInitialized()) {
            LimeLog.info("Using deprecated app lookup method - Please specify an app ID in your StreamConfiguration instead");
            app = h.getAppByName(context.streamConfig.getApp().getAppName());
            if (app == null) {
                context.connListener.displayMessage("The app " + context.streamConfig.getApp().getAppName() + " is not in GFE app list");
                return false;
            }
        }
        
        // If there's a game running, resume it
        if (h.getCurrentGame(serverInfo) != 0) {
            try {
                if (h.getCurrentGame(serverInfo) == app.getAppId()) {
                    if (!launchAppWithRetry(h, context, "resume", app.getAppId())) {
                        context.connListener.displayMessage("Failed to resume existing session");
                        return false;
                    }
                } else if (attempt.resumeOnly) {
                    context.sessionEnded = true;
                    context.connListener.displayMessage("The session on the PC has ended");
                    return false;
                } else {
                    return quitAndLaunch(h, context);
                }
            } catch (HostHttpResponseException e) {
                if (e.getErrorCode() == 470) {
                    // This is the error you get when you try to resume a session that's not yours.
                    // Because this is fairly common, we'll display a more detailed message.
                    context.connListener.displayMessage("This session wasn't started by this device," +
                            " so it cannot be resumed. End streaming on the original " +
                            "device or the PC itself and try again. (Error code: "+e.getErrorCode()+")");
                    return false;
                }
                else if (e.getErrorCode() == 525) {
                    context.connListener.displayMessage("The application is minimized. Resume it on the PC manually or " +
                            "quit the session and start streaming again.");
                    return false;
                } else {
                    throw e;
                }
            }
            
            LimeLog.info("Resumed existing game session");
            return true;
        }
        else if (!new com.limelight.productivity.SessionStartPolicy().mayLaunch(!attempt.resumeOnly)) {
            context.sessionEnded = true;
            context.connListener.displayMessage("The session on the PC has ended");
            return false;
        }
        else {
            return launchNotRunningApp(h, context);
        }
        } finally {
            attempt.http = null;
        }
    }

    private void learnAddresses(ComputerDetails details) {
        synchronized (this) {
            if (details.localAddress != null) {
                localAddress = details.localAddress;
            }
            if (details.remoteAddress != null) {
                remoteAddress = details.remoteAddress;
            }
            if (details.ipv6Address != null) {
                ipv6Address = details.ipv6Address;
            }
        }
    }

    private java.util.List<ComputerDetails.AddressTuple> getRecoveryCandidates() {
        synchronized (this) {
            return new com.limelight.productivity.RecoveryAddressPolicy().inRecoveryOrder(
                    baseContext.serverAddress, manualAddress, localAddress, remoteAddress, ipv6Address);
        }
    }

    private boolean startApp(final Attempt attempt) throws XmlPullParserException, IOException {
        java.util.List<ComputerDetails.AddressTuple> candidates = attempt.resumeOnly ?
                getRecoveryCandidates() : java.util.Collections.singletonList(attempt.context.serverAddress);
        IOException lastIo = null;
        XmlPullParserException lastXml = null;
        for (ComputerDetails.AddressTuple candidate : candidates) {
            if (attempt.state.isStopped()) {
                return false;
            }
            attempt.context.serverAddress = candidate;
            try {
                if (startAppOnAddress(attempt)) {
                    synchronized (this) {
                        baseContext.serverAddress = attempt.context.serverAddress;
                        baseContext.httpsPort = attempt.context.httpsPort;
                        baseContext.displayName = attempt.context.displayName;
                        baseContext.pinnedDisplay = attempt.context.pinnedDisplay;
                        baseContext.isNvidiaServerSoftware = attempt.context.isNvidiaServerSoftware;
                    }
                    return true;
                }
            } catch (XmlPullParserException e) {
                if (!attempt.resumeOnly) {
                    throw e;
                }
                lastXml = e;
            } catch (IOException e) {
                if (!attempt.resumeOnly) {
                    throw e;
                }
                lastIo = e;
            }
            if (attempt.context.sessionEnded || attempt.context.pairingLost || !attempt.resumeOnly) {
                return false;
            }
        }
        if (lastIo != null) {
            throw lastIo;
        }
        if (lastXml != null) {
            throw lastXml;
        }
        return false;
    }

    private boolean launchAppWithRetry(NvHTTP h, ConnectionContext context, String verb, int appId)
            throws IOException, XmlPullParserException {
        for (int attempt = 0; attempt < 21; attempt++) {
            try {
                return h.launchApp(context, verb, appId, context.negotiatedHdr);
            } catch (HostHttpResponseException e) {
                if (e.getErrorCode() == 503 && attempt < 20) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Interrupted while starting stream", interrupted);
                    }
                }
                else if (e.getErrorCode() == 404 && context.displayFallbackAllowed &&
                        !context.displayName.isEmpty()) {
                    context.displayName = "";
                    context.displayFallbackAllowed = false;
                }
                else if (e.getErrorCode() == 401 || e.getErrorCode() == 403) {
                    context.pairingLost = true;
                    throw e;
                }
                else {
                    throw e;
                }
            } catch (FileNotFoundException e) {
                if (context.displayFallbackAllowed && !context.displayName.isEmpty()) {
                    context.displayName = "";
                    context.displayFallbackAllowed = false;
                }
                else {
                    throw e;
                }
            }
        }
        return false;
    }

    protected boolean quitAndLaunch(NvHTTP h, ConnectionContext context) throws IOException,
            XmlPullParserException {
        try {
            if (!h.quitApp()) {
                context.connListener.displayMessage("Failed to quit previous session! You must quit it manually");
                return false;
            } 
        } catch (HostHttpResponseException e) {
            if (e.getErrorCode() == 599) {
                context.connListener.displayMessage("This session wasn't started by this device," +
                        " so it cannot be quit. End streaming on the original " +
                        "device or the PC itself. (Error code: "+e.getErrorCode()+")");
                return false;
            }
            else {
                throw e;
            }
        }

        return launchNotRunningApp(h, context);
    }
    
    private boolean launchNotRunningApp(NvHTTP h, ConnectionContext context)
            throws IOException, XmlPullParserException {
        // Launch the app since it's not running
        if (!launchAppWithRetry(h, context, "launch", context.streamConfig.getApp().getAppId())) {
            context.connListener.displayMessage("Failed to launch application");
            return false;
        }
        
        LimeLog.info("Launched new game session");
        
        return true;
    }

    private NvConnectionListener listenerFor(final Attempt attempt, final NvConnectionListener listener) {
        return new AttemptConnectionListener(listener, new AttemptConnectionListener.Owner() {
            @Override
            public boolean isCurrent() {
                return currentAttempt == attempt && !attempt.state.isStopped();
            }
        });
    }

    public void start(final AudioRenderer audioRenderer, final VideoDecoderRenderer videoDecoderRenderer, final NvConnectionListener connectionListener)
    {
        final Attempt attempt;
        synchronized (this) {
            attempt = preparedAttempt == null ? newAttempt(baseContext.displayName,
                    baseContext.displayFallbackAllowed, false) : preparedAttempt;
            preparedAttempt = null;
            currentAttempt = attempt;
        }
        Thread thread = new Thread(new Runnable() {
            public void run() {
                attempt.thread = Thread.currentThread();
                final ConnectionContext context = attempt.context;
                context.connListener = listenerFor(attempt, connectionListener);
                context.videoCapabilities = videoDecoderRenderer.getCapabilities();
                boolean started = false;
                try {
                    connectionAllowed.acquire();
                    if (attempt.state.isStopped()) {
                        return;
                    }
                    attempt.state.onPermitAcquired();
                    if (attempt.state.isStopped()) {
                        return;
                    }

                    String appName = context.streamConfig.getApp().getAppName();
                    context.connListener.stageStarting(appName);
                    try {
                        if (!startApp(attempt)) {
                            context.connListener.stageFailed(appName, 0, 0);
                            return;
                        }
                        context.connListener.stageComplete(appName);
                    } catch (HostHttpResponseException e) {
                        e.printStackTrace();
                        context.connListener.displayMessage(e.getMessage());
                        context.connListener.stageFailed(appName, 0, e.getErrorCode());
                        return;
                    } catch (XmlPullParserException | IOException e) {
                        e.printStackTrace();
                        context.connListener.displayMessage(e.getMessage());
                        context.connListener.stageFailed(appName, MoonBridge.ML_PORT_FLAG_TCP_47984 | MoonBridge.ML_PORT_FLAG_TCP_47989, 0);
                        return;
                    }

                    ByteBuffer ib = ByteBuffer.allocate(16);
                    ib.putInt(context.riKeyId);
                    synchronized (MoonBridge.class) {
                        if (!attempt.state.canStartNative()) {
                            return;
                        }
                        MoonBridge.setupBridge(videoDecoderRenderer, audioRenderer, context.connListener);
                        int ret = MoonBridge.startConnection(context.serverAddress.address,
                                context.serverAppVersion, context.serverGfeVersion, context.rtspSessionUrl,
                                context.serverCodecModeSupport,
                                context.negotiatedWidth, context.negotiatedHeight,
                                context.streamConfig.getRefreshRate(), context.streamConfig.getBitrate(),
                                context.negotiatedPacketSize, context.negotiatedRemoteStreaming,
                                context.streamConfig.getAudioConfiguration().toInt(),
                                context.streamConfig.getSupportedVideoFormats(),
                                context.streamConfig.getClientRefreshRateX100(),
                                context.riKey.getEncoded(), ib.array(),
                                context.videoCapabilities,
                                context.streamConfig.getColorSpace(),
                                context.streamConfig.getColorRange());
                        if (ret != 0) {
                            return;
                        }
                        attempt.state.onNativeStarted();
                        started = true;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    context.connListener.stageFailed(context.streamConfig.getApp().getAppName(), 0, 0);
                } finally {
                    if (!started && attempt.state.releasePermit()) {
                        connectionAllowed.release();
                    }
                    attempt.http = null;
                    attempt.thread = null;
                }
            }
        }, "NvConnection start");
        attempt.thread = thread;
        thread.start();
    }
    
    public void sendMouseMove(final short deltaX, final short deltaY)
    {
        if (!isMonkey) {
            MoonBridge.sendMouseMove(deltaX, deltaY);
        }
    }

    public void sendMousePosition(short x, short y, short referenceWidth, short referenceHeight)
    {
        if (!isMonkey) {
            DisplayInfo display = currentContext().pinnedDisplay;
            if (display != null) {
                int[] mapped = display.mapMouse(x & 0xffff, y & 0xffff,
                        referenceWidth & 0xffff, referenceHeight & 0xffff);
                x = (short) mapped[0];
                y = (short) mapped[1];
                referenceWidth = (short) display.desktopWidth;
                referenceHeight = (short) display.desktopHeight;
            }
            MoonBridge.sendMousePosition(x, y, referenceWidth, referenceHeight);
        }
    }

    public void sendMouseMoveAsMousePosition(short deltaX, short deltaY, short referenceWidth, short referenceHeight)
    {
        if (!isMonkey) {
            if (currentContext().pinnedDisplay != null) {
                // Relative input is unchanged by the per-monitor protocol. Avoid
                // the absolute helper, whose reference is one display, not the desktop.
                MoonBridge.sendMouseMove(deltaX, deltaY);
            }
            else {
                MoonBridge.sendMouseMoveAsMousePosition(deltaX, deltaY, referenceWidth, referenceHeight);
            }
        }
    }

    public void sendMouseButtonDown(final byte mouseButton)
    {
        if (!isMonkey) {
            MoonBridge.sendMouseButton(MouseButtonPacket.PRESS_EVENT, mouseButton);
        }
    }
    
    public void sendMouseButtonUp(final byte mouseButton)
    {
        if (!isMonkey) {
            MoonBridge.sendMouseButton(MouseButtonPacket.RELEASE_EVENT, mouseButton);
        }
    }
    
    public void sendControllerInput(final short controllerNumber,
            final short activeGamepadMask, final int buttonFlags,
            final byte leftTrigger, final byte rightTrigger,
            final short leftStickX, final short leftStickY,
            final short rightStickX, final short rightStickY)
    {
        if (!isMonkey) {
            MoonBridge.sendMultiControllerInput(controllerNumber, activeGamepadMask, buttonFlags,
                    leftTrigger, rightTrigger, leftStickX, leftStickY, rightStickX, rightStickY);
        }
    }

    public void sendKeyboardInput(final short keyMap, final byte keyDirection, final byte modifier, final byte flags) {
        if (!isMonkey) {
            MoonBridge.sendKeyboardInput(keyMap, keyDirection, modifier, flags);
        }
    }
    
    public void sendMouseScroll(final byte scrollClicks) {
        if (!isMonkey) {
            MoonBridge.sendMouseHighResScroll((short)(scrollClicks * 120)); // WHEEL_DELTA
        }
    }

    public void sendMouseHScroll(final byte scrollClicks) {
        if (!isMonkey) {
            MoonBridge.sendMouseHighResHScroll((short)(scrollClicks * 120)); // WHEEL_DELTA
        }
    }

    public void sendMouseHighResScroll(final short scrollAmount) {
        if (!isMonkey) {
            MoonBridge.sendMouseHighResScroll(scrollAmount);
        }
    }

    public void sendMouseHighResHScroll(final short scrollAmount) {
        if (!isMonkey) {
            MoonBridge.sendMouseHighResHScroll(scrollAmount);
        }
    }

    public int sendTouchEvent(byte eventType, int pointerId, float x, float y, float pressureOrDistance,
                              float contactAreaMajor, float contactAreaMinor, short rotation) {
        if (!isMonkey) {
            return MoonBridge.sendTouchEvent(eventType, pointerId, x, y, pressureOrDistance,
                    contactAreaMajor, contactAreaMinor, rotation);
        }
        else {
            return MoonBridge.LI_ERR_UNSUPPORTED;
        }
    }

    public int sendPenEvent(byte eventType, byte toolType, byte penButtons, float x, float y,
                            float pressureOrDistance, float contactAreaMajor, float contactAreaMinor,
                            short rotation, byte tilt) {
        if (!isMonkey) {
            return MoonBridge.sendPenEvent(eventType, toolType, penButtons, x, y, pressureOrDistance,
                    contactAreaMajor, contactAreaMinor, rotation, tilt);
        }
        else {
            return MoonBridge.LI_ERR_UNSUPPORTED;
        }
    }

    public int sendControllerArrivalEvent(byte controllerNumber, short activeGamepadMask, byte type,
                                          int supportedButtonFlags, short capabilities) {
        return MoonBridge.sendControllerArrivalEvent(controllerNumber, activeGamepadMask, type, supportedButtonFlags, capabilities);
    }

    public int sendControllerTouchEvent(byte controllerNumber, byte eventType, int pointerId,
                                        float x, float y, float pressure) {
        if (!isMonkey) {
            return MoonBridge.sendControllerTouchEvent(controllerNumber, eventType, pointerId, x, y, pressure);
        }
        else {
            return MoonBridge.LI_ERR_UNSUPPORTED;
        }
    }

    public int sendControllerMotionEvent(byte controllerNumber, byte motionType,
                                         float x, float y, float z) {
        if (!isMonkey) {
            return MoonBridge.sendControllerMotionEvent(controllerNumber, motionType, x, y, z);
        }
        else {
            return MoonBridge.LI_ERR_UNSUPPORTED;
        }
    }

    public void sendControllerBatteryEvent(byte controllerNumber, byte batteryState, byte batteryPercentage) {
        MoonBridge.sendControllerBatteryEvent(controllerNumber, batteryState, batteryPercentage);
    }

    public void sendUtf8Text(final String text) {
        if (!isMonkey) {
            MoonBridge.sendUtf8Text(text);
        }
    }

    public static String findExternalAddressForMdns(String stunHostname, int stunPort) {
        return MoonBridge.findExternalAddressIP4(stunHostname, stunPort);
    }
}
