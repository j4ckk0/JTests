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

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.security.cert.CertificateException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SSLContext;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.certificate.ServerAddress;
import org.jtools.jtests.core.ThisComputer;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;

/**
 * A model served by Ollama on this computer, or by any server speaking the OpenAI-compatible chat completions route
 * ({@code /v1/chat/completions}: vLLM, llama.cpp, LM Studio…). A screenshot goes as an image of the user's message,
 * which a model that reads images (llava, llama3.2-vision, qwen2.5vl…) answers and another refuses. Neither the
 * question nor the answer is logged: they hold the application's pages.
 */
public final class OpenAiCompatibleModel implements LanguageModel {

    /** How long an answer to a short question is waited for. */
    static final Duration SHORTEST_WAIT = Duration.ofMinutes(3);
    /** How long an answer is waited for at most, however long the question. */
    static final Duration LONGEST_WAIT = Duration.ofMinutes(7);
    /**
     * How fast a question is read at the slowest, in characters a second: a 7B model on a laptop's processor reads some
     * 20 tokens a second, and a page's selectors take a token every two characters.
     */
    private static final int READ_PER_SECOND = 40;
    /** What an answer takes beyond the reading of its question: loading the model, then writing. */
    private static final Duration LOADING_AND_WRITING = Duration.ofMinutes(1);
    /**
     * How much of a page a model running on the processor is given: what it reads within {@link #LONGEST_WAIT}.
     */
    static final int MAX_PAGE_CHARS_ON_PROCESSOR = EmbeddedModel.MAX_PAGE_CHARS;
    private static final String CHAT_ROUTE = "/v1/chat/completions";
    private static final String MODELS_ROUTE = "/v1/models";
    /** How long a list of models is waited for: the server answers it from what it holds. */
    private static final Duration LIST_TIMEOUT = Duration.ofSeconds(15);
    /** Ollama's own route: the models it holds in memory, and how much of each is on a graphics card. */
    private static final String LOADED_ROUTE = "/api/ps";
    private static final Duration LOADED_TIMEOUT = Duration.ofSeconds(2);
    /** Ollama's own route: asked nothing, with no time to keep the model, it frees its memory. */
    private static final String UNLOAD_ROUTE = "/api/generate";
    /** Ollama's own route: what a model is. */
    private static final String SHOW_ROUTE = "/api/show";
    /** A model of fewer parameters is a small one. Measured on 1.7 and 7 billion; the bound between them is a choice. */
    static final long SMALL = 5_000_000_000L;

    /** What serves the model: what may be asked of it beyond the OpenAI API's common part. */
    public enum Server {
        /** Its refusals are said with its own remedies (ollama serve, ollama pull). */
        OLLAMA,
        /** The llama.cpp server JTests starts itself. */
        INTEGRATED,
        /** Any other: asked nothing it might refuse. */
        OTHER
    }

    private final String name;
    private final Server server;
    private final URI chatUrl;
    private final String model;
    private final String apiKey;
    private final HttpClient http;
    /** Whether Ollama loaded the model for JTests' first question; null before it. One loaded already is another program's. */
    private volatile Boolean loadedByJTests;
    /** Whether the model is a small one, once Ollama has said it; null before. */
    private volatile Boolean small;

    /**
     * {@code name} says what the server is, for the user's messages: Ollama, the server, or the integrated model.
     * {@code tls}: the certificates trusted for an https server; null, the Java runtime's.
     */
    public OpenAiCompatibleModel(String name, String url, String model, String apiKey, Server server, SSLContext tls) {
        this.http = client(tls);
        this.name = name;
        this.server = server;
        this.chatUrl = URI.create(base(url) + CHAT_ROUTE);
        this.model = model;
        this.apiKey = apiKey;
    }

    @Override
    public String answer(ModelRequest request) throws ModelException {
        Object userContent = request.hasScreenshot()
                ? List.of(Map.of("type", "text", "text", request.question()),
                        Map.of("type", "image_url", "image_url", Map.of("url",
                                "data:image/png;base64," + Base64.getEncoder().encodeToString(request.screenshotPng()))))
                : request.question();
        Map<String, Object> body = Json.obj();
        body.put("model", model);
        body.put("stream", false);
        // a thinking model (qwen3…) answers at once with its reasoning off: on a laptop, thinking takes minutes
        if (server == Server.OLLAMA) body.put("reasoning_effort", "none");
        // the likeliest answer: the same sentence on the same page is then nearly always read the same way. Another server
        // keeps its own setting: some models refuse a temperature
        if (server != Server.OTHER) body.put("temperature", 0);
        body.put("max_tokens", request.answerTokens());
        body.put("messages", List.of(Map.of("role", "system", "content", request.system()), Map.of("role", "user", "content", userContent)));
        if (loadedByJTests == null && server == Server.OLLAMA && ThisComputer.isHost(chatUrl.getHost())) {
            Loaded before = held();
            loadedByJTests = before.said() && before.model() == null;
        }
        Duration wait = waitFor(request);
        HttpRequest.Builder post = HttpRequest.newBuilder(chatUrl).timeout(wait)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body)));
        if (!apiKey.isEmpty()) post.header("Authorization", "Bearer " + apiKey);
        HttpResponse<String> response;
        try {
            response = http.send(post.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException slow) {
            throw new ModelException(name + " gave no answer within " + wait.toSeconds() + " s: a smaller model answers faster.");
        } catch (ConnectException refused) {
            throw new ModelException(name + " does not answer at " + chatUrl.resolve("/") + (server == Server.OLLAMA
                    ? ": is Ollama started (ollama serve)?" : ": is the server started, and is this its address?"));
        } catch (IOException failed) {
            if (refusesCertificate(failed)) throw untrusted(name, url(), failed);
            throw new ModelException(name + " could not be reached at " + chatUrl.resolve("/") + ": " + failed.getMessage(), failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ModelException("Interrupted while " + name + " was answering.");
        }
        return contentOf(response, request);
    }

    /**
     * How long this request's answer is waited for, by the length of what is read: a server says nothing until it has
     * read the whole question, so a model at work and one that is stuck look the same.
     */
    static Duration waitFor(ModelRequest request) {
        long read = (request.system().length() + request.question().length()) / READ_PER_SECOND;
        Duration wait = LOADING_AND_WRITING.plusSeconds(read);
        if (wait.compareTo(SHORTEST_WAIT) < 0) return SHORTEST_WAIT;
        return wait.compareTo(LONGEST_WAIT) > 0 ? LONGEST_WAIT : wait;
    }

    @Override
    public int maxPageChars() {
        return runsOnTheProcessor() ? MAX_PAGE_CHARS_ON_PROCESSOR : LanguageModel.super.maxPageChars();
    }

    @Override
    public int maxTreeAndElementsChars() {
        return runsOnTheProcessor() ? MAX_PAGE_CHARS_ON_PROCESSOR : LanguageModel.super.maxTreeAndElementsChars();
    }

    /**
     * Whether Ollama runs this model without a graphics card's memory, or with less than half of it there. Asked each
     * time, for Ollama may load it elsewhere the next time. False when it cannot tell: not loaded yet, or another server.
     */
    private boolean runsOnTheProcessor() {
        Map<?, ?> held = server == Server.OLLAMA ? held().model() : null;
        return held != null && held.get("size") instanceof Number size && held.get("size_vram") instanceof Number onCard
                && onCard.doubleValue() < size.doubleValue() / 2;
    }

    /** Whether Ollama said this model is in memory, and what it said of it; null when it is not there, or when Ollama did not say. */
    private record Loaded(boolean said, Map<?, ?> model) {}

    /** Whether JTests had this model loaded: Ollama, on this computer, did not hold it before JTests' first question. */
    boolean isLoadedByJTests() { return Boolean.TRUE.equals(loadedByJTests); }

    /**
     * Asks Ollama to free the memory this model takes; it is loaded again at the next question. A refusal changes
     * nothing: Ollama frees it in its own time.
     */
    void unload() {
        loadedByJTests = null;
        try {
            HttpRequest.Builder post = HttpRequest.newBuilder(URI.create(url() + UNLOAD_ROUTE)).timeout(LOADED_TIMEOUT)
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(Json.write(Map.of("model", model, "keep_alive", 0))));
            if (!apiKey.isEmpty()) post.header("Authorization", "Bearer " + apiKey);
            http.send(post.build(), HttpResponse.BodyHandlers.discarding());
        } catch (IOException | RuntimeException refused) {
            // Ollama stopped, or busy: it lets go of the model in its own time
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private Loaded held() {
        HttpRequest.Builder get = HttpRequest.newBuilder(URI.create(url() + LOADED_ROUTE)).timeout(LOADED_TIMEOUT).GET();
        if (!apiKey.isEmpty()) get.header("Authorization", "Bearer " + apiKey);
        try {
            HttpResponse<String> response = http.send(get.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || !(Json.parse(response.body()) instanceof Map<?, ?> loaded)
                    || !(loaded.get("models") instanceof List<?> models)) return new Loaded(false, null);
            for (Object one : models) {
                if (one instanceof Map<?, ?> model && isThisModel(model.get("name"))) return new Loaded(true, model);
            }
            return new Loaded(true, null);
        } catch (IOException | RuntimeException unknown) {
            return new Loaded(false, null); // the question itself, asked next, says what is wrong
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return new Loaded(false, null);
        }
    }

    /** Told by Ollama, once; false, and asked again the next time, when it cannot tell. Another server does not say it. */
    @Override
    public boolean isSmall() {
        if (server != Server.OLLAMA) return false;
        if (small != null) return small;
        HttpRequest.Builder show = HttpRequest.newBuilder(URI.create(url() + SHOW_ROUTE)).timeout(LOADED_TIMEOUT)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(Json.write(Map.of("model", model))));
        if (!apiKey.isEmpty()) show.header("Authorization", "Bearer " + apiKey);
        try {
            HttpResponse<String> response = http.send(show.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && Json.parse(response.body()) instanceof Map<?, ?> shown && shown.get("model_info") instanceof Map<?, ?> info
                    && info.get("general.parameter_count") instanceof Number parameters) {
                small = parameters.longValue() < SMALL;
                return small;
            }
        } catch (IOException | RuntimeException unknown) {
            // the question itself, asked next, says what is wrong
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    /** Those that run on a person's computer; another server may be any model, and count each question. */
    @Override
    public boolean isHelpedByEnglish() { return server != Server.OTHER; }

    /** Ollama lists {@code llama3.2} as {@code llama3.2:latest}. */
    private boolean isThisModel(Object listed) {
        return model.equals(listed) || (model + ":latest").equals(listed);
    }

    private static HttpClient client(SSLContext tls) {
        HttpClient.Builder client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10));
        if (tls != null) client.sslContext(tls);
        return client.build();
    }

    /** The address the server was given, its chat route left out. */
    private String url() {
        String chat = chatUrl.toString();
        return chat.substring(0, chat.length() - CHAT_ROUTE.length());
    }

    /** Whether the connection failed for the server's certificate: not trusted, or not made for that host. */
    static boolean refusesCertificate(Throwable failed) {
        for (Throwable cause = failed; cause != null; cause = cause.getCause()) {
            if (cause instanceof CertificateException) return true;
        }
        return false;
    }

    private static UntrustedCertificate untrusted(String name, String url, IOException failed) {
        String server = ServerAddress.of(url).origin();
        return new UntrustedCertificate(name + " at " + server + " shows a certificate this computer does not trust: in Language model, list its models to see it,"
                + " and trust it if it is your server's.", server, failed);
    }

    @Override
    public String describe() { return name + " " + model + " at " + chatUrl.resolve("/"); }

    /** The models the server at {@code url} serves, by name, sorted: its OpenAI-compatible {@code /v1/models}, which Ollama answers too. */
    static List<String> models(String name, String url, String apiKey, boolean ollama, SSLContext tls) throws ModelException {
        URI modelsUrl = URI.create(base(url) + MODELS_ROUTE);
        HttpRequest.Builder get = HttpRequest.newBuilder(modelsUrl).timeout(LIST_TIMEOUT).GET();
        if (!apiKey.isEmpty()) get.header("Authorization", "Bearer " + apiKey);
        HttpResponse<String> response;
        try (HttpClient http = client(tls)) {
            response = http.send(get.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException slow) {
            throw new ModelException(name + " gave no list of its models within " + LIST_TIMEOUT.toSeconds() + " s.");
        } catch (ConnectException refused) {
            throw new ModelException(name + " does not answer at " + modelsUrl.resolve("/") + (ollama
                    ? ": is Ollama started (ollama serve)?" : ": is the server started, and is this its address?"));
        } catch (IOException failed) {
            if (refusesCertificate(failed)) throw untrusted(name, url, failed);
            throw new ModelException(name + " could not be reached at " + modelsUrl.resolve("/") + ": " + failed.getMessage(), failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ModelException("Interrupted while " + name + " was listing its models.");
        }
        Object json;
        try {
            json = Json.parse(response.body());
        } catch (RuntimeException notJson) {
            json = null;
        }
        if (response.statusCode() != 200) {
            throw new ModelException(name + " did not list its models (HTTP " + response.statusCode() + "): " + errorOf(json));
        }
        if (json instanceof Map<?, ?> list && list.get("data") instanceof List<?> data) {
            return data.stream().filter(Map.class::isInstance).map(one -> ((Map<?, ?>) one).get("id"))
                    .filter(String.class::isInstance).map(String.class::cast).sorted().toList();
        }
        throw new ModelException(name + " answered something that is not a list of models.");
    }

    private String contentOf(HttpResponse<String> response, ModelRequest request) throws ModelException {
        boolean withScreenshot = request.hasScreenshot();
        Object json;
        try {
            json = Json.parse(response.body());
        } catch (RuntimeException notJson) {
            json = null;
        }
        if (response.statusCode() == 404) {
            throw new ModelException(name + " has no model \"" + model + "\"" + (server == Server.OLLAMA ? ": ollama pull " + model + "." : "."));
        }
        if (withScreenshot && response.statusCode() == 400 && response.body().toLowerCase(Locale.ROOT).matches("(?s).*(multimodal|image|vision).*")) {
            throw new ModelException(model + " does not read images: choose a model that does (llama3.2-vision, qwen2.5vl…), or analyse the DOM instead.");
        }
        if (response.statusCode() != 200) {
            throw new ModelException(name + " refused the question (HTTP " + response.statusCode() + "): " + errorOf(json));
        }
        if (json instanceof Map<?, ?> answer && answer.get("choices") instanceof List<?> choices && !choices.isEmpty()
                && choices.getFirst() instanceof Map<?, ?> choice && choice.get("message") instanceof Map<?, ?> message
                && message.get("content") instanceof String content) {
            // an answer cut at its cap is a model writing on without end: never shown, nor read, as an answer
            if ("length".equals(choice.get("finish_reason"))) {
                throw new ModelException(name + " was stopped: its answer ran past the " + request.answerTokens()
                        + " tokens it may take" + (server == Server.OLLAMA ? "" : " (a model's reasoning, when on, counts in them)")
                        + ". A small model sometimes writes on without end: say it in other words, or choose a larger model.");
            }
            return content;
        }
        throw new ModelException(name + " answered something that is not a chat completion.");
    }

    private static String errorOf(Object json) {
        if (json instanceof Map<?, ?> map) {
            Object error = map.get("error");
            if (error instanceof Map<?, ?> detail && detail.get("message") != null) return String.valueOf(detail.get("message"));
            if (error != null) return String.valueOf(error);
        }
        return "no reason given";
    }

    /** The server's root, whatever route the user typed after it: {@code http://host:11434/v1/} is {@code http://host:11434}. */
    static String base(String url) {
        String base = url.strip();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (base.endsWith(CHAT_ROUTE)) base = base.substring(0, base.length() - CHAT_ROUTE.length());
        if (base.endsWith("/v1")) base = base.substring(0, base.length() - "/v1".length());
        return base;
    }
}
