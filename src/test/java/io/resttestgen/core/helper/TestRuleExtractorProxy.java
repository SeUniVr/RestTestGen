package io.resttestgen.core.helper;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;

public class TestRuleExtractorProxy {

    @Test
    public void testBaseUrl() {
        Assertions.assertEquals("http://localhost:4000", RuleExtractorProxy.getBaseUrl(null, null));
        Assertions.assertEquals("http://localhost:4000", RuleExtractorProxy.getBaseUrl(" ", ""));
        Assertions.assertEquals("http://rule-extractor:4000", RuleExtractorProxy.getBaseUrl(null, "http://rule-extractor:4000/"));

        // The environment variable prevails
        Assertions.assertEquals("http://other:4000", RuleExtractorProxy.getBaseUrl("http://other:4000", "http://rule-extractor:4000"));
    }

    @Test
    public void testIsOnline() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/status", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        String url = "http://" + InetAddress.getLoopbackAddress().getHostAddress() + ":" + server.getAddress().getPort();
        try {
            Assertions.assertTrue(RuleExtractorProxy.isOnline(url));
        } finally {
            server.stop(0);
        }
        Assertions.assertFalse(RuleExtractorProxy.isOnline(url));

        // Without protocol
        Assertions.assertFalse(RuleExtractorProxy.isOnline("localhost:4000"));
    }
}
