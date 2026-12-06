package org.jtools.jtests.model;

/*-
 * #%L
 * JTests model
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
import java.net.ServerSocket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;

/**
 * The model a "with model" distribution carries: llama.cpp's server and the weights in {@code llm/}, beside the
 * program's jar (or where the system property {@value #FOLDER_PROPERTY} says). The server is started at the first
 * question — on a free port of this computer only, its reasoning ("thinking") off, so that it answers at once — and
 * stopped with the program; the questions go to it as to any OpenAI-compatible server. Nothing leaves the computer.
 */
public final class EmbeddedModel implements LanguageModel, AutoCloseable {

    public static final String FOLDER_PROPERTY = "jtests.llm";
    /** A small model on a laptop's processor: the page it is given is kept short, for its context and its speed. */
    static final int MAX_PAGE_CHARS = 20_000;
    /** Its context, in tokens: the prompt, the page and the answer. */
    static final int CONTEXT_TOKENS = 16_384;
    /** How long the weights may take to load before the model is given up. */
    static final Duration LOAD_TIMEOUT = Duration.ofMinutes(3);
    private static final Pattern THINKING = Pattern.compile("(?s)<think>.*?</think>");
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("windows");
    private static final Logger LOG = Logger.getLogger(EmbeddedModel.class.getName());

    private final Path folder;
    /** Volatile: stopped without the monitor, so that the program's stop never waits for an answer under way. */
    private volatile Process server;
    private OpenAiCompatibleModel client;

    private EmbeddedModel(Path folder) {
        this.folder = folder;
        // the server is a process of its own: whatever ends this JVM, it must not outlive it
        Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().unstarted(this::close));
    }

    /** The integrated model of this program, when it carries one: llm/ with llama-server and model.gguf. */
    public static Optional<EmbeddedModel> find() {
        return folder().map(EmbeddedModel::new);
    }

    /** Whether this program carries a model. */
    public static boolean available() { return folder().isPresent(); }

    @Override
    public synchronized String answer(ModelRequest request) throws ModelException {
        if (request.hasScreenshot()) {
            throw new ModelException("The integrated model does not read images: analyse the DOM instead, or choose a model that does.");
        }
        String answer = started().answer(request);
        return THINKING.matcher(answer).replaceAll("").strip();
    }

    @Override
    public String describe() { return "the integrated model (Qwen3-1.7B, llama.cpp)"; }

    @Override
    public int maxPageChars() { return MAX_PAGE_CHARS; }

    /** Stops the server, and what it started — at once: an answer under way then fails. */
    @Override
    public void close() {
        Process running = server;
        server = null;
        if (running != null) {
            running.descendants().forEach(ProcessHandle::destroyForcibly);
            running.destroyForcibly();
            LOG.info("the integrated model stopped");
        }
    }

    /** The client of the server, the server started first if it is not running. */
    private OpenAiCompatibleModel started() throws ModelException {
        Process running = server;
        if (running != null && running.isAlive() && client != null) return client;
        close();
        client = null;
        int port = freePort();
        List<String> command = new ArrayList<>(List.of(folder.resolve(WINDOWS ? "llama-server.exe" : "llama-server").toString(),
                "-m", folder.resolve("model.gguf").toString(), "--host", "127.0.0.1", "--port", String.valueOf(port),
                "-c", String.valueOf(CONTEXT_TOKENS), "--reasoning", "off", "--no-webui"));
        try {
            server = new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException failed) {
            throw new ModelException("The integrated model could not be started: " + failed.getMessage(), failed);
        }
        String url = "http://127.0.0.1:" + port;
        LOG.info(() -> "the integrated model starting on " + url);
        try {
            awaitReady(url);
        } catch (ModelException failed) {
            close();   // no server left behind, half started
            throw failed;
        }
        client = new OpenAiCompatibleModel("The integrated model", url, "qwen3-1.7b", "", false);
        return client;
    }

    /** Waits for the server to have loaded the weights: its /health answers 200 then. */
    private void awaitReady(String url) throws ModelException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        long deadline = System.nanoTime() + LOAD_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            Process running = server;
            if (running == null) throw new ModelException("The integrated model was stopped as it started.");
            if (!running.isAlive()) {
                throw new ModelException("The integrated model stopped as it started (exit " + running.exitValue() + "): is there memory enough (2 GB)?");
            }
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

    private static int freePort() throws ModelException {
        try (ServerSocket socket = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        } catch (IOException failed) {
            throw new ModelException("No port is free for the integrated model: " + failed.getMessage(), failed);
        }
    }

    /** llm/ beside the program's jar — the distribution's —, or the system property's. */
    private static Optional<Path> folder() {
        String named = System.getProperty(FOLDER_PROPERTY);
        List<Path> candidates = new ArrayList<>();
        if (named != null) candidates.add(Path.of(named));
        try {
            Path jar = Path.of(EmbeddedModel.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (jar.getParent() != null) candidates.add(jar.getParent().resolve("llm"));
        } catch (URISyntaxException | RuntimeException unknown) {
            // a class loaded from nowhere a path names: only the system property can name the folder
        }
        return candidates.stream().filter(candidate -> Files.isRegularFile(candidate.resolve("model.gguf"))
                && Files.isExecutable(candidate.resolve(WINDOWS ? "llama-server.exe" : "llama-server"))).findFirst();
    }
}
