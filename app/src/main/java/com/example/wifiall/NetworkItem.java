package com.example.wifiall;

import android.net.wifi.ScanResult;

import java.util.Locale;

final class NetworkItem {
    enum Security {
        OPEN("개방형"),
        OWE("향상된 개방형"),
        WPA2("WPA2 개인용"),
        WPA3("WPA3 개인용"),
        WPA2_WPA3("WPA2/WPA3 개인용"),
        ENTERPRISE("기업용 인증"),
        WEP("WEP"),
        OTHER("기타 보안");

        final String label;

        Security(String label) {
            this.label = label;
        }
    }

    final ScanResult scan;
    final String ssid;
    final String bssid;
    final Security security;
    final int bars;

    NetworkItem(ScanResult scan) {
        this.scan = scan;
        this.ssid = scan.SSID == null ? "" : scan.SSID;
        this.bssid = scan.BSSID == null ? "" : scan.BSSID;
        this.security = securityFromCapabilities(scan.capabilities);
        this.bars = barsFromRssi(scan.level);
    }

    String displayName() {
        return ssid.isEmpty() ? "숨겨진 네트워크" : ssid;
    }

    String bandLabel() {
        int mhz = scan.frequency;
        if (mhz >= 2400 && mhz < 2500) return "2.4 GHz";
        if (mhz >= 4900 && mhz < 5925) return "5 GHz";
        if (mhz >= 5925 && mhz < 7125) return "6 GHz";
        if (mhz >= 57000 && mhz < 71000) return "60 GHz";
        return mhz + " MHz";
    }

    boolean supportsDirectConnection() {
        if (ssid.isEmpty()) return false;
        return security == Security.OPEN
                || security == Security.OWE
                || security == Security.WPA2
                || security == Security.WPA3
                || security == Security.WPA2_WPA3;
    }

    boolean needsPassword() {
        return security == Security.WPA2
                || security == Security.WPA3
                || security == Security.WPA2_WPA3;
    }

    static int barsFromRssi(int rssi) {
        if (rssi >= -60) return 4;
        if (rssi >= -70) return 3;
        if (rssi >= -80) return 2;
        return 1;
    }

    static Security securityFromCapabilities(String capabilities) {
        String caps = capabilities == null ? "" : capabilities.toUpperCase(Locale.ROOT);
        if (caps.contains("EAP") || caps.contains("SUITE_B") || caps.contains("802.1X")) {
            return Security.ENTERPRISE;
        }
        if (caps.contains("WEP")) return Security.WEP;
        if (caps.contains("WAPI") || caps.contains("DPP")) return Security.OTHER;
        if (caps.contains("SAE") && caps.contains("PSK")) return Security.WPA2_WPA3;
        if (caps.contains("SAE")) return Security.WPA3;
        if (caps.contains("PSK")) return Security.WPA2;
        if (caps.contains("OWE")) return Security.OWE;
        if (caps.contains("RSN") || caps.contains("WPA") || caps.contains("OSEN")) return Security.OTHER;
        return Security.OPEN;
    }
}
