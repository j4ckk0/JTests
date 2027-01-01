package org.jtools.jtests.model;

/*-
 * #%L
 * JTests model
 * %%
 * Copyright (C) 2026 - 2027 jtools.org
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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;

/**
 * An integrated model: llama.cpp's server running a GGUF model on this computer, as core's {@code IntegratedModels}
 * finds them. The server starts at the first question — on a free loopback port, its thinking off so that it answers
 * at once — and stops with the program or when another model is chosen; nothing leaves the computer. Once closed —
 * replaced, or its files about to change — it never starts its server again: a question still holding it is refused.
 */
public final class EmbeddedModel implements LanguageModel, AutoCloseable {

    /**
     * A small model on a laptop's processor: the page it is given is kept short, for its speed more than its context.
     * A step's question with this much of a dense page is some 8,500 tokens, answered in about two and a half minutes
     * on a laptop, within the time an answer may take ({@link OpenAiCompatibleModel#LONGEST_WAIT}).
     */
    static final int MAX_PAGE_CHARS = 14_000;
    /** The file of a model under {@link OpenAiCompatibleModel#SMALL} parameters is smaller, in bytes. */
    private static final long SMALL_FILE = 3_000_000_000L;
    /** Its context, in tokens: the prompt, the page and the answer. */
    static final int CONTEXT_TOKENS = 16_384;
    /**
     * The memory, in MiB, its server may keep what it has read in, beyond the context: an edit's instructions, still
     * there after a few pages, are not read again, some 15 seconds saved. Without a limit it would grow to 8 GiB.
     */
    static final int KEPT_READINGS_MIB = 1_024;
    /** Without a question for that long, the server lets go of the model, some 3.6 GB; the next question loads it again. */
    static final Duration IDLE = Duration.ofMinutes(10);
    /** How long the weights may take to load before the model is given up. */
    static final Duration LOAD_TIMEOUT = Duration.ofMinutes(3);
    /** How long a stop waits for the server's process to be gone. */
    static final Duration STOP_TIMEOUT = Duration.ofSeconds(5);
    private static final Pattern THINKING = Pattern.compile("(?s)<think>.*?</think>");
    /** What a question to a closed model is told. */
    static final String CLOSED = "The integrated model was stopped: a model was imported, removed or chosen meanwhile. Ask again.";
    /** What the system's loader says when a library the server needs is missing. */
    private static final String MISSING_LIBRARY = "error while loading shared libraries";
    private static final Logger LOG = Logger.getLogger(EmbeddedModel.class.getName());

    private final Path server;
    private final Path model;
    private final String name;
    /** Volatile: stopped without the monitor, so that the program's stop never waits for an answer under way. */
    private volatile Process process;
    /** Stops the server whatever ends this JVM, while it runs: it must not outlive it. */
    private volatile Thread shutdownHook;
    /**
     * Closed for good: its server never starts again. Volatile, read after {@code process} is set, as close sets it
     * before reading that.
     */
    private volatile boolean closed;
    private OpenAiCompatibleModel client;

    /** That model, run by llama.cpp's server at that path; {@code name}: the model's, as the user chose it. */
    EmbeddedModel(Path server, Path model, String name) {
        this.server = server;
        this.model = model;
        this.name = name;
    }

    /** Whether this is that server running that model. */
    boolean runs(Path otherServer, Path otherModel) { return server.equals(otherServer) && model.equals(otherModel); }

    @Override
    public synchronized String answer(ModelRequest request) throws ModelException {
        if (request.hasScreenshot()) {
            throw new ModelException("The integrated model does not read images: analyse the DOM instead, or choose a model that does.");
        }
        String answer = started().answer(request);
        return THINKING.matcher(answer).replaceAll("").strip();
    }

    @Override
    public String describe() { return "the integrated model (" + name + ", llama.cpp)"; }

    /** Told by its file: a model's parameters take some 0.6 byte each, as these models are packed. */
    @Override
    public boolean isSmall() {
        try {
            return Files.size(model) < SMALL_FILE;
        } catch (IOException gone) {
            return false; // the question itself, asked next, says what is wrong
        }
    }

    @Override
    public boolean isHelpedByEnglish() { return true; }

    @Override
    public int maxPageChars() { return MAX_PAGE_CHARS; }

    /** The tree and the elements share the room of one page: each in full, they would not fit its context. */
    @Override
    public int maxTreeAndElementsChars() { return MAX_PAGE_CHARS; }

    /**
     * Stops the server for good, and what it started — at once: an answer under way then fails, and a question asked
     * later is refused rather than starting a server nothing would stop. It waits a few seconds for the process to be
     * gone, so that its files can be replaced or removed next: Windows refuses that while it runs.
     */
    @Override
    public void close() {
        closed = true;
        stopServer();
    }

    /** Stops the server, if it runs: the model may start it again, as after a start that failed. */
    private void stopServer() {
        Process running = process;
        process = null;
        if (running != null) {
            running.descendants().forEach(ProcessHandle::destroyForcibly);
            running.destroyForcibly();
            try {
                running.waitFor(STOP_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            LOG.info(() -> "the integrated model stopped: " + name);
        }
        Thread hook = shutdownHook;
        shutdownHook = null;
        if (hook != null && hook != Thread.currentThread()) {
            try {
                Runtime.getRuntime().removeShutdownHook(hook);
            } catch (IllegalStateException stopping) {
                // the JVM is ending: the hook runs, or has run
            }
        }
    }

    /** The client of the server, the server started first if it is not running; refused once the model is closed. */
    private OpenAiCompatibleModel started() throws ModelException {
        if (closed) throw new ModelException(CLOSED);
        Process running = process;
        if (running != null && running.isAlive() && client != null) return client;
        stopServer();
        client = null;
        int port = freePort();
        Process starting;
        try {
            starting = new ProcessBuilder(command(port)).directory(server.getParent().toFile()).redirectErrorStream(true).start();
        } catch (IOException failed) {
            throw new ModelException("The integrated model could not be started: " + failed.getMessage(), failed);
        }
        ServerOutput output = new ServerOutput(starting.getInputStream());
        process = starting;
        // closed as it started: the close saw no process to stop, so it is stopped here
        if (closed) {
            stopServer();
            throw new ModelException(CLOSED);
        }
        Thread hook = Thread.ofPlatform().unstarted(this::stopServer);
        shutdownHook = hook;
        Runtime.getRuntime().addShutdownHook(hook);
        String url = "http://127.0.0.1:" + port;
        LOG.info(() -> "the integrated model " + name + " starting on " + url);
        try {
            awaitReady(url, output);
        } catch (ModelException failed) {
            stopServer();   // no server left behind, half started
            throw failed;
        }
        output.forget();
        client = new OpenAiCompatibleModel("The integrated model", url, name, "", OpenAiCompatibleModel.Server.INTEGRATED, null);
        return client;
    }

    /**
     * The server's command line: the model, on that port of this computer only, its context, its memory bounded and let
     * go when idle, no thinking, no page of its own.
     */
    List<String> command(int port) {
        return new ArrayList<>(List.of(server.toString(), "-m", model.toString(), "--host", "127.0.0.1", "--port", String.valueOf(port),
                "-c", String.valueOf(CONTEXT_TOKENS), "--cache-ram", String.valueOf(KEPT_READINGS_MIB),
                "--sleep-idle-seconds", String.valueOf(IDLE.toSeconds()), "--reasoning", "off", "--no-webui"));
    }

    /** Waits for the server to have loaded the weights: its /health answers 200 then. */
    private void awaitReady(String url, ServerOutput output) throws ModelException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        long deadline = System.nanoTime() + LOAD_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            Process running = process;
            if (running == null) throw new ModelException(closed ? CLOSED : "The integrated model was stopped as it started.");
            if (!running.isAlive()) throw new ModelException(whyStopped(name, running.exitValue(), output.lastLines()));
            try {
                HttpResponse<Void> health = http.send(HttpRequest.newBuilder(new URI(url + "/health")).timeout(Duration.ofSeconds(2)).build(),
                        HttpResponse.BodyHandlers.discarding());
                if (health.statusCode() == 200) return;
            } catch (IOException | URISyntaxException notYet) {
                // the server is still opening its port or loading the weights
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ModelException("Interrupted while the integrated model was loading.");
            }
            try {
                Thread.sleep(250);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ModelException("Interrupted while the integrated model was loading.");
            }
        }
        throw new ModelException("The integrated model did not load within " + LOAD_TIMEOUT.toMinutes() + " minutes.");
    }

    /**
     * Why the server stopped as it started, in words for the user: a library missing, as the system's loader says it;
     * else its last words, and memory asked about when they speak of it, or when it said nothing.
     */
    static String whyStopped(String name, int exit, List<String> said) {
        String memory = "there memory enough for " + name + ", about the size of its file?";
        for (String line : said) {
            if (line.contains(MISSING_LIBRARY)) {
                return "The integrated model could not start: a library llama.cpp's server needs is missing on this computer ("
                        + line.strip() + "). On Linux it needs OpenSSL 3 (libssl.so.3, libcrypto.so.3) and libgomp (libgomp.so.1): "
                        + "install them with the system's packages.";
            }
        }
        List<String> words = said.stream().map(String::strip).filter(line -> !line.isEmpty()).toList();
        if (words.isEmpty()) return "The integrated model stopped as it started (exit " + exit + "): is " + memory;
        String last = String.join(" / ", words.subList(Math.max(0, words.size() - 2), words.size()));
        boolean aboutMemory = last.toLowerCase(Locale.ROOT).matches("(?s).*(alloc|memory).*");
        return "The integrated model stopped as it started (exit " + exit + "), its server saying: " + last
                + (aboutMemory ? ". Is " + memory : ".");
    }

    /**
     * The server's output, read as it comes, for its pipe never to fill: its last lines kept while it starts — why it
     * stops, when it does —, nothing once it answers, for the questions and answers are never kept.
     */
    private static final class ServerOutput {
        private static final int LINES = 20, LINE_CHARS = 300;
        private final Deque<String> lines = new ArrayDeque<>();
        private final Thread reader;
        private volatile boolean keeping = true;

        ServerOutput(InputStream output) {
            reader = Thread.ofPlatform().name("llama-server output").daemon(true).start(() -> drain(output));
        }

        private void drain(InputStream output) {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(output, StandardCharsets.UTF_8))) {
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    if (keeping) keep(line);
                }
            } catch (IOException ended) {
                // the server stopped: its pipe closed
            }
        }

        private synchronized void keep(String line) {
            if (!keeping) return;
            lines.addLast(line.length() > LINE_CHARS ? line.substring(0, LINE_CHARS) + "…" : line);
            if (lines.size() > LINES) lines.removeFirst();
        }

        /** The server answers: nothing it says is kept from now on. */
        synchronized void forget() {
            keeping = false;
            lines.clear();
        }

        /** Its last lines, once it has stopped: what is still in the pipe read first, a moment at most. */
        List<String> lastLines() {
            try {
                reader.join(500);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            synchronized (this) {
                return List.copyOf(lines);
            }
        }
    }

    private static int freePort() throws ModelException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        } catch (IOException failed) {
            throw new ModelException("No port is free for the integrated model: " + failed.getMessage(), failed);
        }
    }
}
