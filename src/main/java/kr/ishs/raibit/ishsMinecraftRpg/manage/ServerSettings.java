package kr.ishs.raibit.ishsMinecraftRpg.manage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * server.properties 의 값을 서버를 켠 채로 바꾼다. 마인크래프트에 들어 있는 관리 프로토콜(management-server-*)에
 * 이 컴퓨터 안에서 접속해 부탁하므로, 그 포트를 밖에 열 필요가 없다. 바꾼 값은 서버가 server.properties 에 저장한다.
 * 난이도와 게임 규칙은 gameplay.yml 이 정하므로 여기에 두지 않는다.
 */
final class ServerSettings {
    static final List<String> NAMES = List.of("motd", "max_players", "view_distance", "simulation_distance",
            "entity_broadcast_range", "pause_when_empty_seconds", "player_idle_timeout",
            "spawn_protection_radius", "use_allowlist", "enforce_allowlist", "allow_flight", "hide_online_players", "autosave");
    private static final int SECONDS = 5;

    private final Path properties;

    ServerSettings(Path root) {
        properties = root.resolve("server.properties");
    }

    JsonObject read() throws IOException {
        JsonObject all = new JsonObject();
        try (Call call = new Call()) {
            for (String name : NAMES) all.add(name, call.send("minecraft:serversettings/" + name, null));
        }
        return all;
    }

    JsonElement change(String name, JsonElement value) throws IOException {
        if (!NAMES.contains(name)) throw new IllegalArgumentException("바꿀 수 없는 서버 설정입니다: " + name);
        if (value == null || !value.isJsonPrimitive()) throw new IllegalArgumentException("값을 적어 주세요.");
        try (Call call = new Call()) {
            return call.send("minecraft:serversettings/" + name + "/set", value);
        }
    }

    private final class Call implements AutoCloseable, WebSocket.Listener {
        private final LinkedBlockingQueue<String> answers = new LinkedBlockingQueue<>();
        private final StringBuilder part = new StringBuilder();
        private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(SECONDS)).build();
        private final WebSocket socket;
        private int id;

        Call() throws IOException {
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(properties)) {
                p.load(in);
            }
            if (!Boolean.parseBoolean(p.getProperty("management-server-enabled")) || "0".equals(p.getProperty("management-server-port", "0"))) {
                client.close();
                throw new IllegalArgumentException("server.properties 의 management-server-enabled 를 true 로, management-server-port 를 정한 뒤 서버를 한 번 껐다 켜야 합니다.");
            }
            if (Boolean.parseBoolean(p.getProperty("management-server-tls-enabled", "true"))) {
                client.close();
                throw new IllegalArgumentException("이 컴퓨터 안에서만 쓰므로 server.properties 의 management-server-tls-enabled 를 false 로 두세요.");
            }
            try {
                socket = client.newWebSocketBuilder()
                        .header("Authorization", "Bearer " + p.getProperty("management-server-secret", ""))
                        .buildAsync(URI.create("ws://127.0.0.1:" + p.getProperty("management-server-port")), this)
                        .get(SECONDS, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException e) {
                client.shutdownNow();
                throw new IOException("서버의 관리 프로토콜에 접속하지 못했습니다", e);
            } catch (InterruptedException e) {
                client.shutdownNow();
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
        }

        JsonElement send(String method, JsonElement value) throws IOException {
            JsonObject ask = new JsonObject();
            ask.addProperty("jsonrpc", "2.0");
            ask.addProperty("id", ++id);
            ask.addProperty("method", method);
            if (value != null) {
                JsonArray params = new JsonArray();
                params.add(value);
                ask.add("params", params);
            }
            socket.sendText(ask.toString(), true);
            try {
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(SECONDS);
                String text;
                while ((text = answers.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS)) != null) {
                    JsonObject answer = JsonParser.parseString(text).getAsJsonObject();
                    if (!answer.has("id") || answer.get("id").isJsonNull() || answer.get("id").getAsInt() != id) continue; // 알림
                    if (answer.has("error")) {
                        JsonObject error = answer.getAsJsonObject("error");
                        throw new IllegalArgumentException("서버가 거절했습니다: " + (error.has("data") ? error.get("data") : error.get("message")).getAsString());
                    }
                    return answer.get("result");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("서버의 관리 프로토콜이 대답하지 않습니다");
        }

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            part.append(data);
            if (last) {
                answers.add(part.toString());
                part.setLength(0);
            }
            socket.request(1);
            return null;
        }

        @Override
        public void close() {
            socket.abort();
            client.shutdownNow();
        }
    }
}
