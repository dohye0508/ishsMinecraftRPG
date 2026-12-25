package kr.ishs.raibit.ishsMinecraftRpg.pack;

import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class PackServerTest {

    @Test
    void addressIsTheHostThePlayerUsedPlusThePackPort() {
        assertEquals("example.com:8163", PackServer.withPort("example.com", 8163));
        assertEquals("example.com:8163", PackServer.withPort("example.com.", 8163));
        assertEquals("example.com:8163", PackServer.withPort("example.com\0FML3\0", 8163));
        assertEquals("[::1]:8163", PackServer.withPort("::1", 8163));
        assertNull(PackServer.withPort("", 8163));
        assertNull(PackServer.withPort("evil.example/path?", 8163));
        assertNull(PackServer.withPort("user@example.com", 8163));
    }

    @Test
    void onlyThisComputerAndTheLocalNetworkSkipTheTest() {
        for (String local : new String[]{"localhost:1", "127.0.0.1:1", "192.168.0.88:1", "10.0.0.2:1", "172.16.0.1:1", "[::1]:1"})
            assertTrue(PackServer.isLocal(local), local);
        for (String remote : new String[]{"example.com:1", "172.32.0.1:1", "8.8.8.8:1", "localhost.example.com:1"})
            assertFalse(PackServer.isLocal(remote), remote);
    }

    @Test
    void handsOutOnlyPublishedPacksAndClosesAfterTheLast() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) { port = s.getLocalPort(); }
        PackServer server = new PackServer(Logger.getAnonymousLogger());
        byte[] items = {1, 2, 3}, map = {4, 5};
        byte[] itemsSha = ItemPackBuilder.digest(items), mapSha = ItemPackBuilder.digest(map);
        String base = "http://127.0.0.1:" + port;
        try {
            assertTrue(server.publish("items", items, itemsSha, port));
            assertTrue(server.publish("map", map, mapSha, port));
            assertArrayEquals(items, get(base + PackServer.path(itemsSha)).body());
            assertArrayEquals(map, get(base + PackServer.path(mapSha)).body());
            assertEquals(404, get(base + "/other.zip").statusCode());
            assertTrue(PackServer.reachable(base + PackServer.path(mapSha)).get());
            assertArrayEquals(map, PackServer.download(base + PackServer.path(mapSha)).get());
            assertThrows(java.util.concurrent.ExecutionException.class, () -> PackServer.download(base + "/other.zip").get());
            server.withdraw("map");
            assertEquals(404, get(base + PackServer.path(mapSha)).statusCode());
            assertEquals(200, get(base + PackServer.path(itemsSha)).statusCode());
            server.withdraw("items");
            assertFalse(PackServer.reachable(base + PackServer.path(itemsSha)).get());
        } finally {
            server.stop();
        }
    }

    private static HttpResponse<byte[]> get(String url) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }
}
