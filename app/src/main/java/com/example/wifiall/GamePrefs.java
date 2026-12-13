package com.example.wifiall;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

final class GamePrefs {
    private static final String NAME = "controller_game";

    private GamePrefs() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    static String deviceId(Context context) {
        SharedPreferences prefs = get(context);
        String value = prefs.getString("deviceId", "");
        if (value.isEmpty()) {
            value = UUID.randomUUID().toString();
            prefs.edit().putString("deviceId", value).apply();
        }
        return value;
    }

    static String token(Context context) {
        return get(context).getString("token", "");
    }

    static String playerId(Context context) {
        return get(context).getString("playerId", "");
    }

    static String server(Context context) {
        return get(context).getString("server", "");
    }

    static void saveSession(Context context, String server, String token, String playerId,
                            String name, String role, int team, int slot) {
        get(context).edit()
                .putString("server", server)
                .putString("token", token)
                .putString("playerId", playerId)
                .putString("name", name)
                .putString("role", role)
                .putInt("team", team)
                .putInt("slot", slot)
                .apply();
    }

    static void clearSession(Context context) {
        get(context).edit()
                .remove("token")
                .remove("playerId")
                .remove("role")
                .remove("team")
                .remove("slot")
                .apply();
    }
}
