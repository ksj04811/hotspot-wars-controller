package com.example.wifiall;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.net.MacAddress;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.net.wifi.WifiNetworkSuggestion;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int PERMISSION_REQUEST = 100;
    private static final int ADD_NETWORK_REQUEST = 101;
    private static final int LOCAL_CONNECT_TIMEOUT_MS = 30_000;
    private static final long SCAN_INTERVAL_MS = 35_000L;
    private static final int INK = 0xFF162D34;
    private static final int MUTED = 0xFF667B82;
    private static final int TEAL = 0xFF087D74;
    private static final int SURFACE = 0xFFF5F7FA;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<NetworkItem> allNetworks = new ArrayList<>();
    private final List<TextView> filterButtons = new ArrayList<>();
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(action)) {
                if (checkAccess(false)) {
                    readResults(intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false));
                }
            } else if (WifiManager.WIFI_STATE_CHANGED_ACTION.equals(action)
                    || LocationManager.MODE_CHANGED_ACTION.equals(action)) {
                if (checkAccess(false)) {
                    readResults(false);
                    requestScan();
                }
            }
        }
    };
    private final Runnable scanLoop = new Runnable() {
        @Override
        public void run() {
            if (checkAccess(false) && localCallback == null) requestScan();
            handler.postDelayed(this, SCAN_INTERVAL_MS);
        }
    };

    private WifiManager wifiManager;
    private ConnectivityManager connectivityManager;
    private LocationManager locationManager;
    private NetworkAdapter adapter;
    private TextView summary;
    private TextView statusText;
    private TextView statusAction;
    private LinearLayout localPanel;
    private TextView localStatus;
    private TextView localAction;
    private TextView emptyText;
    private int selectedFilter = 0;
    private boolean permissionsRequested;
    private boolean receiverRegistered;
    private String pendingNetworkName = "";
    private ConnectivityManager.NetworkCallback localCallback;
    private Network localNetwork;
    private String localNetworkName = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        connectivityManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (savedInstanceState != null) {
            selectedFilter = savedInstanceState.getInt("filter", 0);
            permissionsRequested = savedInstanceState.getBoolean("permissionsRequested", false);
            pendingNetworkName = savedInstanceState.getString("pendingNetworkName", "");
        }
        buildScreen();
        renderNetworks();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("filter", selectedFilter);
        outState.putBoolean("permissionsRequested", permissionsRequested);
        outState.putString("pendingNetworkName", pendingNetworkName);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter();
        filter.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        filter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        filter.addAction(LocationManager.MODE_CHANGED_ACTION);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(receiver, filter);
        }
        receiverRegistered = true;
        handler.removeCallbacks(scanLoop);
        handler.postDelayed(scanLoop, SCAN_INTERVAL_MS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkAccess(true)) {
            readResults(false);
            if (localCallback == null) requestScan();
        }
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(scanLoop);
        if (receiverRegistered) {
            unregisterReceiver(receiver);
            receiverRegistered = false;
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        releaseLocalConnection();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST && checkAccess(false)) {
            readResults(false);
            if (localCallback == null) requestScan();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != ADD_NETWORK_REQUEST) return;
        if (resultCode != RESULT_OK) {
            toast("연결 요청이 취소되었습니다.");
            return;
        }
        ArrayList<Integer> results = data == null ? null
                : data.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST);
        if (results == null || results.isEmpty()) {
            toast(pendingNetworkName + " 저장 요청을 확인했습니다. 연결 상태를 확인하세요.");
            return;
        }
        int code = results.get(0);
        if (code == Settings.ADD_WIFI_RESULT_SUCCESS) {
            toast(pendingNetworkName + " 저장됨 · Android가 연결을 시도합니다.");
        } else if (code == Settings.ADD_WIFI_RESULT_ALREADY_EXISTS) {
            toast(pendingNetworkName + " 이미 저장됨 · Wi-Fi 설정에서 선택하세요.");
            openWifiSettings();
        } else {
            toast("네트워크를 저장하지 못했습니다. 비밀번호와 설정을 확인하세요.");
        }
    }

    private void buildScreen() {
        getWindow().setStatusBarColor(SURFACE);
        getWindow().setNavigationBarColor(SURFACE);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SURFACE);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(0, bars.top, 0, bars.bottom);
            return insets;
        });
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(20), dp(20), dp(20), dp(12));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        TextView eyebrow = text("●  LIVE SCAN", 11, TEAL, true);
        header.addView(eyebrow);

        TextView title = text("근처 Wi‑Fi", 28, INK, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(7);
        header.addView(title, titleParams);

        TextView subtitle = text("휴대폰이 인식한 접속점을 모두 보여줍니다.", 13, MUTED, false);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(-1, -2);
        subtitleParams.topMargin = dp(2);
        header.addView(subtitle, subtitleParams);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams toolbarParams = new LinearLayout.LayoutParams(-1, -2);
        toolbarParams.topMargin = dp(18);
        header.addView(toolbar, toolbarParams);

        summary = text("총 0개 접속점", 14, INK, true);
        toolbar.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));

        TextView refresh = text("↻  새로고침", 13, TEAL, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setPadding(dp(12), dp(8), dp(12), dp(8));
        refresh.setBackground(outline(0xFFFFFFFF, 0xFFD9E6E7, 12));
        refresh.setOnClickListener(view -> {
            if (checkAccess(false)) {
                readResults(false);
                requestScan();
            }
        });
        toolbar.addView(refresh);

        LinearLayout statusPanel = new LinearLayout(this);
        statusPanel.setGravity(Gravity.CENTER_VERTICAL);
        statusPanel.setPadding(dp(14), dp(11), dp(14), dp(11));
        statusPanel.setBackground(outline(0xFFE8F4F2, 0xFFE8F4F2, 12));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(14);
        header.addView(statusPanel, statusParams);

        statusText = text("검색 준비 중", 12, 0xFF315F5A, false);
        statusText.setMaxLines(2);
        statusPanel.addView(statusText, new LinearLayout.LayoutParams(0, -2, 1));

        statusAction = text("", 12, TEAL, true);
        statusAction.setPadding(dp(10), dp(4), 0, dp(4));
        statusAction.setVisibility(View.GONE);
        statusPanel.addView(statusAction);

        localPanel = new LinearLayout(this);
        localPanel.setGravity(Gravity.CENTER_VERTICAL);
        localPanel.setPadding(dp(14), dp(11), dp(14), dp(11));
        localPanel.setBackground(outline(0xFFFFF1DE, 0xFFFFF1DE, 12));
        localPanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams localParams = new LinearLayout.LayoutParams(-1, -2);
        localParams.topMargin = dp(8);
        header.addView(localPanel, localParams);

        localStatus = text("", 12, 0xFF754F1D, false);
        localStatus.setMaxLines(2);
        localPanel.addView(localStatus, new LinearLayout.LayoutParams(0, -2, 1));

        localAction = text("연결 종료", 12, 0xFF754F1D, true);
        localAction.setPadding(dp(10), dp(4), 0, dp(4));
        localAction.setOnClickListener(view -> {
            releaseLocalConnection();
            localPanel.setVisibility(View.GONE);
        });
        localPanel.addView(localAction);

        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        root.addView(filterScroll, new LinearLayout.LayoutParams(-1, dp(58)));
        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        filterRow.setPadding(dp(20), 0, dp(20), 0);
        filterScroll.addView(filterRow);
        for (int i = 0; i <= 4; i++) {
            final int filterValue = i;
            TextView filter = text("", 13, INK, false);
            filter.setGravity(Gravity.CENTER);
            filter.setPadding(dp(15), dp(9), dp(15), dp(9));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) params.leftMargin = dp(8);
            filterRow.addView(filter, params);
            filter.setOnClickListener(view -> {
                selectedFilter = filterValue;
                renderNetworks();
            });
            filterButtons.add(filter);
        }

        FrameLayout listContainer = new FrameLayout(this);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(-1, 0, 1);
        listParams.leftMargin = dp(20);
        listParams.rightMargin = dp(20);
        root.addView(listContainer, listParams);

        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(0xFFEDF1F3));
        list.setDividerHeight(dp(1));
        list.setBackground(outline(0xFFFFFFFF, 0xFFECF0F2, 16));
        list.setClipToOutline(true);
        list.setVerticalScrollBarEnabled(false);
        listContainer.addView(list, new FrameLayout.LayoutParams(-1, -1));
        adapter = new NetworkAdapter(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) ->
                showNetworkDialog(adapter.getItem(position)));

        emptyText = text("검색 결과를 기다리는 중입니다.", 14, MUTED, false);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(dp(24), dp(24), dp(24), dp(24));
        listContainer.addView(emptyText, new FrameLayout.LayoutParams(-1, -1));
        list.setEmptyView(emptyText);

        TextView footer = text("자동 갱신 · 연결은 항목을 선택할 때만 시도합니다.", 11, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(15), dp(13), dp(15), dp(15));
        root.addView(footer, new LinearLayout.LayoutParams(-1, -2));
    }

    private void renderNetworks() {
        int[] counts = new int[5];
        List<NetworkItem> visible = new ArrayList<>();
        for (NetworkItem item : allNetworks) {
            counts[0]++;
            counts[item.bars]++;
            if (selectedFilter == 0 || selectedFilter == item.bars) visible.add(item);
        }
        summary.setText("총 " + counts[0] + "개 접속점");
        for (int i = 0; i <= 4; i++) {
            TextView button = filterButtons.get(i);
            button.setText((i == 0 ? "전체" : i + "칸") + "  " + counts[i]);
            boolean selected = selectedFilter == i;
            button.setTextColor(selected ? 0xFFFFFFFF : INK);
            button.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
            button.setBackground(outline(
                    selected ? TEAL : 0xFFFFFFFF,
                    selected ? TEAL : 0xFFE2E9EC,
                    50));
        }
        adapter.setItems(visible);
        emptyText.setText(allNetworks.isEmpty()
                ? "표시할 Wi‑Fi가 없습니다.\n권한과 기기 설정을 확인하세요."
                : "이 신호 세기에 해당하는 Wi‑Fi가 없습니다.");
    }

    private boolean checkAccess(boolean requestInitially) {
        if (!hasPermissions()) {
            allNetworks.clear();
            renderNetworks();
            boolean settingsOnly = permissionsRequested && permissionPermanentlyDenied();
            showStatus("목록을 보려면 정확한 위치 및 근처 기기 권한이 필요합니다.",
                    settingsOnly ? "앱 권한 설정" : "권한 허용",
                    settingsOnly ? this::openAppSettings : this::requestAccessPermissions);
            if (requestInitially && !permissionsRequested) requestAccessPermissions();
            return false;
        }
        if (locationManager == null || !locationManager.isLocationEnabled()) {
            allNetworks.clear();
            renderNetworks();
            showStatus("기기 위치 기능을 켜야 Wi‑Fi 검색 결과를 읽을 수 있습니다.",
                    "위치 설정", () -> openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            return false;
        }
        if (wifiManager == null || !wifiManager.isWifiEnabled()) {
            allNetworks.clear();
            renderNetworks();
            showStatus("Wi‑Fi를 켜면 주변 접속점을 검색합니다.",
                    "Wi‑Fi 설정", this::openWifiSettings);
            return false;
        }
        return true;
    }

    private boolean hasPermissions() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean permissionPermanentlyDenied() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            return true;
        }
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED
                && !shouldShowRequestPermissionRationale(Manifest.permission.NEARBY_WIFI_DEVICES);
    }

    private void requestAccessPermissions() {
        permissionsRequested = true;
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.NEARBY_WIFI_DEVICES
            }, PERMISSION_REQUEST);
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
            }, PERMISSION_REQUEST);
        }
    }

    private void readResults(boolean freshScan) {
        try {
            List<ScanResult> scans = wifiManager.getScanResults();
            allNetworks.clear();
            if (scans != null) {
                for (ScanResult scan : scans) allNetworks.add(new NetworkItem(scan));
            }
            Collections.sort(allNetworks, (a, b) -> {
                int byStrength = Integer.compare(b.scan.level, a.scan.level);
                if (byStrength != 0) return byStrength;
                int byName = a.displayName().compareToIgnoreCase(b.displayName());
                return byName != 0 ? byName : a.bssid.compareToIgnoreCase(b.bssid);
            });
            renderNetworks();
            String time = new SimpleDateFormat("HH:mm:ss", Locale.KOREA).format(new Date());
            showStatus((freshScan ? "새 검색 완료" : "최근 검색 결과") + " · " + time
                    + " · " + allNetworks.size() + "개 접속점", null, null);
        } catch (SecurityException e) {
            allNetworks.clear();
            renderNetworks();
            showStatus("검색 결과에 접근할 수 없습니다. 정확한 위치 권한을 확인하세요.",
                    "앱 권한 설정", this::openAppSettings);
        }
    }

    @SuppressWarnings("deprecation")
    private void requestScan() {
        try {
            if (wifiManager.startScan()) {
                showStatus("새 Wi‑Fi 검색 중 · 결과가 오면 자동 반영합니다.", null, null);
            } else {
                showStatus("Android가 새 검색을 제한했습니다. 최근 결과를 표시 중입니다.", null, null);
            }
        } catch (SecurityException e) {
            showStatus("검색 요청 권한을 확인하세요.", "앱 권한 설정", this::openAppSettings);
        }
    }

    private void showStatus(String message, String actionLabel, Runnable action) {
        statusText.setText(message);
        if (actionLabel == null || action == null) {
            statusAction.setVisibility(View.GONE);
            statusAction.setOnClickListener(null);
        } else {
            statusAction.setText(actionLabel);
            statusAction.setVisibility(View.VISIBLE);
            statusAction.setOnClickListener(view -> action.run());
        }
    }

    private void showNetworkDialog(NetworkItem item) {
        String details = item.bssid + "\n"
                + item.bandLabel() + " · " + item.scan.level + " dBm · 신호 "
                + item.bars + "칸\n" + item.security.label;
        if (!item.supportsDirectConnection()) {
            new AlertDialog.Builder(this)
                    .setTitle(item.displayName())
                    .setMessage(details + "\n\n이 네트워크는 시스템 Wi‑Fi 설정에서 인증 정보를 입력해 연결하세요.")
                    .setNegativeButton("닫기", null)
                    .setPositiveButton("Wi‑Fi 설정", (dialog, which) -> openWifiSettings())
                    .show();
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(item.displayName())
                .setMessage(details + "\n\n일반 연결은 기기에 Wi‑Fi를 저장합니다. 포획용 로컬 연결은 앱 전체의 인터넷 경로에 강제로 지정하지 않습니다.")
                .setNegativeButton("취소", null)
                .setNeutralButton("로컬 연결", null)
                .setPositiveButton("일반 연결", null);

        EditText passwordInput = null;
        if (item.needsPassword()) {
            LinearLayout inputContainer = new LinearLayout(this);
            inputContainer.setOrientation(LinearLayout.VERTICAL);
            inputContainer.setPadding(dp(24), dp(4), dp(24), 0);
            passwordInput = new EditText(this);
            passwordInput.setHint("Wi‑Fi 비밀번호");
            passwordInput.setSingleLine(true);
            passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            inputContainer.addView(passwordInput, new LinearLayout.LayoutParams(-1, -2));
            builder.setView(inputContainer);
        }

        AlertDialog dialog = builder.create();
        EditText finalPasswordInput = passwordInput;
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                String password = validatedPassword(item, finalPasswordInput);
                if (password != null && launchConnection(item, password)) dialog.dismiss();
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
                String password = validatedPassword(item, finalPasswordInput);
                if (password != null && launchLocalConnection(item, password)) dialog.dismiss();
            });
        });
        dialog.show();
    }

    private String validatedPassword(NetworkItem item, EditText input) {
        if (!item.needsPassword()) return "";
        String password = input.getText().toString();
        if (password.length() < 8 || password.length() > 63) {
            input.setError("비밀번호는 8~63자여야 합니다.");
            return null;
        }
        return password;
    }

    private boolean launchConnection(NetworkItem item, String password) {
        try {
            WifiNetworkSuggestion.Builder builder = new WifiNetworkSuggestion.Builder()
                    .setSsid(item.ssid);
            switch (item.security) {
                case OWE:
                    builder.setIsEnhancedOpen(true);
                    break;
                case WPA3:
                    builder.setWpa3Passphrase(password);
                    break;
                case WPA2:
                case WPA2_WPA3:
                    builder.setWpa2Passphrase(password);
                    break;
                case OPEN:
                    break;
                default:
                    openWifiSettings();
                    return true;
            }
            ArrayList<WifiNetworkSuggestion> networks = new ArrayList<>();
            networks.add(builder.build());
            Intent intent = new Intent(Settings.ACTION_WIFI_ADD_NETWORKS);
            intent.putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, networks);
            pendingNetworkName = item.displayName();
            startActivityForResult(intent, ADD_NETWORK_REQUEST);
            return true;
        } catch (IllegalArgumentException | IllegalStateException e) {
            toast("네트워크 정보나 비밀번호를 확인하세요. 시스템 설정에서도 연결할 수 있습니다.");
            return false;
        } catch (ActivityNotFoundException e) {
            toast("이 기기에서는 시스템 Wi‑Fi 설정으로 연결하세요.");
            openWifiSettings();
            return true;
        } catch (SecurityException e) {
            toast("Wi‑Fi 연결 권한을 확인하세요.");
            return false;
        }
    }

    private boolean launchLocalConnection(NetworkItem item, String password) {
        if (item.bssid.isEmpty()) {
            toast("이 접속점의 BSSID를 확인할 수 없어 로컬 연결할 수 없습니다.");
            return false;
        }
        if (connectivityManager == null) {
            toast("기기의 네트워크 연결 기능을 사용할 수 없습니다.");
            return false;
        }
        try {
            WifiNetworkSpecifier.Builder builder = new WifiNetworkSpecifier.Builder()
                    .setSsid(item.ssid)
                    .setBssid(MacAddress.fromString(item.bssid));
            switch (item.security) {
                case OWE:
                    builder.setIsEnhancedOpen(true);
                    break;
                case WPA3:
                    builder.setWpa3Passphrase(password);
                    break;
                case WPA2:
                case WPA2_WPA3:
                    builder.setWpa2Passphrase(password);
                    break;
                case OPEN:
                    break;
                default:
                    return false;
            }
            NetworkRequest request = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(builder.build())
                    .build();

            releaseLocalConnection();
            localNetworkName = item.displayName();
            localNetwork = null;
            ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    if (localCallback != this) return;
                    localNetwork = network;
                    showLocalStatus(localNetworkName + " 로컬 연결 성공");
                }

                @Override
                public void onUnavailable() {
                    if (localCallback != this) return;
                    String name = localNetworkName;
                    releaseLocalConnection();
                    showLocalStatus(name + " 로컬 연결 실패 또는 승인 시간 초과");
                }

                @Override
                public void onLost(Network network) {
                    if (localCallback != this) return;
                    String name = localNetworkName;
                    releaseLocalConnection();
                    showLocalStatus(name + " 로컬 연결이 끊어졌습니다.");
                }
            };
            localCallback = callback;
            showLocalStatus(localNetworkName + " 연결 요청 중 · Android 확인 화면에서 승인하세요.");
            connectivityManager.requestNetwork(request, callback, handler, LOCAL_CONNECT_TIMEOUT_MS);
            return true;
        } catch (IllegalArgumentException | IllegalStateException e) {
            releaseLocalConnection();
            toast("선택한 접속점 정보나 비밀번호를 확인하세요.");
            return false;
        } catch (SecurityException e) {
            releaseLocalConnection();
            toast("로컬 연결 권한을 확인하세요.");
            return false;
        }
    }

    private void showLocalStatus(String message) {
        localStatus.setText(message);
        localPanel.setVisibility(View.VISIBLE);
        localAction.setText(localCallback == null ? "닫기" : "연결 종료");
    }

    private void releaseLocalConnection() {
        ConnectivityManager.NetworkCallback callback = localCallback;
        localCallback = null;
        localNetwork = null;
        localNetworkName = "";
        if (callback != null && connectivityManager != null) {
            try {
                connectivityManager.unregisterNetworkCallback(callback);
            } catch (IllegalArgumentException ignored) {
                // A timed-out request may already have been released by Android.
            }
        }
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(android.net.Uri.parse("package:" + getPackageName()));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            openSettings(Settings.ACTION_SETTINGS);
        }
    }

    private void openWifiSettings() {
        openSettings(Settings.ACTION_WIFI_SETTINGS);
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (ActivityNotFoundException e) {
            toast("기기 설정 화면을 열 수 없습니다.");
        }
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable outline(int fill, int border, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), border);
        return drawable;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
