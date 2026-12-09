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
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMapMarkdown;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.Site;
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
        assertEquals("disconnected", ((Map<?, ?>) json(BuildApi.STATE, null)).get("connection"));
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

    /** A site, Shop, and its test OrderTea — logging in with {@code login}, its other steps those given — the chat works on. */
    private void workOnATest(List<BrowserStep> login, BrowserStep... steps) throws Exception {
        json(WorkbenchApi.SITE_SAVE, "{\"name\":\"Shop\",\"url\":\"https://shop.example/\"}");
        application.workbench().library().save("shop", TestPlan.ofActions("OrderTea", "Order tea", URI.create("https://shop.example/"), login, false,
                null, List.of(steps)));
        json(BuildApi.TEST, "{\"site\":\"shop\",\"name\":\"OrderTea\"}");
    }

    private static BrowserStep click(String text, String caption) {
        return new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, text), null, caption);
    }

    private static List<?> captions(Map<?, ?> state) {
        return ((List<?>) state.get("steps")).stream().map(step -> ((Map<?, ?>) step).get("caption")).toList();
    }

    @Test
    void changesTheStepsFromTheirButtonsAndSaysSoInTheChat() throws Exception {
        workOnATest(List.of(), click("Orders", "Open the orders"), click("Tea", "Choose the tea"));
        Map<?, ?> renamed = (Map<?, ?>) json(BuildApi.STEP_RENAME, "{\"number\":2,\"caption\":\"Open the list of orders\"}");
        assertEquals(List.of(Map.of("kind", "user", "text", "rename step 2: Open the list of orders"),
                Map.of("kind", "done", "text", "Step 2 now reads: Open the list of orders")), renamed.get("chat"), "the chat reads as if it was typed");
        assertEquals(List.of("Choose the tea", "Open the list of orders"),
                captions((Map<?, ?>) json(BuildApi.STEP_MOVE, "{\"number\":3,\"target\":2,\"before\":true}")));
        assertEquals(List.of("Open the list of orders", "Choose the tea"),
                captions((Map<?, ?>) json(BuildApi.STEP_MOVE, "{\"number\":2,\"target\":3,\"before\":false}")));
        Map<?, ?> removed = (Map<?, ?>) json(BuildApi.STEP_REMOVE, "{\"number\":3}");
        assertEquals(List.of("Open the list of orders"), captions(removed));
        Map<?, ?> said = (Map<?, ?>) ((List<?>) removed.get("chat")).get(((List<?>) removed.get("chat")).size() - 2);
        assertEquals(Map.of("kind", "user", "text", "remove step 3"), said);
        Map<?, ?> byHand = (Map<?, ?>) json(BuildApi.STEP_LOGIN_BY_HAND, "{}");
        assertEquals(true, ((Map<?, ?>) byHand.get("login")).get("byHand"));
        assertEquals(List.of("Open the list of orders"), application.workbench().library().plan("shop", "OrderTea").steps().stream()
                .map(step -> step.action().caption()).toList(), "every change saved");

        HttpResponse<String> opening = send(BuildApi.STEP_REMOVE, "{\"number\":1}");
        assertEquals(409, opening.statusCode(), "refused as the typed message is: step 1 opens the site");
        assertTrue(opening.body().contains("Step 1 opens the site"), opening.body());
        assertEquals(400, send(BuildApi.STEP_REMOVE, "{\"number\":\"three\"}").statusCode());
        assertEquals(400, send(BuildApi.STEP_MOVE, "{\"number\":2}").statusCode());
    }

    @Test
    void saysWhenTheSitesLoginWouldSettleARefusal() throws Exception {
        workOnATest(List.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), BrowserStep.USERNAME, "Type your username")),
                click("Orders", "Open the orders"));
        HttpResponse<String> demo = send(BuildApi.DEMO, "{\"pauseMs\":1000}");
        assertEquals(409, demo.statusCode(), demo.body());
        Map<?, ?> refusal = (Map<?, ?>) Json.parse(demo.body());
        assertEquals(true, refusal.get("needsLogin"), "the page offers to give the login there");
        assertTrue(refusal.get("error").toString().startsWith("This test logs in"), demo.body());

        HttpResponse<String> other = send(BuildApi.STEP_REMOVE, "{\"number\":1}");
        assertEquals(409, other.statusCode());
        assertFalse(((Map<?, ?>) Json.parse(other.body())).containsKey("needsLogin"), "any other refusal is the error alone");
        json(WorkbenchApi.LOGIN, "{\"site\":\"shop\",\"username\":\"bob\",\"password\":\"pw-bob-1\"}");
        HttpResponse<String> given = send(BuildApi.DEMO, "{\"pauseMs\":1000}");
        assertEquals(409, given.statusCode(), "the login given, the demo goes on to open the site: here, there is no browser");
        assertFalse(((Map<?, ?>) Json.parse(given.body())).containsKey("needsLogin"), given.body());
    }

    @Test
    void tellsTheTestsJTestsCanShowAndAMapThatStoppedAtTheLogin() throws Exception {
        workOnATest(List.of(), click("Orders", "Open the orders"));
        application.workbench().workspace().writeSource("shop", "ByHand", "class ByHand {}");
        Map<String, Object> demoable = new java.util.TreeMap<>();
        for (Object test : (List<?>) json(WorkbenchApi.TESTS + "?site=shop", null)) demoable.put((String) ((Map<?, ?>) test).get("name"), ((Map<?, ?>) test).get("demoable"));
        assertEquals(Map.of("ByHand", false, "OrderTea", true), demoable);

        assertEquals(false, ((Map<?, ?>) json(WorkbenchApi.SITE_MAP + "?site=shop", null)).get("needsLogin"));
        application.workbench().workspace().writeSiteMap("shop", SiteMapMarkdown.write(new SiteMap("https://shop.example", "2026-12-09 10:00",
                "The site asks for a login: give it, then analyse the site again to map the pages behind it.", List.of(), "")));
        Map<?, ?> map = (Map<?, ?>) json(WorkbenchApi.SITE_MAP + "?site=shop", null);
        assertEquals(true, map.get("needsLogin"), "as the map's file tells it, after a restart");
        assertTrue(map.get("note").toString().startsWith("The site asks for a login"));
    }

    @Test
    void refusesWhatCannotBeDoneNowWithAReason() throws Exception {
        HttpResponse<String> next = send(BuildApi.SAY, "{\"message\":\"Add the backpack\"}");
        assertEquals(409, next.statusCode());
        assertTrue(((Map<?, ?>) Json.parse(next.body())).get("error").toString().contains("Choose a test"));
        assertEquals(409, send(BuildApi.CONNECT, "{\"site\":\"nowhere\"}").statusCode());
        assertEquals(409, send(WorkbenchApi.SITE_SAVE, "{\"name\":\"x\",\"url\":\"file:///etc/passwd\"}").statusCode());
        HttpResponse<String> itself = send(WorkbenchApi.SITE_SAVE, "{\"name\":\"Me\",\"url\":\"" + server.url() + "\"}");
        assertEquals(409, itself.statusCode(), "JTests itself is not a site to test: its page would act on it");
        assertTrue(itself.body().contains("is this JTests itself"), itself.body());
        // a site kept from an earlier session, whose address is this JTests's now: as the workspace's file holds it
        String me = "me";
        application.workbench().workspace().saveSites(List.of(new Site(me, "Me", server.url())));
        HttpResponse<String> mapped = send(WorkbenchApi.SITE_MAP_ANALYSE, "{\"site\":\"" + me + "\"}");
        assertEquals(409, mapped.statusCode(), "nor a site to map: its links would act on it");
        assertTrue(mapped.body().contains("is this JTests itself"), mapped.body());
        HttpResponse<String> run = send(WorkbenchApi.RUN_START, "{\"site\":\"" + me + "\",\"tests\":[\"OrderTea\"]}");
        assertEquals(409, run.statusCode(), "nor a site to run tests on");
        assertTrue(run.body().contains("is this JTests itself"), run.body());
        assertEquals(409, send(WorkbenchApi.TESTS + "?site=..%2Fetc", null).statusCode());
        assertEquals(400, send(JTestsApi.MODEL, "{\"provider\":\"gpt\"}").statusCode());
        assertEquals(400, send(WorkbenchApi.SUITE_SAVE, "{\"site\":\"x\",\"tests\":\"OrderTea\"}").statusCode());
    }
}
