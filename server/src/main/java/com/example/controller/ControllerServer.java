package com.example.controller;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.Executors;

public final class ControllerServer {
    private ControllerServer() {}

    public static void main(String[] args) throws Exception {
        int port = args.length >= 1 ? Integer.parseInt(args[0]) : 8080;
        Path dataFile = args.length >= 2 ? Path.of(args[1]) : Path.of("controller-server-state.properties");
        GameEngine game = new GameEngine(dataFile);
        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.createContext("/api/health", exchange -> {
            Properties out = new Properties();
            out.setProperty("status", "ok");
            reply(exchange, 200, out);
        });
        endpoint(server, "/api/join", "POST", game::join);
        endpoint(server, "/api/state", "GET", input -> game.snapshot(input.getProperty("token")));
        endpoint(server, "/api/tick", "POST", game::tick);
        endpoint(server, "/api/config", "POST", game::configure);
        endpoint(server, "/api/bonus", "POST", game::bonus);
        endpoint(server, "/api/photo", "POST", game::photo);
        endpoint(server, "/api/adjust", "POST", game::adjust);
        endpoint(server, "/api/reveal", "POST", game::reveal);
        server.start();
        System.out.println("Controller server running on port " + port);
        System.out.println("Game code: " + game.gameCode());
        System.out.println("Referee PIN: " + game.adminPin());
        System.out.println("State file: " + dataFile.toAbsolutePath().normalize());
        System.out.println("Players must use a server address reachable from their own phones.");
    }

    private interface Action {
        Properties run(Properties input) throws IOException;
    }

    private static void endpoint(HttpServer server, String path, String method, Action action) {
        server.createContext(path, exchange -> {
            try {
                if (!method.equals(exchange.getRequestMethod())) {
                    throw new IllegalArgumentException("지원하지 않는 요청 방식입니다.");
                }
                Properties input = readInput(exchange);
                Properties result = action.run(input);
                reply(exchange, 200, result);
            } catch (SecurityException e) {
                error(exchange, 403, e.getMessage());
            } catch (IllegalArgumentException e) {
                error(exchange, 400, e.getMessage());
            } catch (Exception e) {
                e.printStackTrace();
                error(exchange, 500, "서버 오류가 발생했습니다.");
            }
        });
    }

    private static Properties readInput(HttpExchange exchange) throws IOException {
        String raw;
        if ("GET".equals(exchange.getRequestMethod())) {
            raw = exchange.getRequestURI().getRawQuery();
        } else {
            byte[] body = exchange.getRequestBody().readNBytes(8193);
            if (body.length > 8192) throw new IllegalArgumentException("요청이 너무 큽니다.");
            raw = new String(body, StandardCharsets.UTF_8);
        }
        Properties input = new Properties();
        if (raw == null || raw.isEmpty()) return input;
        for (String pair : raw.split("&")) {
            int separator = pair.indexOf('=');
            if (separator < 0) continue;
            String key = URLDecoder.decode(pair.substring(0, separator), StandardCharsets.UTF_8);
            String value = URLDecoder.decode(pair.substring(separator + 1), StandardCharsets.UTF_8);
            input.setProperty(key, value);
        }
        return input;
    }

    private static void error(HttpExchange exchange, int status, String message) throws IOException {
        Properties out = new Properties();
        out.setProperty("error", message == null ? "오류" : message);
        reply(exchange, status, out);
    }

    private static void reply(HttpExchange exchange, int status, Properties body) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        body.store(bytes, null);
        byte[] payload = bytes.toByteArray();
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=ISO-8859-1");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, payload.length);
        try (var out = exchange.getResponseBody()) {
            out.write(payload);
        }
    }
}
