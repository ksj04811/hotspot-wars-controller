package com.example.wifiall;

import android.content.Context;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

final class GameClient {
    private GameClient() {}

    static Properties call(Context context, String path, Properties input) throws IOException {
        String base = GamePrefs.server(context);
        return call(base, path, input);
    }

    static Properties call(String base, String path, Properties input) throws IOException {
        String cleanBase = base == null ? "" : base.trim();
        while (cleanBase.endsWith("/")) cleanBase = cleanBase.substring(0, cleanBase.length() - 1);
        if (!cleanBase.startsWith("http://") && !cleanBase.startsWith("https://")) {
            throw new IOException("서버 주소는 http:// 또는 https://로 시작해야 합니다.");
        }
        boolean get = "/api/state".equals(path);
        String form = encode(input);
        URL url = new URL(cleanBase + path + (get ? "?" + form : ""));
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(3000);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "text/plain");
        try {
            if (!get) {
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                connection.setDoOutput(true);
                byte[] body = form.getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body);
                }
            }
            int code = connection.getResponseCode();
            Properties result = new Properties();
            try (InputStream in = code < 400 ? connection.getInputStream() : connection.getErrorStream()) {
                if (in != null) result.load(in);
            }
            if (code >= 400) {
                throw new IOException(result.getProperty("error", "서버 요청 실패: " + code));
            }
            return result;
        } finally {
            connection.disconnect();
        }
    }

    static Properties form(String... pairs) {
        Properties form = new Properties();
        for (int i = 0; i + 1 < pairs.length; i += 2) form.setProperty(pairs[i], pairs[i + 1]);
        return form;
    }

    private static String encode(Properties input) throws IOException {
        StringBuilder out = new StringBuilder();
        for (String key : input.stringPropertyNames()) {
            if (out.length() > 0) out.append('&');
            out.append(URLEncoder.encode(key, "UTF-8"));
            out.append('=');
            out.append(URLEncoder.encode(input.getProperty(key), "UTF-8"));
        }
        return out.toString();
    }
}
