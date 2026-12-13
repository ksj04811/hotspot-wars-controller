package com.example.wifiall;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ControllerActivity extends Activity {
    private static final int INK = 0xFF162D34;
    private static final int MUTED = 0xFF667B82;
    private static final int TEAL = 0xFF087D74;
    private static final int SURFACE = 0xFFF5F7FA;
    private static final int PERMISSION_REQUEST = 202;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Runnable refreshLoop = new Runnable() {
        @Override
        public void run() {
            refreshState();
            handler.postDelayed(this, 3000);
        }
    };
    private Properties state = new Properties();
    private boolean requestInFlight;
    private boolean permissionsRequested;
    private ScrollView scroll;
    private LinearLayout content;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (GamePrefs.token(this).isEmpty()) buildJoinScreen();
        else buildDashboard();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!GamePrefs.token(this).isEmpty()) {
            startGameService();
            handler.removeCallbacks(refreshLoop);
            handler.post(refreshLoop);
            if (!permissionsRequested && !hasWifiPermissions()) {
                permissionsRequested = true;
                requestWifiPermissions();
            }
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refreshLoop);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        if (requestCode == PERMISSION_REQUEST && !hasWifiPermissions()) {
            toast("정확한 위치 권한이 없으면 연결된 Wi‑Fi와 충전량을 확인할 수 없습니다.");
        }
    }

    private void buildShell(String subtitle) {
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

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setPadding(dp(20), dp(20), dp(20), dp(14));
        root.addView(heading);
        TextView eyebrow = text("●  CONTROLLER", 11, TEAL, true);
        heading.addView(eyebrow);
        TextView title = text("핫스팟 워즈", 28, INK, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(7);
        heading.addView(title, titleParams);
        TextView sub = text(subtitle, 13, MUTED, false);
        heading.addView(sub);

        status = text("", 12, 0xFF315F5A, false);
        status.setPadding(dp(12), dp(10), dp(12), dp(10));
        status.setBackground(background(0xFFE8F4F2, 12));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.leftMargin = dp(20);
        statusParams.rightMargin = dp(20);
        root.addView(status, statusParams);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(16), dp(20), dp(24));
        scroll.addView(content);
    }

    private void buildJoinScreen() {
        buildShell("경기 참가와 주변 Wi‑Fi 연결");
        status.setText("서버 실행 화면에 표시된 경기 코드와 주소를 입력하세요.");
        EditText server = field(content, "서버 주소", "http://192.168.0.2:8080",
                GamePrefs.server(this), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText code = field(content, "경기 코드", "서버 화면의 6자리 코드", "",
                InputType.TYPE_CLASS_TEXT);
        EditText name = field(content, "내 이름", "참가자 이름", GamePrefs.get(this).getString("name", ""),
                InputType.TYPE_CLASS_TEXT);
        Spinner role = spinner(content, "역할",
                new String[]{"본진 담당자", "행동대원", "거점 담당자"});
        Spinner team = spinner(content, "팀 (거점 담당자는 무시)",
                new String[]{"1팀", "2팀", "3팀", "4팀"});
        Spinner slot = spinner(content, "번호 (본진 담당자는 무시)",
                new String[]{"1번", "2번", "3번"});
        EditText pin = field(content, "거점 담당자 PIN (거점만 입력)",
                "서버 화면의 PIN", "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        addButton(content, "경기 참가", true, () -> {
            String selectedRole = role.getSelectedItemPosition() == 0 ? "home"
                    : role.getSelectedItemPosition() == 1 ? "agent" : "point";
            int selectedTeam = selectedRole.equals("point") ? 0 : team.getSelectedItemPosition() + 1;
            int selectedSlot = selectedRole.equals("home") ? 0 : slot.getSelectedItemPosition() + 1;
            if (selectedRole.equals("point") && selectedSlot > 2) {
                toast("거점 담당자는 1번 또는 2번을 선택하세요.");
                return;
            }
            String address = server.getText().toString().trim();
            Properties input = GameClient.form(
                    "code", code.getText().toString().trim(),
                    "name", name.getText().toString().trim(),
                    "role", selectedRole,
                    "team", Integer.toString(selectedTeam),
                    "slot", Integer.toString(selectedSlot),
                    "pin", pin.getText().toString().trim(),
                    "deviceId", GamePrefs.deviceId(this));
            status.setText("서버에 참가 요청 중…");
            io.execute(() -> {
                try {
                    Properties result = GameClient.call(address, "/api/join", input);
                    runOnUiThread(() -> {
                        GamePrefs.saveSession(this, address,
                                result.getProperty("token", ""),
                                result.getProperty("playerId", ""),
                                name.getText().toString().trim(),
                                selectedRole, selectedTeam, selectedSlot);
                        state = result;
                        buildDashboard();
                        startGameService();
                        handler.removeCallbacks(refreshLoop);
                        handler.post(refreshLoop);
                        if (!permissionsRequested && !hasWifiPermissions()) {
                            permissionsRequested = true;
                            requestWifiPermissions();
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> status.setText("참가 실패 · " + e.getMessage()));
                }
            });
        });
        addButton(content, "주변 Wi‑Fi만 보기", false,
                () -> startActivity(new Intent(this, MainActivity.class)));
    }

    private void buildDashboard() {
        String role = GamePrefs.get(this).getString("role", "");
        String roleLabel = "home".equals(role) ? "본진 담당자"
                : "agent".equals(role) ? "행동대원" : "거점 담당자";
        buildShell(GamePrefs.get(this).getString("name", "") + " · " + roleLabel);
        status.setText("서버 상태 확인 중…");
        renderDashboard();
    }

    private void renderDashboard() {
        if (content == null || GamePrefs.token(this).isEmpty()) return;
        int oldY = scroll.getScrollY();
        content.removeAllViews();
        boolean configured = Boolean.parseBoolean(state.getProperty("configured", "false"));
        String role = GamePrefs.get(this).getString("role", "");
        String id = GamePrefs.playerId(this);
        int team = GamePrefs.get(this).getInt("team", 0);
        String ssid = GamePrefs.get(this).getString("liveSsid", "");
        int bars = GamePrefs.get(this).getInt("liveBars", 0);
        int rssi = GamePrefs.get(this).getInt("liveRssi", -127);

        card(content, "현재 연결",
                (ssid.isEmpty() ? "Wi‑Fi 연결 없음 또는 위치 권한 없음"
                        : ssid + " · " + bars + "칸 · " + rssi + " dBm")
                        + "\nWi‑Fi 누적 집계량: "
                        + formatBytes(longValue("player." + id + ".wifiBytes"))
                        + "\n기기 전체 사용량 추정: "
                        + formatBytes(longValue("player." + id + ".deviceBytes")));
        if (!ssid.isEmpty() && !GamePrefs.get(this).getBoolean("wifiMeterAvailable", false)) {
            card(content, "데이터 자동 집계 대기",
                    "연결된 Wi‑Fi의 사용량을 아직 확인하지 못했습니다. 이 상태에서는 데이터 기반 공격과 교전을 자동 판정할 수 없습니다.");
        }
        addButton(content, "주변 Wi‑Fi 보기·연결", true,
                () -> startActivity(new Intent(this, MainActivity.class)));

        if (!configured) {
            card(content, "경기 설정 대기",
                    "거점 담당자가 팀 이름과 시작 한도·충전 속도를 설정하면 집계를 시작합니다.");
        }

        if ("home".equals(role)) {
            String teamName = state.getProperty("team." + team + ".name", team + "팀");
            card(content, teamName + " 본진",
                    "남은 체력 " + formatBytes(longValue("team." + team + ".health"))
                            + "\n이 기기의 전체 네트워크 사용량 추정: "
                            + formatBytes(longValue("player." + id + ".deviceBytes"))
                            + "\n모바일 데이터 사용량 추정: "
                            + formatBytes(longValue("player." + id + ".mobileBytes"))
                            + "\n위치 사진 추가 한도: "
                            + state.getProperty("team." + team + ".bonusCount", "0") + "/3회");
            card(content, "앱 참가자 연결 보고",
                    roster(teamName, id) + "\n앱이 설치된 참가자가 최근 보고한 연결만 표시합니다. 실제 접속 기기 전체는 기기 핫스팟 설정에서 확인하세요.");
            addButton(content, "핫스팟 설정 열기", false, this::openHotspotSettings);
            if (configured && longValue("team." + team + ".health") == 0) {
                card(content, "본진 함락", "기기 핫스팟을 종료하세요. 앱은 시스템 핫스팟을 강제로 끌 수 없습니다.");
            }
        } else if ("agent".equals(role)) {
            long attack = longValue("player." + id + ".attack");
            card(content, "공격 용량",
                    formatBytes(attack) + " / " + formatBytes(longValue("rule.maxAttack"))
                            + "\n현재 Wi‑Fi 신호에 따라 1초마다 충전됩니다.");
            String ownHotspot = state.getProperty("team." + team + ".name", team + "팀")
                    + "-" + GamePrefs.get(this).getInt("slot", 1);
            card(content, "내 핫스팟의 앱 참가자 연결 보고",
                    roster(ownHotspot, id) + "\n앱이 설치된 참가자가 최근 보고한 연결만 표시합니다. 실제 접속 기기 전체는 기기 핫스팟 설정에서 확인하세요.");
            addButton(content, "핫스팟 설정 열기", false, this::openHotspotSettings);
            if (GamePrefs.get(this).getBoolean("disconnectRequired", false)) {
                card(content, "공격 용량 소진",
                        "상대 본진 연결을 종료하세요. 일반 앱은 Android의 저장된 Wi‑Fi를 강제로 끊을 수 없습니다.");
                addButton(content, "Wi‑Fi 연결 설정 열기", false, this::openWifiSettings);
            }
        } else if ("point".equals(role)) {
            for (int i = 1; i <= 4; i++) {
                StringBuilder body = new StringBuilder();
                body.append("본진 체력 ").append(formatBytes(longValue("team." + i + ".health")));
                body.append(" · 위치 보너스 ").append(state.getProperty("team." + i + ".bonusCount", "0")).append("/3회");
                for (int slot = 1; slot <= 3; slot++) {
                    String agentId = "a" + i + "-" + slot;
                    body.append("\n").append(slot).append("번 ")
                            .append(state.getProperty("player." + agentId + ".name", "미참가"))
                            .append(" · ").append(formatBytes(longValue("player." + agentId + ".attack")));
                }
                card(content, state.getProperty("team." + i + ".name", i + "팀"), body.toString());
            }
            if (!configured) {
                addButton(content, "경기 수치 설정", true, this::showConfigDialog);
            } else {
                card(content, "적용 중인 경기 수치",
                        "본진 시작 " + formatBytes(longValue("rule.health"))
                                + " · 최대 공격 " + formatBytes(longValue("rule.maxAttack"))
                                + "\n4칸 충전 " + formatBytes(longValue("rule.rate")) + "/초"
                                + " · 위치 보너스 " + formatBytes(longValue("rule.bonus")));
                addButton(content, "위치 사진 확인·추가 한도", true, this::showBonusDialog);
                addButton(content, "누락 교전 수동 보정", false, this::showPhotoDialog);
                addButton(content, "수치 수동 조정", false, this::showAdjustDialog);
                addButton(content, "신분 노출 판정", false, this::showRevealDialog);
            }
        }

        if (configured) {
            StringBuilder events = new StringBuilder();
            for (int i = 0; i < 5; i++) {
                String event = state.getProperty("log." + i);
                if (event == null) break;
                if (events.length() > 0) events.append('\n');
                events.append(event);
            }
            if (events.length() > 0) card(content, "최근 판정", events.toString());
        }
        addButton(content, "참가 정보 변경", false, () -> {
            new AlertDialog.Builder(this)
                    .setMessage("이 기기의 참가 정보를 지우고 다른 역할로 참가하시겠습니까?")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("변경", (dialog, which) -> {
                        stopService(new Intent(this, GameService.class));
                        GamePrefs.clearSession(this);
                        handler.removeCallbacks(refreshLoop);
                        state = new Properties();
                        buildJoinScreen();
                    }).show();
        });
        scroll.post(() -> scroll.scrollTo(0, oldY));
    }

    private String roster(String targetSsid, String ownId) {
        StringBuilder result = new StringBuilder();
        long now = System.currentTimeMillis();
        for (int team = 1; team <= 4; team++) {
            resultForPlayer(result, "h" + team, ownId, targetSsid, now);
            for (int slot = 1; slot <= 3; slot++) {
                resultForPlayer(result, "a" + team + "-" + slot, ownId, targetSsid, now);
            }
        }
        return result.length() == 0 ? "현재 보고된 참가자 없음" : result.toString();
    }

    private void resultForPlayer(StringBuilder result, String id, String ownId,
                                 String targetSsid, long now) {
        if (id.equals(ownId)) return;
        String key = "player." + id + ".";
        long seen = longValue(key + "seen");
        if (now - seen > 10_000 || !targetSsid.equals(state.getProperty(key + "ssid"))) return;
        if (result.length() > 0) result.append('\n');
        result.append(state.getProperty(key + "name", id))
                .append(" · ").append(state.getProperty(key + "bars", "0")).append("칸");
    }

    private void refreshState() {
        if (requestInFlight || GamePrefs.token(this).isEmpty()) return;
        requestInFlight = true;
        String token = GamePrefs.token(this);
        io.execute(() -> {
            try {
                Properties next = GameClient.call(this, "/api/state", GameClient.form("token", token));
                runOnUiThread(() -> {
                    requestInFlight = false;
                    state = next;
                    status.setText("서버 연결됨 · 경기 상태 자동 갱신 중");
                    renderDashboard();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    requestInFlight = false;
                    status.setText("서버 연결 실패 · " + e.getMessage());
                });
            }
        });
    }

    private void post(String path, Properties input) {
        input.setProperty("token", GamePrefs.token(this));
        status.setText("판정 전송 중…");
        io.execute(() -> {
            try {
                Properties next = GameClient.call(this, path, input);
                runOnUiThread(() -> {
                    state = next;
                    status.setText("판정 저장됨 · 모든 참가자에게 반영됩니다.");
                    renderDashboard();
                });
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("판정 실패 · " + e.getMessage()));
            }
        });
    }

    private interface FormSubmit {
        void submit(String[] values);
    }

    private void showForm(String title, String[] labels, String[] defaults,
                          boolean[] numeric, FormSubmit submit) {
        ScrollView scroller = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(22), dp(12), dp(22), dp(8));
        scroller.addView(form);
        EditText[] inputs = new EditText[labels.length];
        for (int i = 0; i < labels.length; i++) {
            inputs[i] = field(form, labels[i], labels[i], defaults[i],
                    numeric[i] ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                            | InputType.TYPE_NUMBER_FLAG_SIGNED : InputType.TYPE_CLASS_TEXT);
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(scroller)
                .setNegativeButton("취소", null)
                .setPositiveButton("적용", null)
                .create();
        dialog.setOnShowListener(ignored ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                    String[] values = new String[inputs.length];
                    for (int i = 0; i < inputs.length; i++) {
                        values[i] = inputs[i].getText().toString().trim();
                    }
                    try {
                        submit.submit(values);
                        dialog.dismiss();
                    } catch (RuntimeException e) {
                        toast(e.getMessage() == null ? "입력값을 확인하세요." : e.getMessage());
                    }
                }));
        dialog.show();
    }

    private void showConfigDialog() {
        String[] labels = {
                "1팀 본진 핫스팟 이름", "2팀 본진 핫스팟 이름",
                "3팀 본진 핫스팟 이름", "4팀 본진 핫스팟 이름",
                "1번 거점 핫스팟 이름", "2번 거점 핫스팟 이름",
                "본진 시작 체력 (MB)", "최대 공격 용량 (MB)",
                "4칸 본진 충전량 (KB/초)", "위치 사진 추가 한도 (MB)"
        };
        String[] defaults = {
                state.getProperty("team.1.name", "1팀"),
                state.getProperty("team.2.name", "2팀"),
                state.getProperty("team.3.name", "3팀"),
                state.getProperty("team.4.name", "4팀"),
                state.getProperty("point.1.name", "거점1"),
                state.getProperty("point.2.name", "거점2"),
                "1200", "100", "500", "100"
        };
        boolean[] numeric = {false, false, false, false, false, false, true, true, true, true};
        showForm("경기 수치 설정", labels, defaults, numeric, values -> {
            Properties input = GameClient.form(
                    "team1", values[0], "team2", values[1],
                    "team3", values[2], "team4", values[3],
                    "point1", values[4], "point2", values[5],
                    "health", Long.toString(bytes(values[6], 1_000_000L, false)),
                    "maxAttack", Long.toString(bytes(values[7], 1_000_000L, false)),
                    "rate", Long.toString(bytes(values[8], 1_000L, false)),
                    "bonus", Long.toString(bytes(values[9], 1_000_000L, false)));
            post("/api/config", input);
        });
    }

    private void showBonusDialog() {
        showForm("위치 사진 확인", new String[]{"보너스를 받을 팀 번호 (1~4)"},
                new String[]{"1"}, new boolean[]{true}, values ->
                        post("/api/bonus", GameClient.form("team", values[0])));
    }

    private void showPhotoDialog() {
        showForm("누락 교전 수동 보정", new String[]{
                        "사진을 올린 팀 번호 (1~4)", "사진을 올린 행동대원 번호 (1~3)",
                        "핫스팟 제공 팀 번호 (1~4)", "핫스팟 제공 행동대원 번호 (1~3)",
                        "확인한 데이터 사용량 (MB)"
                }, new String[]{"1", "1", "2", "1", ""},
                new boolean[]{true, true, true, true, true}, values ->
                        post("/api/photo", GameClient.form(
                                "attackerTeam", values[0], "attackerSlot", values[1],
                                "defenderTeam", values[2], "defenderSlot", values[3],
                                "bytes", Long.toString(bytes(values[4], 1_000_000L, false)))));
    }

    private void showAdjustDialog() {
        new AlertDialog.Builder(this)
                .setTitle("수동 조정")
                .setItems(new String[]{"본진 체력", "행동대원 공격 용량"}, (dialog, choice) -> {
                    boolean health = choice == 0;
                    showForm(health ? "본진 체력 조정" : "공격 용량 조정",
                            health ? new String[]{"팀 번호 (1~4)", "변경량 (MB, 감소는 음수)"}
                                    : new String[]{"팀 번호 (1~4)", "행동대원 번호 (1~3)",
                                    "변경량 (MB, 감소는 음수)"},
                            health ? new String[]{"1", ""} : new String[]{"1", "1", ""},
                            health ? new boolean[]{true, true} : new boolean[]{true, true, true},
                            values -> post("/api/adjust", GameClient.form(
                                    "kind", health ? "health" : "attack",
                                    "team", values[0],
                                    "slot", health ? "0" : values[1],
                                    "delta", Long.toString(bytes(
                                            health ? values[1] : values[2], 1_000_000L, true)))));
                }).show();
    }

    private void showRevealDialog() {
        new AlertDialog.Builder(this)
                .setTitle("신분 노출 판정")
                .setItems(new String[]{"본진 담당자 · 현재 체력 20% 차감",
                        "행동대원 · 공격 용량 전부 차감"}, (dialog, choice) -> {
                    boolean health = choice == 0;
                    showForm("노출 대상 선택",
                            health ? new String[]{"팀 번호 (1~4)"}
                                    : new String[]{"팀 번호 (1~4)", "행동대원 번호 (1~3)"},
                            health ? new String[]{"1"} : new String[]{"1", "1"},
                            health ? new boolean[]{true} : new boolean[]{true, true},
                            values -> {
                                new AlertDialog.Builder(this)
                                        .setMessage("신분 노출 판정을 적용하시겠습니까?")
                                        .setNegativeButton("취소", null)
                                        .setPositiveButton("적용", (d, w) ->
                                                post("/api/reveal", GameClient.form(
                                                        "kind", health ? "home" : "agent",
                                                        "team", values[0],
                                                        "slot", health ? "0" : values[1])))
                                        .show();
                            });
                }).show();
    }

    private static long bytes(String input, long multiplier, boolean signed) {
        try {
            long result = new BigDecimal(input).multiply(BigDecimal.valueOf(multiplier)).longValueExact();
            if (signed ? result == 0 : result <= 0) {
                throw new IllegalArgumentException("0보다 큰 값을 입력하세요.");
            }
            return result;
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException("용량을 숫자로 입력하세요.");
        }
    }

    private void startGameService() {
        try {
            startForegroundService(new Intent(this, GameService.class));
        } catch (Exception e) {
            if (status != null) status.setText("백그라운드 집계를 시작하지 못했습니다: " + e.getMessage());
        }
    }

    private boolean hasWifiPermissions() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                && (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES)
                == PackageManager.PERMISSION_GRANTED);
    }

    private void requestWifiPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.NEARBY_WIFI_DEVICES,
                    Manifest.permission.POST_NOTIFICATIONS
            }, PERMISSION_REQUEST);
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
            }, PERMISSION_REQUEST);
        }
    }

    private void openWifiSettings() {
        startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
    }

    private void openHotspotSettings() {
        try {
            startActivity(new Intent("android.settings.TETHER_SETTINGS"));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        }
    }

    private long longValue(String key) {
        try {
            return Long.parseLong(state.getProperty(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1_000_000_000L) return String.format(Locale.KOREA, "%.2f GB", bytes / 1_000_000_000d);
        if (bytes >= 1_000_000L) return String.format(Locale.KOREA, "%.2f MB", bytes / 1_000_000d);
        if (bytes >= 1_000L) return String.format(Locale.KOREA, "%.1f KB", bytes / 1_000d);
        return bytes + " B";
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private void card(LinearLayout parent, String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(background(0xFFFFFFFF, 14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        parent.addView(card, params);
        card.addView(text(title, 15, INK, true));
        TextView bodyView = text(body, 13, MUTED, false);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, -2);
        bodyParams.topMargin = dp(5);
        card.addView(bodyView, bodyParams);
    }

    private void addButton(LinearLayout parent, String label, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(primary ? 0xFFFFFFFF : TEAL);
        button.setBackground(background(primary ? TEAL : 0xFFE8F4F2, 12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(48));
        params.bottomMargin = dp(10);
        parent.addView(button, params);
        button.setOnClickListener(view -> action.run());
    }

    private EditText field(LinearLayout parent, String label, String hint, String value, int inputType) {
        TextView labelView = text(label, 13, INK, true);
        parent.addView(labelView);
        EditText input = new EditText(this);
        input.setText(value);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setTextSize(15);
        input.setInputType(inputType);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(52));
        params.bottomMargin = dp(12);
        parent.addView(input, params);
        return input;
    }

    private Spinner spinner(LinearLayout parent, String label, String[] options) {
        parent.addView(text(label, 13, INK, true));
        Spinner spinner = new Spinner(this);
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, options));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(48));
        params.bottomMargin = dp(12);
        parent.addView(spinner, params);
        return spinner;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
