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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpServer;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.certificate.TrustedCertificates;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.model.OpenAiCompatibleModel.Server;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What each model client sends and how it reads the answer, against a server of the test's own on port 0. */
class ModelClientsTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};

    private HttpServer server;
    private String requestBody;
    private String betaHeader;

    private String serve(int status, String answer) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            betaHeader = exchange.getRequestHeaders().getFirst("anthropic-beta");
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    @Test
    void asksAnOpenAiCompatibleServerWithTheScreenshotAsAnImage() throws Exception {
        String url = serve(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"A login page.\"}}]}");
        OpenAiCompatibleModel model = new OpenAiCompatibleModel("Ollama", url + "/v1/", "llava", "", Server.OLLAMA, null);
        assertEquals("A login page.", model.answer(new ModelRequest("system", "What is it?", PNG)));
        Map<?, ?> sent = (Map<?, ?>) Json.parse(requestBody);
        assertEquals("llava", sent.get("model"));
        List<?> messages = (List<?>) sent.get("messages");
        List<?> content = (List<?>) ((Map<?, ?>) messages.get(1)).get("content");
        Map<?, ?> image = (Map<?, ?>) ((Map<?, ?>) content.get(1)).get("image_url");
        assertEquals("data:image/png;base64,iVBORw==", image.get("url"));
        assertEquals("none", sent.get("reasoning_effort"), "Ollama's thinking models answer at once");

        server.stop(0);
        String other = serve(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}");
        new OpenAiCompatibleModel("The server", other, "m", "", Server.OTHER, null).answer(new ModelRequest("system", "q", null));
        assertEquals(null, ((Map<?, ?>) Json.parse(requestBody)).get("reasoning_effort"), "another server is asked as the OpenAI API says");
    }

    @Test
    void asksOllamaAndTheIntegratedModelForTheLikeliestAnswerAndLeavesOtherServersTheirOwnSetting() throws Exception {
        String url = serve(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}");
        for (Server steady : List.of(Server.OLLAMA, Server.INTEGRATED)) {
            new OpenAiCompatibleModel("The model", url, "m", "", steady, null).answer(ModelRequest.text("s", "q"));
            assertEquals(0, ((Number) ((Map<?, ?>) Json.parse(requestBody)).get("temperature")).intValue(), steady.name());
        }
        new OpenAiCompatibleModel("The server", url, "m", "", Server.OTHER, null).answer(ModelRequest.text("s", "q"));
        assertFalse(((Map<?, ?>) Json.parse(requestBody)).containsKey("temperature"), "some models refuse one");
    }

    @Test
    void asksForNoLongerAnAnswerThanTheRequestSaysAndRefusesOneCutThere() throws Exception {
        String url = serve(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}");
        OpenAiCompatibleModel model = new OpenAiCompatibleModel("Ollama", url, "qwen3:1.7b", "", Server.OLLAMA, null);
        assertEquals("ok", model.answer(ModelRequest.text("s", "q", 1_024)));
        assertEquals(1_024L, ((Number) ((Map<?, ?>) Json.parse(requestBody)).get("max_tokens")).longValue());
        model.answer(ModelRequest.text("s", "q"));
        assertEquals((long) ModelRequest.FEW_PARAGRAPHS, ((Number) ((Map<?, ?>) Json.parse(requestBody)).get("max_tokens")).longValue());

        server.stop(0);
        // what Ollama answers when the cap stops a model that writes on
        String cut = serve(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"{\\n  \\\"answer\\\": \\\"The menu holds\"},"
                + "\"finish_reason\":\"length\"}],\"usage\":{\"completion_tokens\":20}}");
        ModelException stopped = assertThrows(ModelException.class,
                () -> new OpenAiCompatibleModel("Ollama", cut, "qwen3:1.7b", "", Server.OLLAMA, null).answer(ModelRequest.text("s", "q", 20)));
        assertTrue(stopped.getMessage().startsWith("Ollama was stopped: its answer ran past the 20 tokens it may take."), stopped.getMessage());
    }

    @Test
    void waitsLongerForTheAnswerToALongQuestion() {
        assertEquals(OpenAiCompatibleModel.SHORTEST_WAIT, OpenAiCompatibleModel.waitFor(ModelRequest.text("s", "q")));
        assertEquals(Duration.ofSeconds(60 + 250), OpenAiCompatibleModel.waitFor(ModelRequest.text("s".repeat(4_000), "q".repeat(6_000))),
                "the instructions are read too");
        assertEquals(OpenAiCompatibleModel.LONGEST_WAIT, OpenAiCompatibleModel.waitFor(ModelRequest.text("s", "q".repeat(100_000))));
    }

    @Test
    void givesAShorterPageToAModelOllamaRunsOnTheProcessor() throws Exception {
        String onProcessor = serve(200, "{\"models\":[{\"name\":\"other:7b\",\"size\":100,\"size_vram\":100},"
                + "{\"name\":\"qwen2.5:7b\",\"size\":6915411148,\"size_vram\":0},{\"name\":\"llava:latest\",\"size\":100,\"size_vram\":40}]}");
        int whole = new OpenAiCompatibleModel("The server", onProcessor, "qwen2.5:7b", "", Server.OTHER, null).maxTreeAndElementsChars();
        for (String slow : List.of("qwen2.5:7b", "llava")) {
            OpenAiCompatibleModel model = new OpenAiCompatibleModel("Ollama", onProcessor, slow, "", Server.OLLAMA, null);
            assertEquals(OpenAiCompatibleModel.MAX_PAGE_CHARS_ON_PROCESSOR, model.maxTreeAndElementsChars(), slow);
            assertEquals(OpenAiCompatibleModel.MAX_PAGE_CHARS_ON_PROCESSOR, model.maxPageChars(), slow);
        }
        for (String fastOrUnknown : List.of("other:7b", "not-loaded")) {
            assertEquals(whole, new OpenAiCompatibleModel("Ollama", onProcessor, fastOrUnknown, "", Server.OLLAMA, null).maxTreeAndElementsChars(),
                    fastOrUnknown);
        }
        server.stop(0);
        String silent = serve(500, "not JSON");
        assertEquals(whole, new OpenAiCompatibleModel("Ollama", silent, "qwen2.5:7b", "", Server.OLLAMA, null).maxTreeAndElementsChars());
    }

    @Test
    void knowsASmallModelOfOllamaByItsParameters() throws Exception {
        String small = serve(200, "{\"model_info\":{\"general.parameter_count\":2031739904}}");
        assertTrue(new OpenAiCompatibleModel("Ollama", small, "qwen3:1.7b", "", Server.OLLAMA, null).isSmall());
        assertTrue(requestBody.contains("qwen3:1.7b"), requestBody);
        assertFalse(new OpenAiCompatibleModel("The server", small, "qwen3:1.7b", "", Server.OTHER, null).isSmall(), "another server is not asked");
        server.stop(0);
        assertFalse(new OpenAiCompatibleModel("Ollama", serve(200, "{\"model_info\":{\"general.parameter_count\":7615616512}}"), "qwen2.5:7b", "",
                Server.OLLAMA, null).isSmall());
        server.stop(0);
        assertFalse(new OpenAiCompatibleModel("Ollama", serve(500, "not JSON"), "qwen3:1.7b", "", Server.OLLAMA, null).isSmall(), "not known");
    }

    @Test
    void listsTheModelsAnOpenAiCompatibleServerServes() throws Exception {
        // what Ollama answers on /v1/models
        String url = serve(200, "{\"object\":\"list\",\"data\":[{\"id\":\"qwen2.5:7b\",\"object\":\"model\"},"
                + "{\"id\":\"llama3.2-vision\",\"object\":\"model\"}]}");
        assertEquals(List.of("llama3.2-vision", "qwen2.5:7b"), OpenAiCompatibleModel.models("Ollama", url + "/v1", "", true, null));
    }

    @Test
    void saysWhyAServerListsNoModels() throws Exception {
        String url = serve(401, "{\"error\":{\"message\":\"invalid key\"}}");
        ModelException refused = assertThrows(ModelException.class, () -> OpenAiCompatibleModel.models("The server", url, "k", false, null));
        assertTrue(refused.getMessage().contains("HTTP 401") && refused.getMessage().contains("invalid key"), refused.getMessage());
    }

    @Test
    void listsClaudesModels() throws Exception {
        String url = serve(200, """
                {"data":[{"type":"model","id":"claude-sonnet-5-5","display_name":"Claude Sonnet 5.5","created_at":"2026-01-01T00:00:00Z"},
                         {"type":"model","id":"claude-opus-5-5","display_name":"Claude Opus 5.5","created_at":"2026-01-01T00:00:00Z"}],
                 "has_more":false,"first_id":"claude-sonnet-5-5","last_id":"claude-opus-5-5"}""");
        assertEquals(List.of("claude-opus-5-5", "claude-sonnet-5-5"), ClaudeModel.models("test-key", url, null));
    }

    @Test
    void saysWhichModelOllamaLacks() throws Exception {
        String url = serve(404, "{\"error\":{\"message\":\"model not found\"}}");
        ModelException missing = assertThrows(ModelException.class,
                () -> new OpenAiCompatibleModel("Ollama", url, "qwen", "", Server.OLLAMA, null).answer(ModelRequest.text("s", "q")));
        assertTrue(missing.getMessage().contains("ollama pull qwen"), missing.getMessage());
    }

    @Test
    void saysAModelDoesNotReadImages() throws Exception {
        // what Ollama answers when a text-only model is sent a screenshot
        String url = serve(400, "{\"error\":{\"message\":\"{\\\"error\\\":{\\\"code\\\":400,\\\"message\\\":\\\"Multimodal data provided, "
                + "but model does not support multimodal requests.\\\"}}\",\"type\":\"invalid_request_error\"}}");
        ModelException textOnly = assertThrows(ModelException.class,
                () -> new OpenAiCompatibleModel("Ollama", url, "qwen2.5:3b", "", Server.OLLAMA, null).answer(new ModelRequest("s", "q", PNG)));
        assertTrue(textOnly.getMessage().startsWith("qwen2.5:3b does not read images"), textOnly.getMessage());
    }

    @Test
    void asksClaudeWithTheImageAndTheServerSideFallback() throws Exception {
        String url = serve(200, """
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[{"type":"text","text":"{\\"action\\":\\"done\\"}"}],
                 "stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":3,"output_tokens":2}}""");
        ClaudeModel claude = new ClaudeModel("claude-opus-5-5", "test-key", url, null);
        assertEquals("{\"action\":\"done\"}", claude.answer(new ModelRequest("system", "Next?", PNG)));
        Map<?, ?> sent = (Map<?, ?>) Json.parse(requestBody);
        assertEquals("claude-opus-5-5", sent.get("model"));
        assertEquals("default", sent.get("fallbacks"));
        assertTrue(betaHeader.contains(ClaudeModel.FALLBACK_BETA), betaHeader);
        List<?> content = (List<?>) ((Map<?, ?>) ((List<?>) sent.get("messages")).getFirst()).get("content");
        assertEquals("image", ((Map<?, ?>) content.getFirst()).get("type"));
        assertEquals("text", ((Map<?, ?>) content.get(1)).get("type"));
    }

    @Test
    void asksAModelWithoutFallbacksWithoutThem() throws Exception {
        String url = serve(200, """
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-haiku-5-5",
                 "content":[{"type":"text","text":"ok"}],"stop_reason":"end_turn","stop_sequence":null,
                 "usage":{"input_tokens":1,"output_tokens":1}}""");
        new ClaudeModel("claude-haiku-5-5", "test-key", url, null).answer(ModelRequest.text("s", "q"));
        assertFalse(((Map<?, ?>) Json.parse(requestBody)).containsKey("fallbacks"));
    }

    @Test
    void saysClaudeDeclined() throws Exception {
        String url = serve(200, """
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5","content":[],
                 "stop_reason":"refusal","stop_sequence":null,
                 "stop_details":{"type":"refusal","category":null,"explanation":"not this one"},
                 "usage":{"input_tokens":1,"output_tokens":0}}""");
        ModelException declined = assertThrows(ModelException.class,
                () -> new ClaudeModel("claude-opus-5-5", "test-key", url, null).answer(ModelRequest.text("s", "q")));
        assertEquals("Claude declined to answer: not this one", declined.getMessage());
    }

    @Test
    void saysTheKeyWasRefused() throws Exception {
        String url = serve(401, "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}");
        ModelException refused = assertThrows(ModelException.class,
                () -> new ClaudeModel("claude-opus-5-5", "bad", url, null).answer(ModelRequest.text("s", "q")));
        assertTrue(refused.getMessage().contains("refused the API key"), refused.getMessage());
    }

    /** An Ollama that holds the model or not, and tells the requests it was sent, in order. */
    private String ollama(boolean holdsTheModel, List<String> asked) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            asked.add(exchange.getRequestURI().getPath() + (body.contains("keep_alive") ? " " + body : ""));
            String answer = exchange.getRequestURI().getPath().equals("/api/ps")
                    ? "{\"models\":[" + (holdsTheModel ? "{\"name\":\"m:latest\",\"size\":10,\"size_vram\":10}" : "") + "]}"
                    : "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}";
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void unloadsTheOllamaModelItHadLoadedWhenTheProgramEndsAndNoOther() throws Exception {
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        ModelSettings settings = new ModelSettings(ModelSettings.Provider.OLLAMA, ollama(false, asked), "m", "");
        try (ModelProviders models = new ModelProviders()) {
            models.of(settings).answer(ModelRequest.text("s", "q"));
            models.of(settings).answer(ModelRequest.text("s", "q"));
        }
        assertEquals(List.of("/api/ps", "/v1/chat/completions", "/v1/chat/completions"), asked.subList(0, 3));
        assertTrue(asked.getLast().startsWith("/api/generate {") && asked.getLast().contains("\"keep_alive\":0"), asked.toString());
        server.stop(0);

        asked.clear();
        try (ModelProviders models = new ModelProviders()) {
            models.of(new ModelSettings(ModelSettings.Provider.OLLAMA, ollama(true, asked), "m", "")).answer(ModelRequest.text("s", "q"));
        }
        assertEquals(List.of("/api/ps", "/v1/chat/completions"), asked, "in memory before JTests asked: another program's");
        server.stop(0);

        asked.clear();
        try (ModelProviders models = new ModelProviders()) {
            models.of(new ModelSettings(ModelSettings.Provider.OLLAMA, ollama(false, asked), "m", ""));
        }
        assertEquals(List.of(), asked, "never asked, so never loaded");
    }

    @Test
    void unloadsTheOllamaModelLeftForAnother() throws Exception {
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        ModelSettings settings = new ModelSettings(ModelSettings.Provider.OLLAMA, ollama(false, asked), "m", "");
        try (ModelProviders models = new ModelProviders()) {
            models.of(settings).answer(ModelRequest.text("s", "q"));
            models.letGo();
            for (int i = 0; i < 100 && asked.size() < 3; i++) Thread.sleep(20);
            assertTrue(asked.getLast().startsWith("/api/generate"), asked.toString());
        }
        assertEquals(3, asked.size(), "unloaded once: " + asked);
    }

    @Test
    void unloadsTheOllamaModelItForgetsWhenTheCertificatesTrustedChange(@TempDir Path folder) throws Exception {
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (ModelProviders models = new ModelProviders()) {
            models.of(new ModelSettings(ModelSettings.Provider.OLLAMA, ollama(false, asked), "m", "")).answer(ModelRequest.text("s", "q"));
            models.trust(new TrustedCertificates(folder));
            for (int i = 0; i < 100 && asked.size() < 3; i++) Thread.sleep(20);
        }
        assertEquals(3, asked.size(), asked.toString());
        assertTrue(asked.getLast().startsWith("/api/generate"), asked.toString());
    }
}
