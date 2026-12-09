package org.jtools.jtests.api;

/*-
 * #%L
 * JTests API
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The API's contract — the JSON, the refusals, what never goes out — with no browser, no model and no run. */
class JTestsApiTest {

    /** An executor that compiles everything and runs nothing: the API's tests do not run tests. */
    static final class NoExecutor implements TestExecutor {
        @Override
        public void compile(Path sources, List<String> classNames, Path classes) {}

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) throws TestExecutionException {
            throw new TestExecutionException("no runs in this test");
        }
    }

    private final HttpClient http = HttpClient.newHttpClient();
    private WebServer server;
    private JTests application;

    @BeforeEach
    void start(@TempDir Path workspace) throws Exception {
        application = new JTests(visible -> { throw new BrowserException("no browser in this test"); },
                settings -> { throw new AssertionError("no model is asked"); }, ModelSettingsStore.inMemory(),
                new Workbench(new Workspace(workspace), new NoExecutor(), Map::of));
        server = JTestsApi.endpoints(new WebServer(), application).start("127.0.0.1", 0);
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private HttpResponse<String> send(String path, String jsonBody) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(server.url() + path.substring(1)));
        if (jsonBody != null) request.POST(HttpRequest.BodyPublishers.ofString(jsonBody)).header("Content-Type", "application/json");
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private Object json(String path, String jsonBody) throws Exception {
        HttpResponse<String> response = send(path, jsonBody);
        assertEquals(200, response.statusCode(), response.body());
        return Json.parse(response.body());
    }

    @Test
    void answersTheChatDisconnectedAndNoModel() throws Exception {
        assertEquals("disconnected", ((Map<?, ?>) json(GuideApi.STATE, null)).get("connection"));
        assertEquals("none", ((Map<?, ?>) json(JTestsApi.MODEL, null)).get("provider"));
    }

    @Test
    void keepsTheApiKeyToItself() throws Exception {
        HttpResponse<String> chosen = send(JTestsApi.MODEL, "{\"provider\":\"claude\",\"model\":\"claude-opus-5-5\",\"apiKey\":\"sk-ant-secret\"}");
        assertEquals(200, chosen.statusCode());
        assertFalse(chosen.body().contains("sk-ant-secret"));
        Map<?, ?> model = (Map<?, ?>) Json.parse(chosen.body());
        assertEquals(true, model.get("apiKeySet"));
        assertEquals(true, model.get("remote"));
    }

    @Test
    void keepsASitesLoginForTheSessionWithoutEverAnsweringIt() throws Exception {
        Map<?, ?> site = (Map<?, ?>) json(WorkbenchApi.SITE_SAVE, "{\"name\":\"My Shop\",\"url\":\"https://shop.example/login\"}");
        assertEquals("my-shop", site.get("id"));
        assertEquals(false, site.get("loginSet"));
        HttpResponse<String> login = send(WorkbenchApi.LOGIN, "{\"site\":\"my-shop\",\"username\":\"bob\",\"password\":\"pw-bob-1\"}");
        assertTrue(login.body().contains("\"loginSet\":true"), login.body());
        assertFalse(login.body().contains("pw-bob-1") || login.body().contains("bob\""));
        List<?> sites = (List<?>) json(WorkbenchApi.SITES, null);
        assertEquals(1, sites.size());
        assertFalse(send(WorkbenchApi.SITES, null).body().contains("pw-bob-1"));
        assertEquals(List.of(), json(WorkbenchApi.TESTS + "?site=my-shop", null));
    }

    @Test
    void refusesASitesLoginAsTheModelOrItsKey() throws Exception {
        json(WorkbenchApi.SITE_SAVE, "{\"name\":\"My Shop\",\"url\":\"https://shop.example/login\"}");
        json(WorkbenchApi.LOGIN, "{\"site\":\"my-shop\",\"username\":\"standard_user\",\"password\":\"pw-shop-1\"}");
        // what a browser's password manager fills into the model's form: the username as the model, the password as the key
        HttpResponse<String> filled = send(JTestsApi.MODEL,
                "{\"provider\":\"ollama\",\"url\":\"http://127.0.0.1:11434\",\"model\":\"standard_user\",\"apiKey\":\"pw-shop-1\"}");
        assertEquals(409, filled.statusCode(), filled.body());
        assertFalse(filled.body().contains("pw-shop-1"));
        assertEquals(409, send(JTestsApi.MODEL, "{\"provider\":\"ollama\",\"url\":\"http://127.0.0.1:11434\",\"model\":\"qwen2.5:7b\",\"apiKey\":\"pw-shop-1\"}").statusCode());
        assertEquals(409, send(JTestsApi.MODELS_AVAILABLE, "{\"provider\":\"ollama\",\"url\":\"http://127.0.0.1:11434\",\"apiKey\":\"pw-shop-1\"}").statusCode(),
                "nor sent to list the models");
        Map<?, ?> chosen = (Map<?, ?>) json(JTestsApi.MODEL, "{\"provider\":\"ollama\",\"url\":\"http://127.0.0.1:11434\",\"model\":\"qwen2.5:7b\",\"apiKey\":\"\"}");
        assertEquals("qwen2.5:7b", chosen.get("model"));
        assertEquals(false, chosen.get("apiKeySet"));
    }

    @Test
    void refusesWhatCannotBeDoneNowWithAReason() throws Exception {
        HttpResponse<String> next = send(GuideApi.SAY, "{\"message\":\"Add the backpack\"}");
        assertEquals(409, next.statusCode());
        assertTrue(((Map<?, ?>) Json.parse(next.body())).get("error").toString().contains("Choose a test"));
        assertEquals(409, send(GuideApi.CONNECT, "{\"site\":\"nowhere\"}").statusCode());
        assertEquals(409, send(WorkbenchApi.SITE_SAVE, "{\"name\":\"x\",\"url\":\"file:///etc/passwd\"}").statusCode());
        HttpResponse<String> itself = send(WorkbenchApi.SITE_SAVE, "{\"name\":\"Me\",\"url\":\"" + server.url() + "\"}");
        assertEquals(409, itself.statusCode(), "JTests itself is not a site to test: its page would act on it");
        assertTrue(itself.body().contains("is this JTests itself"), itself.body());
        String me = application.workbench().sites().save("", "Me", server.url()).id();
        HttpResponse<String> mapped = send(WorkbenchApi.SITE_MAP_ANALYSE, "{\"site\":\"" + me + "\"}");
        assertEquals(409, mapped.statusCode(), "nor a site to map: its links would act on it");
        assertTrue(mapped.body().contains("is this JTests itself"), mapped.body());
        assertEquals(409, send(WorkbenchApi.TESTS + "?site=..%2Fetc", null).statusCode());
        assertEquals(400, send(JTestsApi.MODEL, "{\"provider\":\"gpt\"}").statusCode());
        assertEquals(400, send(WorkbenchApi.SUITE_SAVE, "{\"site\":\"x\",\"tests\":\"OrderTea\"}").statusCode());
    }
}
