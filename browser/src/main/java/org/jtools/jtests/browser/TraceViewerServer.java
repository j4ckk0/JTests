package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
 * %%
 * Copyright (C) 2026 jtools.org
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.jtools.jtests.core.port.TraceViewer;

/**
 * Playwright's Trace Viewer as Playwright's driver jar carries it, unmodified, served on an origin of its own: this
 * computer's 127.0.0.1, on a free port, started when the first trace is shown. It serves the viewer's files and the
 * traces it was given, each under a name nobody can guess — nothing else, to no other host.
 */
public final class TraceViewerServer implements TraceViewer {

    /** Where the viewer's files are in Playwright's driver jar. */
    static final String VIEWER = "driver/package/lib/vite/traceViewer/";
    private static final String TRACES = "/traces/";
    /** A file of the viewer: its name, in its folder or in assets/; never a way up. */
    private static final Pattern VIEWER_FILE = Pattern.compile("(assets/)?[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}");
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8", "css", "text/css; charset=utf-8",
            "svg", "image/svg+xml", "ttf", "font/ttf", "webmanifest", "application/manifest+json", "json", "application/json",
            "png", "image/png");

    private static final String LOOPBACK = "127.0.0.1";
    /** The traces shown, by the name they are served under. */
    private final Map<String, Path> traces = new ConcurrentHashMap<>();
    private final Map<Path, String> names = new ConcurrentHashMap<>();
    private HttpServer server;
    /** The port the viewer answers on, kept when it starts: a request read during a close finds it still. */
    private volatile int port;

    @Override
    public synchronized URI show(Path trace) throws IOException {
        if (TraceViewerServer.class.getClassLoader().getResource(VIEWER + "index.html") == null) {
            throw new IOException("Playwright's Trace Viewer is not in this program.");
        }
        if (server == null) start();
        Path file = trace.toAbsolutePath().normalize();
        String name = names.computeIfAbsent(file, unnamed -> UUID.randomUUID() + ".zip");
        traces.put(name, file);
        String origin = "http://" + LOOPBACK + ":" + port;
        return URI.create(origin + "/index.html?trace=" + URLEncoder.encode(origin + TRACES + name, StandardCharsets.UTF_8));
    }

    @Override
    public synchronized void close() {
        if (server != null) server.stop(0);
        server = null;
    }

    private void start() throws IOException {
        // the address the viewer's links name, whichever loopback this computer prefers
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName(LOOPBACK), 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::answer);
        server.start();
        port = server.getAddress().getPort();
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            String host = String.valueOf(exchange.getRequestHeaders().getFirst("Host")).toLowerCase(Locale.ROOT);
            // the defence against DNS rebinding: another name for this address is another site's page
            if (!host.equals(LOOPBACK + ":" + port) && !host.equals("localhost:" + port)) {
                send(exchange, 403, "text/plain", "Not this host.".getBytes(StandardCharsets.UTF_8));
                return;
            }
            if (!exchange.getRequestMethod().equals("GET")) {
                send(exchange, 405, "text/plain", "GET only.".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith(TRACES)) {
                Path trace = traces.get(path.substring(TRACES.length()));
                if (trace == null || !Files.isRegularFile(trace)) notFound(exchange);
                else send(exchange, 200, "application/zip", Files.readAllBytes(trace));
                return;
            }
            String name = path.equals("/") ? "index.html" : path.substring(1);
            if (!VIEWER_FILE.matcher(name).matches()) {
                notFound(exchange);
                return;
            }
            try (InputStream file = TraceViewerServer.class.getClassLoader().getResourceAsStream(VIEWER + name)) {
                if (file == null) notFound(exchange);
                else send(exchange, 200, TYPES.getOrDefault(name.substring(name.lastIndexOf('.') + 1), "application/octet-stream"), file.readAllBytes());
            }
        }
    }

    private static void notFound(HttpExchange exchange) throws IOException {
        send(exchange, 404, "text/plain", "Not here.".getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
