package com.limelight.productivity;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;

public final class TailscaleHelper {
    private static final String TAILSCALE_PACKAGE = "com.tailscale.ipn";

    private TailscaleHelper() {}

    public static boolean isVpnActive(Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network[] networks = manager.getAllNetworks();
            if (networks != null) {
                for (Network network : networks) {
                    NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
                    if (capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                        return true;
                    }
                }
            }
        }
        else {
            NetworkInfo info = manager.getNetworkInfo(ConnectivityManager.TYPE_VPN);
            return info != null && info.isConnected();
        }
        return false;
    }

    public static boolean openTailscale(Activity activity) {
        Intent launch = activity.getPackageManager().getLaunchIntentForPackage(TAILSCALE_PACKAGE);
        try {
            if (launch != null) {
                activity.startActivity(launch);
            }
            else {
                activity.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=" + TAILSCALE_PACKAGE)));
            }
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }
}
