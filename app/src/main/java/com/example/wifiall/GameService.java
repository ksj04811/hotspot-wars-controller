package com.example.wifiall;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TrafficStats;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;

import java.util.Properties;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class GameService extends Service {
    private static final String CHANNEL = "controller_game";
    private static final int NOTIFICATION_ID = 10;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            sampleAndSend();
            handler.postDelayed(this, 1000);
        }
    };
    private WifiManager wifiManager;
    private LocationManager locationManager;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback wifiCallback;
    private final Map<Network, String> networkNames = new HashMap<>();
    private final Map<Network, String> networkInterfaces = new HashMap<>();
    private long previousTotal = -1;
    private long previousMobile = -1;
    private long pendingDevice;
    private long pendingMobile;
    private final LinkedHashMap<String, Long> pendingWifi = new LinkedHashMap<>();
    private String previousWifiSsid = "";
    private String previousWifiInterface = "";
    private long previousWifi = -1;
    private boolean sending;

    @Override
    public void onCreate() {
        super.onCreate();
        wifiManager = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        connectivityManager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "경기 상태 집계", NotificationManager.IMPORTANCE_LOW));
    }

    private void registerWifiCallback() {
        if (wifiCallback != null || Build.VERSION.SDK_INT < 31 || connectivityManager == null
                || locationManager == null || !locationManager.isLocationEnabled()
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        wifiCallback = new ConnectivityManager.NetworkCallback(
                ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                if (capabilities.getTransportInfo() instanceof WifiInfo) {
                    String name = ((WifiInfo) capabilities.getTransportInfo()).getSSID();
                    networkNames.put(network, unquoteSsid(name));
                }
            }

            @Override
            public void onLinkPropertiesChanged(Network network, LinkProperties properties) {
                networkInterfaces.put(network, properties.getInterfaceName());
            }

            @Override
            public void onLost(Network network) {
                networkNames.remove(network);
                networkInterfaces.remove(network);
            }
        };
        try {
            connectivityManager.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifiCallback, handler);
        } catch (SecurityException | IllegalArgumentException e) {
            wifiCallback = null;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (GamePrefs.token(this).isEmpty()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification notification = notification("경기 상태를 집계하고 있습니다.");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        handler.removeCallbacks(loop);
        handler.post(loop);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(loop);
        if (wifiCallback != null && connectivityManager != null) {
            connectivityManager.unregisterNetworkCallback(wifiCallback);
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void sampleAndSend() {
        if (GamePrefs.token(this).isEmpty()) {
            stopSelf();
            return;
        }
        registerWifiCallback();
        String ssid = connectedSsid();
        int rssi = -127;
        if (!ssid.isEmpty()) {
            try {
                WifiInfo info = wifiManager.getConnectionInfo();
                rssi = info == null ? -127 : info.getRssi();
            } catch (SecurityException ignored) {
                ssid = "";
            }
        }
        int bars = ssid.isEmpty() || rssi <= -120 ? 0 : NetworkItem.barsFromRssi(rssi);

        long total = counter(TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes());
        long mobile = counter(TrafficStats.getMobileRxBytes(), TrafficStats.getMobileTxBytes());
        // Attribute bytes only to the connected Wi-Fi interface. A changed SSID or
        // interface makes the interval ambiguous, so start a new baseline.
        String wifiInterface = wifiInterfaceForSsid(ssid);
        long wifi = Build.VERSION.SDK_INT >= 31 && !wifiInterface.isEmpty()
                ? counter(TrafficStats.getRxBytes(wifiInterface), TrafficStats.getTxBytes(wifiInterface)) : -1;
        if (wifi >= 0 && previousWifi >= 0 && wifi >= previousWifi
                && ssid.equals(previousWifiSsid) && wifiInterface.equals(previousWifiInterface)) {
            long delta = wifi - previousWifi;
            if (delta > 0) pendingWifi.merge(ssid, delta, Long::sum);
        }
        previousWifi = wifi;
        previousWifiSsid = ssid;
        previousWifiInterface = wifiInterface;
        if (total >= 0 && previousTotal >= 0 && total >= previousTotal) {
            pendingDevice += total - previousTotal;
        }
        if (mobile >= 0 && previousMobile >= 0 && mobile >= previousMobile) {
            pendingMobile += mobile - previousMobile;
        }
        previousTotal = total;
        previousMobile = mobile;
        GamePrefs.get(this).edit()
                .putString("liveSsid", ssid)
                .putInt("liveBars", bars)
                .putInt("liveRssi", rssi)
                .putBoolean("wifiMeterAvailable", wifi >= 0)
                .apply();

        if (sending) return;
        sending = true;
        long sendDevice = Math.min(pendingDevice, 1_000_000_000L);
        long sendMobile = Math.min(pendingMobile, 1_000_000_000L);
        Map.Entry<String, Long> pending = pendingWifi.entrySet().stream().findFirst().orElse(null);
        String trafficSsid = pending == null ? "" : pending.getKey();
        long sendWifi = pending == null ? 0 : Math.min(pending.getValue(), 1_000_000_000L);
        String sendSsid = ssid;
        boolean hasOlderNetworkTraffic = pendingWifi.keySet().stream()
                .anyMatch(name -> !name.equals(sendSsid));
        int sendBars = hasOlderNetworkTraffic ? 0 : bars;
        String token = GamePrefs.token(this);
        executor.execute(() -> {
            try {
                Properties response = GameClient.call(this, "/api/tick", GameClient.form(
                        "token", token,
                        "ssid", sendSsid,
                        "bars", Integer.toString(sendBars),
                        "deviceDelta", Long.toString(sendDevice),
                        "mobileDelta", Long.toString(sendMobile),
                        "trafficSsid", trafficSsid,
                        "wifiDelta", Long.toString(sendWifi)));
                boolean stopAttack = Boolean.parseBoolean(response.getProperty("disconnectRequired", "false"));
                boolean stopHotspot = "home".equals(GamePrefs.get(this).getString("role", ""))
                        && "true".equals(response.getProperty("configured"))
                        && "0".equals(response.getProperty("team."
                        + GamePrefs.get(this).getInt("team", 0) + ".health"));
                handler.post(() -> {
                    pendingDevice = Math.max(0, pendingDevice - sendDevice);
                    pendingMobile = Math.max(0, pendingMobile - sendMobile);
                    if (sendWifi > 0) {
                        long remaining = Math.max(0, pendingWifi.getOrDefault(trafficSsid, 0L) - sendWifi);
                        if (remaining == 0) pendingWifi.remove(trafficSsid);
                        else pendingWifi.put(trafficSsid, remaining);
                    }
                    sending = false;
                    GamePrefs.get(this).edit()
                            .putBoolean("serverOnline", true)
                            .putBoolean("disconnectRequired", stopAttack)
                            .apply();
                    if (stopAttack) updateNotification("공격 용량 소진 · Wi‑Fi 연결을 종료하세요.");
                    else if (stopHotspot) updateNotification("본진 체력 소진 · 핫스팟을 종료하세요.");
                });
            } catch (Exception e) {
                handler.post(() -> {
                    sending = false;
                    GamePrefs.get(this).edit().putBoolean("serverOnline", false).apply();
                });
            }
        });
    }

    @SuppressWarnings("deprecation")
    private String connectedSsid() {
        if (wifiManager == null || locationManager == null || !locationManager.isLocationEnabled()
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return "";
        }
        try {
            WifiInfo info = wifiManager.getConnectionInfo();
            if (info == null || info.getNetworkId() == -1) return "";
            String value = info.getSSID();
            if (value == null || value.equals(WifiManager.UNKNOWN_SSID)) return "";
            if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                return value.substring(1, value.length() - 1);
            }
            return value;
        } catch (SecurityException e) {
            return "";
        }
    }

    private static long counter(long rx, long tx) {
        return rx < 0 || tx < 0 ? -1 : rx + tx;
    }

    private String wifiInterfaceForSsid(String ssid) {
        if (ssid.isEmpty()) return "";
        for (Map.Entry<Network, String> entry : networkNames.entrySet()) {
            if (ssid.equals(entry.getValue())) {
                String name = networkInterfaces.get(entry.getKey());
                if (name != null) return name;
            }
        }
        return "";
    }

    private static String unquoteSsid(String value) {
        if (value == null || value.equals(WifiManager.UNKNOWN_SSID)) return "";
        return value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")
                ? value.substring(1, value.length() - 1) : value;
    }

    private void updateNotification(String message) {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.notify(NOTIFICATION_ID, notification(message));
    }

    private Notification notification(String message) {
        Intent intent = new Intent(this, ControllerActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_controller)
                .setContentTitle("핫스팟 워즈")
                .setContentText(message)
                .setContentIntent(pending)
                .setOngoing(true)
                .build();
    }
}
