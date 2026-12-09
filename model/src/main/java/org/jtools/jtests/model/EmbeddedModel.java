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
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;

/**
 * An integrated model: llama.cpp's server running a GGUF model on this computer — one imported into JTests' data
 * folder ({@code ~/.jtests/llm}, a model pack's llama.cpp), or the one a with-model distribution carries in its
 * {@code llm/}; core's {@code IntegratedModels} finds them. The server is started at the first question — on a free
 * port of this computer only, its reasoning ("thinking") off, so that it answers at once — and stopped with the
 * program, or when another model is chosen; the questions go to it as to any OpenAI-compatible server. Nothing leaves
 * the computer.
 */
public final class EmbeddedModel implements LanguageModel, AutoCloseable {

    /** A small model on a laptop's processor: the page it is given is kept short, for its context and its speed. */
    static final int MAX_PAGE_CHARS = 20_000;
    /** Its context, in tokens: the prompt, the page and the answer. */
    static final int CONTEXT_TOKENS = 16_384;
    /** How long the weights may take to load before the model is given up. */
    static final Duration LOAD_TIMEOUT = Duration.ofMinutes(3);
    /** How long a stop waits for the server's process to be gone. */
    static final Duration STOP_TIMEOUT = Duration.ofSeconds(5);
    private static final Pattern THINKING = Pattern.compile("(?s)<think>.*?</think>");
    private static final Logger LOG = Logger.getLogger(EmbeddedModel.class.getName());

    private final Path server;
    private final Path model;
    private final String name;
    /** Volatile: stopped without the monitor, so that the program's stop never waits for an answer under way. */
    private volatile Process process;
    /** Stops the server whatever ends this JVM, while it runs: it must not outlive it. */
    private volatile Thread shutdownHook;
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

    @Override
    public int maxPageChars() { return MAX_PAGE_CHARS; }

    /**
     * Stops the server, and what it started — at once: an answer under way then fails. It waits a few seconds for the
     * process to be gone, so that its files can be replaced or removed next: Windows refuses that while it runs.
     */
    @Override
    public void close() {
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

    /** The client of the server, the server started first if it is not running. */
    private OpenAiCompatibleModel started() throws ModelException {
        Process running = process;
        if (running != null && running.isAlive() && client != null) return client;
        close();
        client = null;
        int port = freePort();
        try {
            process = new ProcessBuilder(command(port)).directory(server.getParent().toFile()).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException failed) {
            throw new ModelException("The integrated model could not be started: " + failed.getMessage(), failed);
        }
        Thread hook = Thread.ofPlatform().unstarted(this::close);
        shutdownHook = hook;
        Runtime.getRuntime().addShutdownHook(hook);
        String url = "http://127.0.0.1:" + port;
        LOG.info(() -> "the integrated model " + name + " starting on " + url);
        try {
            awaitReady(url);
        } catch (ModelException failed) {
            close();   // no server left behind, half started
            throw failed;
        }
        client = new OpenAiCompatibleModel("The integrated model", url, name, "", false);
        return client;
    }

    /** The server's command line: the model, on that port of this computer only, its context, no thinking, no page of its own. */
    List<String> command(int port) {
        return new ArrayList<>(List.of(server.toString(), "-m", model.toString(), "--host", "127.0.0.1", "--port", String.valueOf(port),
                "-c", String.valueOf(CONTEXT_TOKENS), "--reasoning", "off", "--no-webui"));
    }

    /** Waits for the server to have loaded the weights: its /health answers 200 then. */
    private void awaitReady(String url) throws ModelException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        long deadline = System.nanoTime() + LOAD_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            Process running = process;
            if (running == null) throw new ModelException("The integrated model was stopped as it started.");
            if (!running.isAlive()) {
                throw new ModelException("The integrated model stopped as it started (exit " + running.exitValue() + "): is there memory enough for " + name + ", about the size of its file?");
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
}
