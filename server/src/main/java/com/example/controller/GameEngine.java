package com.example.controller;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/**
 * The server owns the shared game ledger. All units in the ledger are bytes.
 * Device traffic reports are estimates; referee actions remain explicit.
 */
final class GameEngine {
    private final Path file;
    private final Properties state = new Properties();

    GameEngine(Path file) throws IOException {
        this.file = file.toAbsolutePath().normalize();
        if (Files.exists(this.file)) {
            try (InputStream in = Files.newInputStream(this.file)) {
                state.load(in);
            }
        } else {
            SecureRandom random = new SecureRandom();
            state.setProperty("secret.code", String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000)));
            state.setProperty("secret.pin", String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000)));
            state.setProperty("configured", "false");
            state.setProperty("version", "0");
            for (int i = 1; i <= 4; i++) {
                state.setProperty("team." + i + ".name", i + "팀");
                state.setProperty("team." + i + ".health", "0");
                state.setProperty("team." + i + ".bonusCount", "0");
                for (int slot = 1; slot <= 3; slot++) {
                    state.setProperty("player.a" + i + "-" + slot + ".attack", "0");
                }
            }
            state.setProperty("point.1.name", "거점1");
            state.setProperty("point.2.name", "거점2");
            save();
        }
    }

    synchronized String gameCode() {
        return state.getProperty("secret.code");
    }

    synchronized String adminPin() {
        return state.getProperty("secret.pin");
    }

    synchronized Properties join(Properties input) throws IOException {
        require(gameCode().equals(input.getProperty("code")), "경기 코드가 다릅니다.");
        String role = input.getProperty("role", "");
        int team = number(input, "team", 0, 0, 4);
        int slot = number(input, "slot", 0, 0, 3);
        String id;
        if ("home".equals(role)) {
            require(team >= 1, "팀을 선택하세요.");
            id = "h" + team;
        } else if ("agent".equals(role)) {
            require(team >= 1 && slot >= 1, "팀과 번호를 선택하세요.");
            id = "a" + team + "-" + slot;
        } else if ("point".equals(role)) {
            require(slot >= 1 && slot <= 2, "거점 번호를 선택하세요.");
            require(adminPin().equals(input.getProperty("pin")), "거점 담당자 PIN이 다릅니다.");
            id = "p" + slot;
        } else {
            throw new IllegalArgumentException("역할을 선택하세요.");
        }
        String deviceId = input.getProperty("deviceId", "").trim();
        require(deviceId.length() >= 8 && deviceId.length() <= 100, "기기 식별값이 올바르지 않습니다.");
        String name = input.getProperty("name", "").trim();
        require(!name.isEmpty() && name.length() <= 30, "이름은 1~30자로 입력하세요.");
        String key = "player." + id + ".";
        String previousDevice = state.getProperty(key + "deviceId", "");
        long lastSeen = getLong(key + "seen");
        if (!previousDevice.isEmpty() && !previousDevice.equals(deviceId)
                && System.currentTimeMillis() - lastSeen < 10 * 60_000L) {
            throw new IllegalArgumentException("이 역할은 다른 기기에서 사용 중입니다.");
        }
        String token = previousDevice.equals(deviceId) ? state.getProperty(key + "token") : null;
        if (token == null || token.isEmpty()) token = UUID.randomUUID().toString();
        state.setProperty(key + "token", token);
        state.setProperty(key + "deviceId", deviceId);
        state.setProperty(key + "role", role);
        state.setProperty(key + "name", name);
        state.setProperty(key + "seen", Long.toString(System.currentTimeMillis()));
        bump();
        save();
        Properties out = snapshot();
        out.setProperty("token", token);
        out.setProperty("playerId", id);
        return out;
    }

    synchronized Properties snapshot(String token) {
        playerId(token);
        return snapshot();
    }

    private Properties snapshot() {
        Properties out = new Properties();
        for (String key : state.stringPropertyNames()) {
            if (key.startsWith("secret.") || key.endsWith(".token") || key.endsWith(".deviceId")
                    || key.endsWith(".lastTick")) continue;
            out.setProperty(key, state.getProperty(key));
        }
        out.setProperty("serverTime", Long.toString(System.currentTimeMillis()));
        return out;
    }

    synchronized Properties tick(Properties input) throws IOException {
        String id = playerId(input.getProperty("token"));
        String key = "player." + id + ".";
        long now = System.currentTimeMillis();
        long previousTick = getLong(key + "lastTick");
        long elapsedMs = previousTick == 0 ? 0 : Math.min(3000, Math.max(0, now - previousTick));
        state.setProperty(key + "lastTick", Long.toString(now));
        state.setProperty(key + "seen", Long.toString(now));
        String ssid = input.getProperty("ssid", "").trim();
        if (ssid.length() > 64) ssid = ssid.substring(0, 64);
        state.setProperty(key + "ssid", ssid);
        int bars = number(input, "bars", 0, 0, 4);
        state.setProperty(key + "bars", Integer.toString(bars));
        long deviceDelta = numberLong(input, "deviceDelta", 0, 0, 1_000_000_000L);
        long mobileDelta = numberLong(input, "mobileDelta", 0, 0, 1_000_000_000L);
        long wifiDelta = numberLong(input, "wifiDelta", 0, 0, 1_000_000_000L);
        String trafficSsid = input.getProperty("trafficSsid", "").trim();
        if (trafficSsid.length() > 64) trafficSsid = trafficSsid.substring(0, 64);
        state.setProperty(key + "deviceBytes", Long.toString(getLong(key + "deviceBytes") + deviceDelta));
        state.setProperty(key + "mobileBytes", Long.toString(getLong(key + "mobileBytes") + mobileDelta));
        state.setProperty(key + "wifiBytes", Long.toString(getLong(key + "wifiBytes") + wifiDelta));

        if ("true".equals(state.getProperty("configured"))) {
            int targetHome = homeTeamForSsid(trafficSsid);
            if (targetHome != 0) {
                long billable = wifiDelta;
                if (id.startsWith("a") && Integer.parseInt(id.substring(1, 2)) != targetHome) {
                    String attackKey = key + "attack";
                    billable = Math.min(billable, getLong(attackKey));
                    state.setProperty(attackKey, Long.toString(getLong(attackKey) - billable));
                }
                debitHealth(targetHome, billable);
            }
            String defender = agentForSsid(trafficSsid);
            if (id.startsWith("a") && defender != null
                    && id.charAt(1) != defender.charAt(1)) {
                transferAttack(key + "attack", "player." + defender + ".attack", wifiDelta);
            }
            if (id.startsWith("a")) {
                int team = Integer.parseInt(id.substring(1, 2));
                if (homeTeamForSsid(ssid) == team) {
                    charge(id, getLong("rule.rate"), bars, elapsedMs);
                } else if (ssid.equals(state.getProperty("point.1.name"))
                        || ssid.equals(state.getProperty("point.2.name"))) {
                    charge(id, getLong("rule.rate") * 2, bars, elapsedMs);
                }
            }
        }
        bump();
        save();
        Properties out = snapshot();
        out.setProperty("playerId", id);
        out.setProperty("disconnectRequired", Boolean.toString(
                "true".equals(state.getProperty("configured"))
                        && id.startsWith("a") && getLong(key + "attack") == 0 && !ssid.isEmpty()
                        && isEnemyHome(id, ssid)));
        return out;
    }

    private boolean isEnemyHome(String id, String ssid) {
        int ownTeam = Integer.parseInt(id.substring(1, 2));
        int targetTeam = homeTeamForSsid(ssid);
        return targetTeam != 0 && targetTeam != ownTeam;
    }

    private int homeTeamForSsid(String ssid) {
        if (ssid.isEmpty()) return 0;
        for (int team = 1; team <= 4; team++) {
            if (ssid.equals(state.getProperty("team." + team + ".name"))) return team;
        }
        return 0;
    }

    private String agentForSsid(String ssid) {
        if (ssid.isEmpty()) return null;
        for (int team = 1; team <= 4; team++) {
            for (int slot = 1; slot <= 3; slot++) {
                if (ssid.equals(state.getProperty("team." + team + ".name") + "-" + slot)) {
                    return "a" + team + "-" + slot;
                }
            }
        }
        return null;
    }

    private void transferAttack(String attacker, String defender, long requested) {
        long moved = Math.min(requested, getLong(defender));
        moved = Math.min(moved, Math.max(0, getLong("rule.maxAttack") - getLong(attacker)));
        state.setProperty(attacker, Long.toString(getLong(attacker) + moved));
        state.setProperty(defender, Long.toString(getLong(defender) - moved));
    }

    private void charge(String id, long rate, int bars, long elapsedMs) {
        if (bars == 0 || elapsedMs == 0) return;
        String key = "player." + id + ".attack";
        long amount = rate * bars * elapsedMs / 4000;
        long maximum = getLong("rule.maxAttack");
        state.setProperty(key, Long.toString(Math.min(maximum, getLong(key) + amount)));
    }

    private void debitHealth(int team, long bytes) {
        String key = "team." + team + ".health";
        state.setProperty(key, Long.toString(Math.max(0, getLong(key) - bytes)));
    }

    synchronized Properties configure(Properties input) throws IOException {
        requirePoint(input.getProperty("token"));
        long health = numberLong(input, "health", 0, 1, 10_000_000_000_000L);
        long maxAttack = numberLong(input, "maxAttack", 0, 1, 10_000_000_000_000L);
        long rate = numberLong(input, "rate", 0, 1, 1_000_000_000L);
        long bonus = numberLong(input, "bonus", 0, 1, 10_000_000_000_000L);
        require(!"true".equals(state.getProperty("configured")), "경기 설정은 이미 완료됐습니다.");
        String[] names = new String[7];
        for (int i = 1; i <= 4; i++) {
            names[i] = input.getProperty("team" + i, "").trim();
            require(!names[i].isEmpty() && names[i].length() <= 32, "팀 이름을 입력하세요.");
            for (int j = 1; j < i; j++) require(!names[i].equals(names[j]), "팀 이름이 중복됐습니다.");
        }
        for (int i = 1; i <= 2; i++) {
            names[4 + i] = input.getProperty("point" + i, "").trim();
            require(!names[4 + i].isEmpty() && names[4 + i].length() <= 32, "거점 이름을 입력하세요.");
            for (int j = 1; j < 4 + i; j++) {
                require(!names[4 + i].equals(names[j]), "팀/거점 이름이 중복됐습니다.");
            }
        }
        Set<String> hotspotNames = new HashSet<>();
        for (int i = 1; i <= 6; i++) {
            require(hotspotNames.add(names[i]), "핫스팟 이름이 중복됐습니다.");
        }
        for (int team = 1; team <= 4; team++) {
            for (int slot = 1; slot <= 3; slot++) {
                require(hotspotNames.add(names[team] + "-" + slot),
                        "행동대원 핫스팟 이름이 다른 이름과 겹칩니다.");
            }
        }
        state.setProperty("rule.health", Long.toString(health));
        state.setProperty("rule.maxAttack", Long.toString(maxAttack));
        state.setProperty("rule.rate", Long.toString(rate));
        state.setProperty("rule.bonus", Long.toString(bonus));
        for (int i = 1; i <= 4; i++) {
            state.setProperty("team." + i + ".name", names[i]);
            state.setProperty("team." + i + ".health", Long.toString(health));
        }
        state.setProperty("point.1.name", names[5]);
        state.setProperty("point.2.name", names[6]);
        state.setProperty("configured", "true");
        log("경기 설정 완료");
        bump();
        save();
        return snapshot();
    }

    synchronized Properties bonus(Properties input) throws IOException {
        requirePoint(input.getProperty("token"));
        requireConfigured();
        int team = number(input, "team", 0, 1, 4);
        long uses = getLong("team." + team + ".bonusCount");
        require(uses < 3, "이 팀의 위치 공유 보너스는 3번 모두 사용했습니다.");
        state.setProperty("team." + team + ".bonusCount", Long.toString(uses + 1));
        state.setProperty("team." + team + ".health",
                Long.toString(Math.min(getLong("rule.health"),
                        getLong("team." + team + ".health") + getLong("rule.bonus"))));
        log(state.getProperty("team." + team + ".name") + " 위치 사진 확인 · 추가 한도");
        bump();
        save();
        return snapshot();
    }

    synchronized Properties photo(Properties input) throws IOException {
        requirePoint(input.getProperty("token"));
        requireConfigured();
        int attackerTeam = number(input, "attackerTeam", 0, 1, 4);
        int attackerSlot = number(input, "attackerSlot", 0, 1, 3);
        int defenderTeam = number(input, "defenderTeam", 0, 1, 4);
        int defenderSlot = number(input, "defenderSlot", 0, 1, 3);
        require(attackerTeam != defenderTeam, "상대 팀을 선택하세요.");
        long requested = numberLong(input, "bytes", 0, 1, 1_000_000_000_000L);
        String attacker = "player.a" + attackerTeam + "-" + attackerSlot + ".attack";
        String defender = "player.a" + defenderTeam + "-" + defenderSlot + ".attack";
        long before = getLong(attacker);
        transferAttack(attacker, defender, requested);
        long moved = getLong(attacker) - before;
        log("교전 수동 보정 · " + attackerTeam + "팀 " + attackerSlot + "번이 "
                + defenderTeam + "팀 " + defenderSlot + "번에게서 " + moved + "B 획득");
        bump();
        save();
        return snapshot();
    }

    synchronized Properties adjust(Properties input) throws IOException {
        requirePoint(input.getProperty("token"));
        requireConfigured();
        int team = number(input, "team", 0, 1, 4);
        String kind = input.getProperty("kind", "");
        long delta = numberLong(input, "delta", 0, -1_000_000_000_000L, 1_000_000_000_000L);
        require(delta != 0, "변경량을 입력하세요.");
        String key;
        long maximum;
        if ("health".equals(kind)) {
            key = "team." + team + ".health";
            maximum = Long.MAX_VALUE;
        } else if ("attack".equals(kind)) {
            int slot = number(input, "slot", 0, 1, 3);
            key = "player.a" + team + "-" + slot + ".attack";
            maximum = getLong("rule.maxAttack");
        } else {
            throw new IllegalArgumentException("수정할 지표를 선택하세요.");
        }
        state.setProperty(key, Long.toString(Math.min(maximum, Math.max(0, getLong(key) + delta))));
        log("담당자 수동 조정 · " + team + "팀 " + kind + " " + delta + "B");
        bump();
        save();
        return snapshot();
    }

    synchronized Properties reveal(Properties input) throws IOException {
        requirePoint(input.getProperty("token"));
        requireConfigured();
        int team = number(input, "team", 0, 1, 4);
        String kind = input.getProperty("kind", "");
        if ("home".equals(kind)) {
            String key = "team." + team + ".health";
            long health = getLong(key);
            state.setProperty(key, Long.toString(health - (health * 20 / 100)));
        } else if ("agent".equals(kind)) {
            int slot = number(input, "slot", 0, 1, 3);
            state.setProperty("player.a" + team + "-" + slot + ".attack", "0");
        } else {
            throw new IllegalArgumentException("역할을 선택하세요.");
        }
        log("신분 노출 판정 · " + team + "팀 " + kind);
        bump();
        save();
        return snapshot();
    }

    private void requireConfigured() {
        require("true".equals(state.getProperty("configured")), "거점 담당자가 먼저 경기 수치를 설정해야 합니다.");
    }

    private void requirePoint(String token) {
        require(playerId(token).startsWith("p"), "거점 담당자만 처리할 수 있습니다.");
    }

    private String playerId(String token) {
        require(token != null && !token.isEmpty(), "참가자 인증이 필요합니다.");
        for (String key : state.stringPropertyNames()) {
            if (key.startsWith("player.") && key.endsWith(".token")
                    && token.equals(state.getProperty(key))) {
                return key.substring("player.".length(), key.length() - ".token".length());
            }
        }
        throw new SecurityException("참가자 인증이 만료됐습니다.");
    }

    private void log(String message) {
        for (int i = 19; i > 0; i--) {
            String previous = state.getProperty("log." + (i - 1));
            if (previous != null) state.setProperty("log." + i, previous);
        }
        state.setProperty("log.0", System.currentTimeMillis() + " · " + message);
    }

    private void bump() {
        state.setProperty("version", Long.toString(getLong("version") + 1));
    }

    private long getLong(String key) {
        try {
            return Long.parseLong(state.getProperty(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int number(Properties input, String key, int fallback, int min, int max) {
        long value = numberLong(input, key, fallback, min, max);
        return (int) value;
    }

    private static long numberLong(Properties input, String key, long fallback, long min, long max) {
        String raw = input.getProperty(key);
        if (raw == null || raw.isEmpty()) return fallback;
        try {
            long value = Long.parseLong(raw);
            require(value >= min && value <= max, key + " 값이 허용 범위를 벗어났습니다.");
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " 값은 숫자여야 합니다.");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }

    private void save() throws IOException {
        Path parent = file.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(temporary)) {
            state.store(out, "Controller game state");
        }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
