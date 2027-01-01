package org.jtools.jtests.api;

/*-
 * #%L
 * JTests API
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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.Platform;
import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.document.DocumentText;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMapMarkdown;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.RunnableParts;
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
    private Path folder;
    /** What a ready-to-run suite carries; none, as for a JTests run from its classes, until a test gives some. */
    private volatile RunnableParts parts;

    @BeforeEach
    void start(@TempDir Path folder) throws Exception {
        this.folder = folder;
        application = new JTests(visible -> { throw new BrowserException("no browser in this test"); },
                settings -> { throw new AssertionError("no model is asked"); }, ModelSettingsStore.inMemory(),
                new Workbench(new Workspace(folder.resolve("workspace")), new NoExecutor(), Map::of, () -> {
                    if (parts == null) throw new JTestsException("no ready-to-run suite in this test");
                    return parts;
                }));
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

    /** A file sent as it is, as the page sends a document. */
    private HttpResponse<String> sendFile(String path, byte[] file) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(server.url() + path.substring(1))).POST(HttpRequest.BodyPublishers.ofByteArray(file))
                .header("Content-Type", "application/octet-stream").build(), HttpResponse.BodyHandlers.ofString());
    }

    private Object json(String path, String jsonBody) throws Exception {
        HttpResponse<String> response = send(path, jsonBody);
        assertEquals(200, response.statusCode(), response.body());
        return Json.parse(response.body());
    }

    @Test
    void refusesInThePagesLanguageOnEveryView() throws Exception {
        String unnamed = "{\"id\": \"\", \"name\": \"\", \"url\": \"https://shop.example/\"}";
        HttpResponse<String> english = send(WorkbenchApi.SITE_SAVE, unnamed);
        assertEquals(409, english.statusCode());
        assertTrue(english.body().contains("Give the site a name."), english.body());
        HttpResponse<String> french = http.send(HttpRequest.newBuilder(URI.create(server.url() + WorkbenchApi.SITE_SAVE.substring(1)))
                .POST(HttpRequest.BodyPublishers.ofString(unnamed)).header("Content-Type", "application/json")
                .header("Accept-Language", "fr").build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(409, french.statusCode());
        assertTrue(french.body().contains("Donnez un nom au site."), french.body());
    }

    @Test
    void saysWhichFfmpegWritesTheMoviesAndRunsNoFileButAnFfmpeg() throws Exception {
        Map<?, ?> ffmpeg = (Map<?, ?>) json(FfmpegApi.FFMPEG, null);
        assertEquals("https://ffmpeg.org/download.html", ffmpeg.get("whereToGet"));
        assertEquals("idle", ((Map<?, ?>) ffmpeg.get("download")).get("status"));
        assertTrue(ffmpeg.get("buildPage").toString().startsWith("https://github.com/BtbN/FFmpeg-Builds/releases/tag/"));
        Path notFfmpeg = Files.writeString(folder.resolve("notes.txt"), "not a program");
        HttpResponse<String> refused = send(FfmpegApi.CHOOSE, "{\"path\": " + Json.write(notFfmpeg.toString()) + "}");
        assertEquals(409, refused.statusCode());
        assertTrue(refused.body().contains("No FFmpeg at"), refused.body());
        assertEquals(null, ((Map<?, ?>) json(FfmpegApi.FFMPEG, null)).get("chosen"), "nothing kept of a refusal");
    }

    @Test
    void servesADemosMovieByItsNameOnlyAndSaysTheFormatsWritten() throws Exception {
        assertTrue(((List<?>) ((Map<?, ?>) json(FfmpegApi.FFMPEG, null)).get("formats")).contains("gif"), "a GIF always: JTests writes it");
        Files.createDirectories(folder.resolve("exports"));
        Path movie = Files.write(folder.resolve("exports/SeeOrders-demo-20261216-101500.gif"), new byte[] {'G', 'I', 'F'});
        HttpResponse<byte[]> download = http.send(HttpRequest.newBuilder(URI.create(server.url() + DemosApi.FILE.substring(1)
                + "?name=SeeOrders-demo-20261216-101500.gif&download=1")).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, download.statusCode());
        assertEquals("image/gif", download.headers().firstValue("Content-Type").orElse(""));
        assertEquals("attachment; filename=\"SeeOrders-demo-20261216-101500.gif\"", download.headers().firstValue("Content-Disposition").orElse(""));
        assertTrue(java.util.Arrays.equals(Files.readAllBytes(movie), download.body()));
        Files.writeString(folder.resolve("exports/shop-SeeOrders-linux.tar.gz"), "suite");
        for (String name : List.of("..%2Fworkspace%2Fsites.json", "shop-SeeOrders-linux.tar.gz", "SeeOrders-demo-20261216-101501.gif")) {
            assertEquals(404, send(DemosApi.FILE + "?name=" + name, null).statusCode(), name);
        }
        HttpResponse<String> unknown = send(BuildApi.DEMO, "{\"movie\": \"avi\"}");
        assertEquals(400, unknown.statusCode(), unknown.body());
    }

    @Test
    void listsPlaysAPartOfAndDeletesTheDemosMovies() throws Exception {
        Files.createDirectories(folder.resolve("exports"));
        Files.write(folder.resolve("exports/SeeOrders-demo-20261216-101500.gif"), new byte[] {'G', 'I', 'F', '8', '9', 'a'});
        Files.writeString(folder.resolve("exports/shop-SeeOrders-linux.tar.gz"), "suite");
        Map<?, ?> demos = (Map<?, ?>) json(DemosApi.DEMOS, null);
        List<?> movies = (List<?>) demos.get("movies");
        assertEquals(1, movies.size(), "the movies only");
        Map<?, ?> movie = (Map<?, ?>) movies.getFirst();
        assertEquals("SeeOrders", movie.get("test"));
        assertEquals("gif", movie.get("format"));
        assertEquals(6, ((Number) movie.get("size")).intValue());
        assertEquals(null, demos.get("conversion"));

        HttpResponse<byte[]> part = http.send(HttpRequest.newBuilder(URI.create(server.url() + DemosApi.FILE.substring(1)
                + "?name=SeeOrders-demo-20261216-101500.gif")).header("Range", "bytes=3-").build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(206, part.statusCode());
        assertEquals("bytes 3-5/6", part.headers().firstValue("Content-Range").orElse(""));
        assertEquals("89a", new String(part.body()));
        assertEquals(404, send(DemosApi.FILE + "?name=shop-SeeOrders-linux.tar.gz", null).statusCode());

        assertEquals(409, send(DemosApi.CONVERT, "{\"name\": \"SeeOrders-demo-20261216-101500.gif\", \"format\": \"gif\"}").statusCode(),
                "already a GIF, whatever FFmpeg this computer has");
        assertEquals(409, send(DemosApi.DELETE, "{\"name\": \"shop-SeeOrders-linux.tar.gz\"}").statusCode(), "a movie only");
        Map<?, ?> deleted = (Map<?, ?>) json(DemosApi.DELETE, "{\"name\": \"SeeOrders-demo-20261216-101500.gif\"}");
        assertEquals(List.of(), deleted.get("movies"));
        assertTrue(Files.exists(folder.resolve("exports/shop-SeeOrders-linux.tar.gz")));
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
    void listsTheModelsOnItsOwnOnlyFromAServerOnThisComputer() throws Exception {
        // no model is asked in this test: a request sent would fail it
        for (String unasked : List.of("{\"provider\":\"claude\",\"apiKey\":\"sk-ant-secret\",\"unasked\":true}",
                "{\"provider\":\"openai-compatible\",\"url\":\"https://models.example/v1\",\"apiKey\":\"sk-secret\",\"unasked\":true}")) {
            assertEquals(Map.of("askFirst", true), json(JTestsApi.MODELS_AVAILABLE, unasked), "the key leaves on a click only: " + unasked);
        }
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
    void playsATestsVariantsOnlyOnceTheSiteLetsThemSendItsForms() throws Exception {
        workOnATest(List.of(), click("Orders", "Open the orders"));
        Map<?, ?> before = (Map<?, ?>) json(VariantsApi.VARIANTS + "?site=shop", null);
        assertEquals(false, before.get("mayPlay"));
        assertEquals(List.of(), before.get("outcomes"));
        HttpResponse<String> refused = send(VariantsApi.PLAY, "{\"site\":\"shop\",\"test\":\"OrderTea\"}");
        assertEquals(409, refused.statusCode());
        assertTrue(refused.body().contains("say first whether they may"), refused.body());

        assertEquals(true, ((Map<?, ?>) json(VariantsApi.ALLOW, "{\"site\":\"shop\",\"allowed\":true}")).get("mayPlay"));
        assertEquals(true, ((Map<?, ?>) ((List<?>) json(WorkbenchApi.SITES, null)).getFirst()).get("variantsMaySend"), "kept with the site");
        json(VariantsApi.PLAY, "{\"site\":\"shop\",\"test\":\"OrderTea\"}");
        Map<?, ?> ended = (Map<?, ?>) json(VariantsApi.VARIANTS + "?site=shop", null);
        for (int wait = 0; wait < 100 && Boolean.TRUE.equals(ended.get("running")); wait++) {
            Thread.sleep(50);
            ended = (Map<?, ?>) json(VariantsApi.VARIANTS + "?site=shop", null);
        }
        assertEquals(false, ended.get("running"));
        assertEquals("OrderTea", ended.get("test"));
        assertTrue(ended.get("note").toString().contains("no browser in this test"), ended.toString());
        assertEquals(409, send(VariantsApi.KEEP, "{\"site\":\"shop\",\"variant\":\"OrderTeaLimit01\",\"check\":0}").statusCode());
    }

    @Test
    void sendsADocumentToAModelOnTheInternetOnlyOnceTheUserLetsIt() throws Exception {
        workOnATest(List.of(), click("Orders", "Open the orders"));
        Map<?, ?> none = (Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null);
        assertEquals(false, none.get("askFirst"), "no model chosen");
        json(JTestsApi.MODEL, "{\"provider\":\"ollama\",\"url\":\"http://127.0.0.1:11434\",\"model\":\"qwen3:1.7b\",\"apiKey\":\"\"}");
        assertEquals(false, ((Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null)).get("askFirst"), "an Ollama on this computer");
        json(JTestsApi.MODEL, "{\"provider\":\"ollama\",\"url\":\"http://gpu.example:11434\",\"model\":\"qwen3:1.7b\",\"apiKey\":\"\"}");
        assertEquals(true, ((Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null)).get("askFirst"), "an Ollama on another computer");
        assertEquals(List.of(), none.get("documents"));
        json(JTestsApi.MODEL, "{\"provider\":\"claude\",\"model\":\"claude-opus-5-5\",\"apiKey\":\"sk-ant-secret\"}");
        assertEquals(true, ((Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null)).get("askFirst"));
        HttpResponse<String> refused = sendFile(DocumentsApi.READ + "?site=shop&file=manual.md", "# Orders\nOpen the orders.".getBytes(StandardCharsets.UTF_8));
        assertEquals(409, refused.statusCode());
        assertTrue(refused.body().contains("not on this computer"), refused.body());

        assertEquals(false, ((Map<?, ?>) json(DocumentsApi.ALLOW_REMOTE, "{\"site\":\"shop\",\"allowed\":true}")).get("askFirst"));
        HttpResponse<String> sheet = sendFile(DocumentsApi.READ + "?site=shop&file=figures.xlsx", new byte[] {'P', 'K', 3, 4});
        assertEquals(409, sheet.statusCode());
        assertTrue(sheet.body().contains("Word (.docx), LibreOffice Writer (.odt) or PDF"), sheet.body());
        HttpResponse<String> large = sendFile(DocumentsApi.READ + "?site=shop&file=manual.pdf", new byte[DocumentText.MOST_BYTES + 10]);
        assertEquals(409, large.statusCode());
        assertTrue(large.body().contains("larger than JTests reads"), large.body());
        assertEquals(409, send(BuildApi.FROM_DOCUMENT, "{\"site\":\"shop\",\"document\":\"Manual\",\"after\":\"\"}").statusCode(), "no such document");
    }

    @Test
    void buildsTheTestsChosenFromADocumentOneAfterTheOtherAndSaysWhereEachStands() throws Exception {
        workOnATest(List.of(), click("Orders", "Open the orders"));
        application.workbench().workspace().writeDocumentRecord("shop", "Manual", Map.of("file", "manual.md", "partsUnread", 0, "proposals", List.of(
                Map.of("request", "Open the orders and check the list", "section", "Orders", "chosen", true, "test", ""),
                Map.of("request", "Undo", "section", "Orders", "chosen", false, "test", ""),
                Map.of("request", "Remove step 3", "section", "Tea", "chosen", true, "test", ""))));
        assertEquals(Map.of(), json(DocumentsApi.QUEUE + "?site=shop&test=OrderTea", null), "a test no document proposed");

        // no model chosen: the test is made all the same, Build saying what it waits for, as for a request typed
        HttpResponse<String> first = send(BuildApi.FROM_DOCUMENT, "{\"site\":\"shop\",\"document\":\"Manual\",\"after\":\"\"}");
        assertEquals(409, first.statusCode(), first.body());
        Map<?, ?> state = (Map<?, ?>) json(BuildApi.STATE, null);
        String made = (String) state.get("testName");
        assertTrue(made.startsWith("OpenTheOrders"), made);
        assertTrue(((List<?>) state.get("chat")).contains(Map.of("kind", "info", "text", "Test 1 of the 2 chosen from manual.md: JTests builds it now.")), state.toString());
        Map<?, ?> place = (Map<?, ?>) json(DocumentsApi.QUEUE + "?site=shop&test=" + made, null);
        assertEquals("Manual", place.get("document"));
        assertEquals(1, ((Number) place.get("position")).intValue());
        assertEquals(2, ((Number) place.get("of")).intValue());
        assertEquals("Remove step 3", place.get("next"), "the next chosen, an unticked one passed by");
        assertEquals(1, ((Number) place.get("unbuilt")).intValue());
        assertEquals(false, place.get("saved"), "no step made yet");

        // the next one: a request that reads like an order is what the test should do, never done as one
        send(BuildApi.FROM_DOCUMENT, "{\"site\":\"shop\",\"document\":\"Manual\",\"after\":\"" + made + "\"}");
        Map<?, ?> second = (Map<?, ?>) json(BuildApi.STATE, null);
        assertTrue(((String) second.get("testName")).startsWith("RemoveStep"), second.get("testName").toString());
        assertTrue(((List<?>) second.get("chat")).contains(Map.of("kind", "info", "text", "Test 2 of the 2 chosen from manual.md: JTests builds it now.")), second.toString());
        Map<?, ?> last = (Map<?, ?>) json(DocumentsApi.QUEUE + "?site=shop&test=" + second.get("testName"), null);
        assertEquals("", last.get("next"), "none after the last");
        assertEquals(1, ((Number) last.get("unbuilt")).intValue(), "the first is not built: nothing was saved of it");
    }

    @Test
    void startsATestChosenFromADocumentAfterASavedOneWithItsStepsAndSaysWhenTheModelIsSmall() throws Exception {
        workOnATest(List.of(), click("Orders", "Open the orders"), click("Tea", "Choose the tea"));
        application.workbench().workspace().writeDocumentRecord("shop", "Manual", Map.of("file", "manual.md", "partsUnread", 0, "proposals", List.of(
                Map.of("request", "Click Pay and check that the order is paid", "section", "Paying", "chosen", true, "test", ""))));
        Map<?, ?> documents = (Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null);
        assertEquals(List.of("OrderTea"), documents.get("continuable"));
        assertEquals(false, documents.get("smallModel"), "no model chosen");

        Map<?, ?> edited = (Map<?, ?>) json(DocumentsApi.EDIT,
                "{\"site\":\"shop\",\"document\":\"Manual\",\"proposal\":0,\"request\":\"Click Basket\\nclick Pay and check that the order is paid\",\"after\":\"OrderTea\"}");
        Map<?, ?> proposal = (Map<?, ?>) ((List<?>) ((Map<?, ?>) ((List<?>) edited.get("documents")).getFirst()).get("proposals")).getFirst();
        assertEquals("Click Basket; click Pay and check that the order is paid", proposal.get("request"), edited.toString());
        assertEquals("OrderTea", proposal.get("after"));

        // no model chosen: refused, but the test is made all the same, starting with the steps of the test it follows
        assertEquals(409, send(BuildApi.FROM_DOCUMENT, "{\"site\":\"shop\",\"document\":\"Manual\",\"after\":\"\"}").statusCode());
        Map<?, ?> state = (Map<?, ?>) json(BuildApi.STATE, null);
        assertTrue(((String) state.get("testName")).startsWith("ClickBasket"), state.get("testName").toString());
        assertEquals(List.of("Open the orders", "Choose the tea"), captions(state), "OrderTea's steps first");
        Map<?, ?> unbuilt = (Map<?, ?>) ((List<?>) ((Map<?, ?>) ((List<?>) ((Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null))
                .get("documents")).getFirst()).get("proposals")).getFirst();
        assertEquals(false, unbuilt.get("built"), "not saved before Build made a step of its own: still to build, and to edit");
        assertEquals(List.of("OrderTea"), application.workbench().library().tests("shop").stream().map(test -> test.name()).toList());

        json(JTestsApi.MODEL, "{\"provider\":\"ollama\",\"url\":\"http://127.0.0.1:11434\",\"model\":\"qwen3:1.7b\",\"apiKey\":\"\"}");
        assertEquals(true, ((Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null)).get("smallModel"));
        json(JTestsApi.MODEL, "{\"provider\":\"ollama\",\"url\":\"http://127.0.0.1:11434\",\"model\":\"qwen2.5:7b\",\"apiKey\":\"\"}");
        assertEquals(false, ((Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null)).get("smallModel"));
        json(JTestsApi.MODEL, "{\"provider\":\"ollama\",\"url\":\"http://127.0.0.1:11434\",\"model\":\"llama3.2:3b-instruct\",\"apiKey\":\"\"}");
        assertEquals(true, ((Map<?, ?>) json(DocumentsApi.DOCUMENTS + "?site=shop", null)).get("smallModel"));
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
    void downloadsTheTestsAndImportsAFileAfterItsPreview() throws Exception {
        workOnATest(List.of(), click("Orders", "Open the orders"));
        json(WorkbenchApi.LOGIN, "{\"site\":\"shop\",\"username\":\"bob\",\"password\":\"pw-bob-1\"}");
        HttpResponse<byte[]> file = download(WorkbenchApi.TEST_EXPORT + "?site=shop&tests=OrderTea&format=jtests");
        assertEquals(200, file.statusCode());
        assertEquals("attachment; filename=\"shop-tests.jtests.json\"", file.headers().firstValue("Content-Disposition").orElse(""));
        assertTrue(file.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        String text = new String(file.body(), StandardCharsets.UTF_8);
        assertFalse(text.contains("pw-bob-1"), "never the login");
        HttpResponse<byte[]> maven = download(WorkbenchApi.TEST_EXPORT + "?site=shop&suites=&tests=OrderTea&format=maven");
        assertEquals("application/zip", maven.headers().firstValue("Content-Type").orElse(""));
        assertEquals("attachment; filename=\"shop-tests-maven.zip\"", maven.headers().firstValue("Content-Disposition").orElse(""));
        assertEquals("PK", new String(maven.body(), 0, 2, StandardCharsets.US_ASCII));
        assertEquals(400, download(WorkbenchApi.TEST_EXPORT + "?site=shop&tests=OrderTea&format=pdf").statusCode());
        assertEquals(409, download(WorkbenchApi.TEST_EXPORT + "?site=shop&tests=Nothing&format=gradle").statusCode());

        json(WorkbenchApi.SITE_SAVE, "{\"name\":\"Staging\",\"url\":\"https://staging.shop.example/\"}");
        String body = Json.write(Map.of("site", "staging", "file", text));
        Map<?, ?> preview = (Map<?, ?>) json(WorkbenchApi.TEST_IMPORT_PREVIEW, body);
        assertEquals("Shop", preview.get("fromSite"));
        assertEquals(0, ((Number) preview.get("handWritten")).intValue());
        Map<?, ?> test = (Map<?, ?>) ((List<?>) preview.get("tests")).getFirst();
        assertEquals("OrderTea", test.get("name"));
        assertEquals("add", test.get("action"));
        assertEquals(false, test.get("exists"));
        assertEquals(List.of(), json(WorkbenchApi.TESTS + "?site=staging", null), "a preview imports nothing");
        Map<?, ?> done = (Map<?, ?>) json(WorkbenchApi.TEST_IMPORT, body);
        assertEquals("add", ((Map<?, ?>) ((List<?>) done.get("tests")).getFirst()).get("action"));
        assertEquals("OrderTea", ((Map<?, ?>) ((List<?>) json(WorkbenchApi.TESTS + "?site=staging", null)).getFirst()).get("name"));

        // the test Build works on, replaced from a file: Build works on none
        Map<?, ?> replaced = (Map<?, ?>) json(WorkbenchApi.TEST_IMPORT, Json.write(Map.of("site", "shop", "file", text, "replace", true)));
        assertEquals("replace", ((Map<?, ?>) ((List<?>) replaced.get("tests")).getFirst()).get("action"));
        assertEquals("", ((Map<?, ?>) json(BuildApi.STATE, null)).get("testName"));

        HttpResponse<String> foreign = send(WorkbenchApi.TEST_IMPORT, Json.write(Map.of("site", "staging", "file", "{\"tests\": []}")));
        assertEquals(409, foreign.statusCode());
        assertTrue(((Map<?, ?>) Json.parse(foreign.body())).get("error").toString().contains("not a JTests file"), foreign.body());
        assertEquals(400, send(WorkbenchApi.TEST_IMPORT_PREVIEW, "{\"site\":\"staging\",\"file\":\"x\",\"replace\":\"yes\"}").statusCode());
    }

    private HttpResponse<byte[]> download(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(server.url() + path.substring(1))).build(), HttpResponse.BodyHandlers.ofByteArray());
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
        assertEquals(400, send(BuildApi.SAY, "{\"message\":\"what is on the basket page?\",\"mode\":\"guess\"}").statusCode(),
                "a mode is build or ask");
    }

    @Test
    void givesAChatLinesOfferWithItsModeAndText() {
        org.jtools.jtests.core.build.ChatEntry offered = new org.jtools.jtests.core.build.ChatEntry(org.jtools.jtests.core.build.ChatEntry.Kind.INFO,
                org.jtools.jtests.core.Said.asIs("That is a question."), new org.jtools.jtests.core.build.ChatEntry.Offer(
                        org.jtools.jtests.core.build.ChatMode.ASK, "is there a search box?", true));
        assertEquals(Map.of("kind", "info", "text", "That is a question.", "offer", Map.of("mode", "ask", "text", "is there a search box?", "send", true)),
                BuildApi.chatLine(offered, java.util.Locale.ENGLISH));
        assertEquals(Map.of("kind", "info", "text", "Done."), BuildApi.chatLine(new org.jtools.jtests.core.build.ChatEntry(
                org.jtools.jtests.core.build.ChatEntry.Kind.INFO, org.jtools.jtests.core.Said.asIs("Done.")), java.util.Locale.ENGLISH));
    }

    /** Parts laid out as a distribution's: what the export carries, with their licences. */
    private RunnableParts distribution(Path dist) throws Exception {
        for (String file : List.of("jre/bin/java", "jre/legal/java.base/LICENSE", "node/node", "node/LICENSE", "jtests.jar", "LICENSE", "NOTICE",
                "licences/README.md")) {
            Files.createDirectories(dist.resolve(file).getParent());
            Files.writeString(dist.resolve(file), file);
        }
        return new RunnableParts(Platform.LINUX_X64, dist.resolve("jre"), dist.resolve("node/node"), dist.resolve("node/LICENSE"),
                dist.resolve("jtests.jar"), "org.jtools.jtests.runner.ConsoleRunner", dist.resolve("LICENSE"), dist.resolve("NOTICE"),
                List.of(dist.resolve("licences")));
    }

    /** An executor whose run fails at step 2, leaving what a test of JTests leaves: a trace and a browser log, raw. */
    static final class FailingExecutor implements TestExecutor {
        @Override
        public void compile(Path sources, List<String> classNames, Path classes) {}

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            try {
                Path raw = Files.createDirectories(Path.of(environment.get(TestEnvironment.EVIDENCE_DIR)));
                java.io.ByteArrayOutputStream zip = new java.io.ByteArrayOutputStream();
                try (java.util.zip.ZipOutputStream entries = new java.util.zip.ZipOutputStream(zip)) {
                    entries.putNextEntry(new java.util.zip.ZipEntry("trace.trace"));
                    entries.write("{\"snapshot\":\"Welcome, ann.tester\"}".getBytes(StandardCharsets.UTF_8));
                }
                Files.write(raw.resolve("SeeOrders-trace.zip"), zip.toByteArray());
                Files.writeString(raw.resolve("SeeOrders-browser.log"), "2\tpage.url\thttps://shop.example/orders\n2\tpage.title\tOrders of ann.tester\n"
                        + "2\tresponse.500\tGET https://shop.example/api/orders\n");
            } catch (java.io.IOException failed) {
                throw new java.io.UncheckedIOException(failed);
            }
            listener.testFinished(new TestResult("SeeOrders", "step01", "1. Open https://shop.example/", TestOutcome.PASSED, 10, null, null));
            listener.testFinished(new TestResult("SeeOrders", "step02", "2. Open the orders", TestOutcome.FAILED, 10,
                    "Locator expected to be visible", "org.opentest4j.AssertionFailedError: at SeeOrders.step02"));
            return new Execution() {
                @Override
                public boolean await() { return false; }

                @Override
                public void cancel() {}
            };
        }
    }

    @Test
    void answersWhatAFailedStepLeftScrubbedAndItsTraceToDownload(@TempDir Path other) throws Exception {
        JTests failing = new JTests(visible -> { throw new BrowserException("no browser in this test"); },
                settings -> { throw new AssertionError("no model is asked"); }, ModelSettingsStore.inMemory(),
                new Workbench(new Workspace(other), new FailingExecutor(), Map::of));
        WebServer served = JTestsApi.endpoints(new WebServer(), failing).start("127.0.0.1", 0);
        try {
            failing.workbench().sites().save("", "Shop", "https://shop.example/");
            failing.workbench().sites().setLogin("shop", "ann.tester", "s3cret-Pa55");
            failing.workbench().library().save("shop", new TestPlan("SeeOrders", "See the orders", URI.create("https://shop.example/"), null, List.of(),
                    false, null, List.of(new PlanStep(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"),
                            new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown")))));
            String id = failing.workbench().runs().start("shop", List.of("SeeOrders"), null, false).id();
            String one = served.url() + WorkbenchApi.RUN.substring(1) + "?site=shop&id=" + id;
            Map<?, ?> run = Map.of();
            for (int i = 0; i < 200; i++) {
                run = (Map<?, ?>) Json.parse(http.send(HttpRequest.newBuilder(URI.create(one)).build(), HttpResponse.BodyHandlers.ofString()).body());
                if (!"running".equals(run.get("status"))) break;
                Thread.sleep(20);
            }
            Map<?, ?> step2 = (Map<?, ?>) ((List<?>) run.get("results")).get(1);
            Map<?, ?> evidence = (Map<?, ?>) step2.get("evidence");
            assertEquals("https://shop.example/orders", evidence.get("pageUrl"));
            assertEquals("Orders of " + BrowserStep.USERNAME, evidence.get("pageTitle"), "scrubbed of the login");
            assertEquals(true, evidence.get("trace"));
            assertEquals("kept", evidence.get("recording"));
            assertEquals(List.of(Map.of("step", 2L, "kind", "response.500", "text", "GET https://shop.example/api/orders")), evidence.get("told"));
            assertEquals("The orders are shown (expect_visible text \"Orders\")", evidence.get("expected"), "as the report says it");
            assertEquals(null, ((Map<?, ?>) ((List<?>) run.get("results")).get(0)).get("evidence"), "a step passed left nothing");

            HttpResponse<byte[]> trace = http.send(HttpRequest.newBuilder(URI.create(served.url() + WorkbenchApi.RUN_TRACE.substring(1)
                    + "?site=shop&id=" + id + "&test=SeeOrders")).build(), HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, trace.statusCode());
            assertEquals("application/zip", trace.headers().firstValue("Content-Type").orElse(""));
            String entries = new String(trace.body(), StandardCharsets.ISO_8859_1);
            try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(trace.body()))) {
                zip.getNextEntry();
                entries = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
            }
            assertEquals("{\"snapshot\":\"Welcome, " + BrowserStep.USERNAME + "\"}", entries);

            HttpResponse<String> shown = http.send(HttpRequest.newBuilder(URI.create(served.url() + WorkbenchApi.RUN_TRACE_SHOW.substring(1)))
                    .POST(HttpRequest.BodyPublishers.ofString("{\"site\":\"shop\",\"id\":\"" + id + "\",\"test\":\"SeeOrders\"}"))
                    .header("Content-Type", "application/json").build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(409, shown.statusCode(), "no viewer in this program");
            assertTrue(shown.body().contains("cannot be shown here"), shown.body());
            HttpResponse<String> none = http.send(HttpRequest.newBuilder(URI.create(served.url() + WorkbenchApi.RUN_TRACE.substring(1)
                    + "?site=shop&id=" + id + "&test=../SeeOrders")).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(409, none.statusCode(), "a name that is no test's: " + none.body());
        } finally {
            served.close();
            failing.close();
        }
    }

    @Test
    void deletesARunItsScreenshotsWithItAndRefusesOneThatIsNot() throws Exception {
        json(WorkbenchApi.SITE_SAVE, "{\"name\":\"Shop\",\"url\":\"https://shop.example/\"}");
        application.workbench().library().save("shop", TestPlan.ofActions("SeeOrders", "See the orders", URI.create("https://shop.example/"), List.of(),
                false, null, List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown"))));
        String id = (String) ((Map<?, ?>) json(WorkbenchApi.RUN_START, "{\"site\":\"shop\",\"tests\":[\"SeeOrders\"]}")).get("id");
        Path runs = folder.resolve("workspace/sites/shop/runs");
        Files.write(runs.resolve(id).resolve("SeeOrders-step-1.png"), new byte[] {1});
        // refused until the run's thread has written its record
        HttpResponse<String> deleted = send(WorkbenchApi.RUN_DELETE, "{\"site\":\"shop\",\"id\":\"" + id + "\"}");
        for (int i = 0; i < 200 && deleted.statusCode() == 409; i++) {
            assertTrue(deleted.body().contains("under way"), deleted.body());
            Thread.sleep(20);
            deleted = send(WorkbenchApi.RUN_DELETE, "{\"site\":\"shop\",\"id\":\"" + id + "\"}");
        }
        assertEquals(200, deleted.statusCode(), deleted.body());
        assertFalse(Files.exists(runs.resolve(id + ".json")), "its record goes");
        assertFalse(Files.exists(runs.resolve(id)), "its screenshots go");
        assertEquals(List.of(), json(WorkbenchApi.RUNS + "?site=shop", null), "no longer listed, nor found as the last run");

        HttpResponse<String> gone = http.send(HttpRequest.newBuilder(URI.create(server.url() + WorkbenchApi.RUN_DELETE.substring(1)))
                .POST(HttpRequest.BodyPublishers.ofString("{\"site\":\"shop\",\"id\":\"" + id + "\"}")).header("Content-Type", "application/json")
                .header("Accept-Language", "fr").build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(409, gone.statusCode());
        assertTrue(gone.body().contains("Pas d’exécution " + id), gone.body());
        HttpResponse<String> notARun = send(WorkbenchApi.RUN_DELETE, "{\"site\":\"shop\",\"id\":\"../../sites\"}");
        assertEquals(409, notARun.statusCode());
        assertTrue(Files.exists(folder.resolve("workspace/sites.json")), "nothing outside the runs is touched");
    }

    @Test
    void writesAReadyToRunSuiteThenServesItsFileAndNoOther() throws Exception {
        json(WorkbenchApi.SITE_SAVE, "{\"name\":\"Shop\",\"url\":\"https://shop.example/\"}");
        application.workbench().library().save("shop", TestPlan.ofActions("SeeOrders", "See the orders", URI.create("https://shop.example/"), List.of(),
                false, null, List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown"))));
        String body = "{\"site\":\"shop\",\"tests\":[\"SeeOrders\"],\"suites\":[]}";

        HttpResponse<String> refused = send(WorkbenchApi.TEST_EXPORT_RUNNABLE, body);
        assertEquals(409, refused.statusCode(), refused.body());
        assertTrue(refused.body().contains("no ready-to-run suite in this test"), "why, in the refusal: " + refused.body());

        parts = distribution(folder.resolve("jtests-1.2.1"));
        Map<?, ?> written = (Map<?, ?>) json(WorkbenchApi.TEST_EXPORT_RUNNABLE, body);
        Path file = folder.resolve("exports/shop-SeeOrders-linux.tar.gz");
        assertEquals(file.toString(), written.get("file"), "beside the workspace");
        assertEquals("shop-SeeOrders-linux.tar.gz", written.get("fileName"));
        assertEquals(Files.size(file), ((Number) written.get("size")).longValue());
        assertEquals("linux", written.get("platform"));

        HttpResponse<byte[]> download = http.send(HttpRequest.newBuilder(URI.create(server.url() + WorkbenchApi.TEST_EXPORT_FILE.substring(1)
                + "?name=shop-SeeOrders-linux.tar.gz")).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, download.statusCode());
        assertEquals("attachment; filename=\"shop-SeeOrders-linux.tar.gz\"", download.headers().firstValue("Content-Disposition").orElse(""));
        assertEquals("application/gzip", download.headers().firstValue("Content-Type").orElse(""));
        assertTrue(java.util.Arrays.equals(Files.readAllBytes(file), download.body()), "the file, as it was written");

        for (String name : List.of("..%2Fworkspace%2Fsites.json", "sites.json", "shop-Gone-linux.tar.gz")) {
            HttpResponse<String> other = send(WorkbenchApi.TEST_EXPORT_FILE + "?name=" + name, null);
            assertEquals(404, other.statusCode(), name);
            assertTrue(other.body().contains("\"error\""), other.body());
        }
        HttpResponse<String> asBytes = send(WorkbenchApi.TEST_EXPORT + "?site=shop&tests=SeeOrders&format=runnable", null);
        assertEquals(400, asBytes.statusCode());
        assertTrue(asBytes.body().contains(WorkbenchApi.TEST_EXPORT_RUNNABLE), "where a ready-to-run suite is made: " + asBytes.body());
    }

    /** The integrated models as the page sees them, waiting for an import under way to end, as the page polls. */
    private Map<?, ?> integrated() throws Exception {
        for (int i = 0; i < 400; i++) {
            Map<?, ?> integrated = (Map<?, ?>) json(JTestsApi.INTEGRATED, null);
            if (!"running".equals(((Map<?, ?>) integrated.get("importing")).get("status"))) return integrated;
            Thread.sleep(25);
        }
        throw new AssertionError("the import did not end");
    }

    private static List<String> names(Map<?, ?> integrated) {
        return ((List<?>) integrated.get("models")).stream().map(model -> String.valueOf(((Map<?, ?>) model).get("name"))).toList();
    }

    @Test
    void importsChoosesAndRemovesIntegratedModels() throws Exception {
        Map<?, ?> none = integrated();
        assertEquals(folder.resolve("llm").toString(), none.get("folder"), "beside the workspace");
        assertEquals(false, none.get("server"));
        assertEquals(List.of(), none.get("models"));
        assertEquals("idle", ((Map<?, ?>) none.get("importing")).get("status"));
        Path mine = Files.write(Files.createDirectories(folder.resolve("Downloads")).resolve("Mine-Q4.gguf"),
                "GGUF my weights".getBytes(StandardCharsets.US_ASCII));
        HttpResponse<String> noLlama = send(JTestsApi.INTEGRATED_IMPORT, "{\"path\":" + Json.string(mine.toString()) + "}");
        assertEquals(409, noLlama.statusCode());
        assertTrue(noLlama.body().contains("import llama-b10896-bin-"), noLlama.body());

        // what a pack's import leaves: llama.cpp's server and a model
        Path llm = Files.createDirectories(folder.resolve("llm/models"));
        Path server = Files.writeString(folder.resolve("llm/llama-server"), "#!/bin/sh\n");
        assertTrue(server.toFile().setExecutable(true));
        Files.write(llm.resolve("Tiny-Q8_0.gguf"), "GGUF tiny".getBytes(StandardCharsets.US_ASCII));
        Files.writeString(llm.resolve("Tiny-Q8_0-LICENSE"), "Apache License 2.0");
        Map<?, ?> started = (Map<?, ?>) json(JTestsApi.INTEGRATED_IMPORT, "{\"path\":" + Json.string(mine.toString()) + "}");
        assertEquals("gguf", started.get("kind"));
        Map<?, ?> imported = integrated();
        Map<?, ?> importing = (Map<?, ?>) imported.get("importing");
        assertEquals("done", importing.get("status"), importing.toString());
        assertEquals("Mine-Q4.gguf", importing.get("model"));
        assertEquals(List.of("Mine-Q4.gguf", "Tiny-Q8_0.gguf"), names(imported));
        Map<?, ?> tiny = (Map<?, ?>) ((List<?>) imported.get("models")).get(1);
        assertEquals(llm.resolve("Tiny-Q8_0-LICENSE").toString(), tiny.get("licence"));
        assertEquals(false, tiny.get("carried"));
        assertEquals("", ((Map<?, ?>) ((List<?>) imported.get("models")).get(0)).get("licence"), "the user's own file: no licence of JTests'");
        assertEquals(true, ((Map<?, ?>) json(JTestsApi.MODEL, null)).get("embedded"), "offered once a model can run");

        Map<?, ?> chosen = (Map<?, ?>) json(JTestsApi.MODEL, "{\"provider\":\"embedded\",\"model\":\"Tiny-Q8_0.gguf\"}");
        assertEquals("embedded", chosen.get("provider"));
        assertEquals("Tiny-Q8_0.gguf", chosen.get("model"));
        assertEquals("Tiny-Q8_0.gguf", integrated().get("chosen"));
        assertEquals(409, send(JTestsApi.MODEL, "{\"provider\":\"embedded\",\"model\":\"Gone.gguf\"}").statusCode());

        Map<?, ?> removed = (Map<?, ?>) json(JTestsApi.INTEGRATED_REMOVE, "{\"name\":\"Tiny-Q8_0.gguf\"}");
        assertEquals(List.of("Mine-Q4.gguf"), names(removed));
        assertEquals("Mine-Q4.gguf", removed.get("chosen"), "the first one left is the integrated model now");
        assertFalse(Files.exists(llm.resolve("Tiny-Q8_0-LICENSE")));
        assertEquals(409, send(JTestsApi.INTEGRATED_REMOVE, "{\"name\":\"../sites.json\"}").statusCode());

        Map<?, ?> files = (Map<?, ?>) json(JTestsApi.INTEGRATED_FILES + "?folder=" + java.net.URLEncoder.encode(folder.resolve("Downloads").toString(),
                StandardCharsets.UTF_8), null);
        Map<?, ?> file = (Map<?, ?>) ((List<?>) files.get("files")).getFirst();
        assertEquals(List.of("Mine-Q4.gguf", mine.toString(), "gguf", Files.size(mine)),
                List.of(file.get("name"), file.get("path"), file.get("kind"), ((Number) file.get("size")).longValue()));
        assertEquals(1, ((List<?>) files.get("files")).size());
        assertEquals(folder.toString(), files.get("parent"));
        Map<?, ?> ofTheFile = (Map<?, ?>) json(JTestsApi.INTEGRATED_FILES + "?folder=" + java.net.URLEncoder.encode(mine.toString(), StandardCharsets.UTF_8), null);
        assertEquals(folder.resolve("Downloads").toString(), ofTheFile.get("folder"), "a file named: its folder shown");
    }
}
