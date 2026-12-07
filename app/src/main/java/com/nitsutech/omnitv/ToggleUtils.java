package com.nitsutech.omnitv;

import android.content.ContentResolver;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;

public class ToggleUtils {

    private static final String TAG = "ToggleUtils";
    private static final String ADB_TLS_SERVICE_TYPE = "_adb-tls-connect._tcp";
    private static volatile String cachedAdbWifiEndpoint = null;

    public interface AdbEndpointCallback {
        void onEndpointResolved(String endpoint);
    }

    public static boolean isGrayscaleEnabled(Context context) {
        try {
            ContentResolver resolver = context.getContentResolver();
            int enabled = Settings.Secure.getInt(resolver, "accessibility_display_daltonizer_enabled", 0);
            int mode = Settings.Secure.getInt(resolver, "accessibility_display_daltonizer", -1);
            return enabled != 0 && mode == 0;
        } catch (Exception e) {
            return false;
        }
    }

    public static void toggleGrayscale(Context context) {
        ContentResolver resolver = context.getContentResolver();
        try {
            boolean active = isGrayscaleEnabled(context);

            if (!active) {
                // Set daltonizer = 0 (Monochromacy / Grayscale) FIRST before setting enabled = 1
                Settings.Secure.putInt(resolver, "accessibility_display_daltonizer", 0);
                Settings.Secure.putInt(resolver, "accessibility_display_daltonizer_enabled", 1);
                Log.d("ToggleUtils", "Grayscale enabled (daltonizer=0, enabled=1)");
            } else {
                Settings.Secure.putInt(resolver, "accessibility_display_daltonizer_enabled", 0);
                Log.d("ToggleUtils", "Grayscale disabled (enabled=0)");
            }
        } catch (SecurityException e) {
            ButtonMappingService.showOsdToast(context, I18n.isSpanish(context) ? "Por favor concede permisos WRITE_SECURE_SETTINGS vía ADB" : "Please grant WRITE_SECURE_SETTINGS permissions via ADB");
            Log.e("ToggleUtils", "SecurityException: WRITE_SECURE_SETTINGS not granted", e);
        }
    }

    public static void setGrayscale(Context context, boolean enable) {
        ContentResolver resolver = context.getContentResolver();
        try {
            if (enable) {
                Settings.Secure.putInt(resolver, "accessibility_display_daltonizer", 0);
                Settings.Secure.putInt(resolver, "accessibility_display_daltonizer_enabled", 1);
                Log.d("ToggleUtils", "Grayscale set to enabled");
            } else {
                Settings.Secure.putInt(resolver, "accessibility_display_daltonizer_enabled", 0);
                Log.d("ToggleUtils", "Grayscale set to disabled (color)");
            }
        } catch (SecurityException e) {
            ButtonMappingService.showOsdToast(context, I18n.isSpanish(context) ? "Por favor concede permisos WRITE_SECURE_SETTINGS vía ADB" : "Please grant WRITE_SECURE_SETTINGS permissions via ADB");
            Log.e("ToggleUtils", "SecurityException: WRITE_SECURE_SETTINGS not granted", e);
        }
    }

    public static boolean isAdbWifiEnabled(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(), "adb_wifi_enabled", 0) != 0;
        } catch (Exception e) {
            return false;
        }
    }

    public static Boolean toggleAdbWifi(Context context) {
        return setAdbWifi(context, !isAdbWifiEnabled(context));
    }

    public static Boolean setAdbWifi(Context context, boolean enable) {
        ContentResolver resolver = context.getContentResolver();
        try {
            if (enable) {
                if (Settings.Global.getInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 0) {
                    Settings.Global.putInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1);
                }
                Settings.Global.putInt(resolver, "adb_wifi_enabled", 1);
                cachedAdbWifiEndpoint = null;
                Log.d(TAG, "ADB Wi-Fi Debug enabled (adb_wifi_enabled=1)");
                return Boolean.TRUE;
            } else {
                Settings.Global.putInt(resolver, "adb_wifi_enabled", 0);
                cachedAdbWifiEndpoint = null;
                Log.d(TAG, "ADB Wi-Fi Debug disabled (adb_wifi_enabled=0)");
                return Boolean.FALSE;
            }
        } catch (SecurityException e) {
            ButtonMappingService.showOsdToast(context, I18n.isSpanish(context)
                    ? "Por favor concede permisos WRITE_SECURE_SETTINGS vía ADB"
                    : "Please grant WRITE_SECURE_SETTINGS permissions via ADB");
            Log.e(TAG, "SecurityException: WRITE_SECURE_SETTINGS not granted", e);
            return null;
        }
    }

    public static String getCachedAdbWifiEndpoint(Context context) {
        if (!isAdbWifiEnabled(context)) {
            cachedAdbWifiEndpoint = null;
            return null;
        }
        if (cachedAdbWifiEndpoint != null && !cachedAdbWifiEndpoint.isEmpty()) {
            return cachedAdbWifiEndpoint;
        }
        return getLocalIpAddress(context);
    }

    public static String getLocalIpAddress(Context context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ConnectivityManager cm = (ConnectivityManager) context.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null) {
                    Network active = cm.getActiveNetwork();
                    LinkProperties lp = active != null ? cm.getLinkProperties(active) : null;
                    if (lp != null) {
                        for (LinkAddress la : lp.getLinkAddresses()) {
                            InetAddress addr = la.getAddress();
                            if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                                return addr.getHostAddress();
                            }
                        }
                    }
                }
            }
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
            WifiManager wm = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                int ip = wm.getConnectionInfo().getIpAddress();
                if (ip != 0) {
                    return String.format(Locale.US, "%d.%d.%d.%d",
                            ip & 0xff, (ip >> 8) & 0xff, (ip >> 16) & 0xff, (ip >> 24) & 0xff);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static Set<String> getAllLocalHostAddresses(Context context) {
        Set<String> addrs = new HashSet<>();
        String primary = getLocalIpAddress(context);
        if (primary != null) addrs.add(primary);
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                    if (!addr.isLoopbackAddress()) {
                        String host = addr.getHostAddress();
                        if (host != null) {
                            int pctIdx = host.indexOf('%');
                            addrs.add(pctIdx > 0 ? host.substring(0, pctIdx) : host);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return addrs;
    }

    public static void resolveAdbWifiEndpointAsync(final Context context, final AdbEndpointCallback callback) {
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        if (!isAdbWifiEnabled(context)) {
            cachedAdbWifiEndpoint = null;
            if (callback != null) mainHandler.post(() -> callback.onEndpointResolved(null));
            return;
        }
        final String localIpv4 = getLocalIpAddress(context);
        final Set<String> localAddrs = getAllLocalHostAddresses(context);
        final NsdManager nsd = (NsdManager) context.getApplicationContext().getSystemService(Context.NSD_SERVICE);
        if (nsd == null || localAddrs.isEmpty()) {
            if (callback != null) mainHandler.post(() -> callback.onEndpointResolved(localIpv4));
            return;
        }

        final Object lock = new Object();
        final boolean[] finished = {false};
        final boolean[] resolving = {false};
        final Queue<NsdServiceInfo> queue = new ArrayDeque<>();
        final NsdManager.DiscoveryListener[] listenerRef = {null};

        final Runnable stopDiscovery = () -> {
            synchronized (lock) {
                if (listenerRef[0] != null) {
                    try {
                        nsd.stopServiceDiscovery(listenerRef[0]);
                    } catch (Exception ignored) {}
                    listenerRef[0] = null;
                }
            }
        };

        final Runnable resolveNext = new Runnable() {
            @Override
            public void run() {
                final NsdServiceInfo next;
                synchronized (lock) {
                    if (finished[0] || resolving[0] || queue.isEmpty()) return;
                    resolving[0] = true;
                    next = queue.poll();
                }
                final Runnable self = this;
                try {
                    nsd.resolveService(next, new NsdManager.ResolveListener() {
                        @Override
                        public void onResolveFailed(NsdServiceInfo serviceInfo, int errorCode) {
                            synchronized (lock) { resolving[0] = false; }
                            self.run();
                        }

                        @Override
                        public void onServiceResolved(NsdServiceInfo serviceInfo) {
                            InetAddress host = serviceInfo.getHost();
                            int port = serviceInfo.getPort();
                            String hostAddr = host != null ? host.getHostAddress() : null;
                            if (hostAddr != null) {
                                int pctIdx = hostAddr.indexOf('%');
                                if (pctIdx > 0) hostAddr = hostAddr.substring(0, pctIdx);
                            }
                            if (hostAddr != null && port > 0 && localAddrs.contains(hostAddr)) {
                                String ip = localIpv4 != null ? localIpv4 : hostAddr;
                                String endpoint = ip + ":" + port;
                                synchronized (lock) {
                                    if (finished[0]) return;
                                    finished[0] = true;
                                    cachedAdbWifiEndpoint = endpoint;
                                }
                                stopDiscovery.run();
                                if (callback != null) mainHandler.post(() -> callback.onEndpointResolved(endpoint));
                                return;
                            }
                            synchronized (lock) { resolving[0] = false; }
                            self.run();
                        }
                    });
                } catch (Exception e) {
                    synchronized (lock) { resolving[0] = false; }
                    self.run();
                }
            }
        };

        NsdManager.DiscoveryListener discoveryListener = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String regType) {}
            @Override public void onDiscoveryStopped(String serviceType) {}
            @Override public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                synchronized (lock) {
                    if (finished[0]) return;
                    finished[0] = true;
                    listenerRef[0] = null;
                }
                if (callback != null) mainHandler.post(() -> callback.onEndpointResolved(localIpv4));
            }
            @Override public void onStopDiscoveryFailed(String serviceType, int errorCode) {}
            @Override public void onServiceLost(NsdServiceInfo serviceInfo) {}
            @Override
            public void onServiceFound(NsdServiceInfo serviceInfo) {
                synchronized (lock) {
                    if (finished[0]) return;
                    queue.add(serviceInfo);
                }
                resolveNext.run();
            }
        };

        synchronized (lock) {
            listenerRef[0] = discoveryListener;
        }
        try {
            nsd.discoverServices(ADB_TLS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener);
        } catch (Exception e) {
            synchronized (lock) {
                finished[0] = true;
                listenerRef[0] = null;
            }
            if (callback != null) mainHandler.post(() -> callback.onEndpointResolved(localIpv4));
            return;
        }

        mainHandler.postDelayed(() -> {
            boolean shouldComplete = false;
            synchronized (lock) {
                if (!finished[0]) {
                    finished[0] = true;
                    shouldComplete = true;
                }
            }
            if (shouldComplete) {
                stopDiscovery.run();
                if (callback != null) callback.onEndpointResolved(cachedAdbWifiEndpoint != null ? cachedAdbWifiEndpoint : localIpv4);
            }
        }, 2000);
    }
}
