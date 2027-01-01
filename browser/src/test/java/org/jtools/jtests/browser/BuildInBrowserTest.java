package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.build.BuildMaps;
import org.jtools.jtests.core.build.BuildSession;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.Connection;
import org.jtools.jtests.core.build.StepOutcome;
import org.jtools.jtests.core.movie.MovieFormat;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Build from end to end in a real (headless) Chromium, on the fixture application, a scripted model answering: the
 * login, steps that cross pages, the refusals the model is told of, the test class written — which compiles —, a saved
 * plan's demo, and the page read as a screenshot or as its DOM.
 */
class BuildInBrowserTest {

    /** A model that answers what the test scripted, in order, and keeps what it was asked. */
    static final class ScriptedModel implements LanguageModel {
        final Deque<String> answers = new ArrayDeque<>();
        final List<ModelRequest> asked = new ArrayList<>();

        @Override
        public String answer(ModelRequest request) {
            asked.add(request);
            return answers.isEmpty() ? "{\"action\":\"done\",\"summary\":\"nothing more\"}" : answers.removeFirst();
        }

        @Override
        public String describe() { return "scripted"; }
    }

    private FixtureApplication application;
    private final ScriptedModel model = new ScriptedModel();
    private BuildSession jtests;

    @BeforeEach
    void open() throws Exception {
        application = new FixtureApplication();
        jtests = new BuildSession(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), () -> model);
    }

    @AfterEach
    void close() {
        jtests.close();
        application.close();
    }

    @Test
    void guidesAcrossPagesAndWritesAScriptThatCompiles(@TempDir Path folder) throws Exception {
        BuildState connected = jtests.newTest("fixture", application.url("/home").toString(), JavaNames.fromWords("Order some tea"),
                "Order some tea", new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        assertEquals(Connection.LOGGED_IN, connected.connection(), connected.message());
        assertTrue(connected.testSource().isEmpty(), "no test before its first step");

        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Order\"},\"caption\":\"Open the orders\"}");
        model.answers.add("Here it is: ```json\n{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Orders\"},\"caption\":\"Open the orders\"}\n```");
        StepOutcome.Action first = assertInstanceOf(StepOutcome.Action.class, jtests.proposeNext());
        assertEquals(StepAction.CLICK, first.step().action());
        assertTrue(model.asked.get(1).question().contains("finds 0 elements"), "the model is told why its first answer was refused");
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action

        model.answers.add("{\"action\":\"navigate\",\"value\":\"https://elsewhere.example/\",\"caption\":\"Leave\"}");
        model.answers.add("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Tea\",\"caption\":\"Name the product\"}");
        jtests.proposeNext();
        assertTrue(model.asked.getLast().question().contains("is elsewhere"), "a URL of another site is refused");
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action

        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"Save the order\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        model.answers.add("{\"action\":\"done\",\"summary\":\"The order is saved.\"}");
        assertEquals(new StepOutcome.Finished("The order is saved."), jtests.proposeNext(), "the request fulfilled: no step on offer");
        BuildState done = jtests.state();
        assertEquals(3, done.steps().size());
        assertTrue(model.asked.getLast().question().contains("Order saved: Tea"), "the model saw the page the steps led to");

        for (ModelRequest request : model.asked) {
            assertFalse(request.question().contains(FixtureApplication.PASSWORD), "no password in a prompt");
            assertFalse(request.question().contains(FixtureApplication.USERNAME), "no username in a prompt: the page's greeting is scrubbed");
        }
        assertFalse(done.testSource().contains(FixtureApplication.PASSWORD));
        assertFalse(done.testSource().contains(FixtureApplication.USERNAME));
        assertTrue(done.testSource().contains("page.locator(\"#username\").first().fill(System.getenv(\"JTESTS_USERNAME\"));"), done.testSource());
        assertCompiles(done.testSource(), JavaNames.fromWords("Order some tea"), folder);
    }

    @Test
    void addsThePageBehindAButtonToTheSiteMap(@TempDir Path folder) throws Exception {
        Workspace workspace = new Workspace(folder);
        SiteMaps maps = new SiteMaps(workspace, PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), () -> model, java.time.Clock.systemUTC());
        Site site = new Site("fixture", "Fixture", application.url("/home").toString());
        jtests.useSiteMaps(new BuildMaps() {
            @Override
            public SiteMap forPrompt(String siteId) { return maps.forPrompt(site); }

            @Override
            public boolean knows(String siteId, String address) { return maps.knows(site, address); }

            @Override
            public void learn(String siteId, Credentials login, SiteMaps.Stepped step) { maps.learn(site, login, step); }
        });
        Credentials login = new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
        jtests.newTest("fixture", application.url("/home").toString(), JavaNames.fromWords("Write to us"), "Write to us", login);
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Help\"},\"caption\":\"Open the help\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Contact us\"},\"caption\":\"Contact us\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action

        SiteMap map = maps.read("fixture");
        SiteMap.Page contact = map.page("/contact").orElseThrow(() -> new AssertionError(workspace.siteMap("fixture")));
        assertTrue(contact.foundByATest());
        assertEquals(List.of(new SiteMap.Form("Write to us", List.of("textbox \"Email\" (email, required)", "textbox \"Message\""), "button \"Send\"")),
                contact.forms());
        assertTrue(map.page("/help").orElseThrow().links().contains(new SiteMap.Link("Contact us", "/contact", "button")), workspace.siteMap("fixture"));
        assertFalse(workspace.siteMap("fixture").contains(FixtureApplication.USERNAME));

        // the steps played again — the map's file gone meanwhile —: what they show is learned again
        Files.delete(workspace.siteMapFile("fixture"));
        jtests.askMore("Send a message", login);
        assertTrue(maps.read("fixture").knows("/contact"), workspace.siteMap("fixture"));
        assertFalse(application.requests.contains("POST /contact"), "nothing sent");
    }

    @Test
    void goesOnWithWhatIsAskedNextThenPlaysTheTestAsADemoFilmed(@TempDir Path folder) throws Exception {
        jtests.newTest("fixture", application.url("/home").toString(), JavaNames.fromWords("Open the orders"), "Open the orders", new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action

        // the steps played again from the start, logged in, before the model is asked for more
        jtests.askMore("Order tea", new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        assertTrue(jtests.state().ready(), "the browser is where step 3 leaves it");
        model.answers.add("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Tea\",\"caption\":\"Name it\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"Save\"}");
        jtests.proposeNext();
        jtests.performProposal();
        assertEquals(3, jtests.state().steps().size(), "the steps asked for next follow the first ones");

        // its demo, played to its end out of sight and filmed: logged in, then every step again
        jtests.startDemo(new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD), MovieFormat.GIF, java.util.Optional.empty(), folder);
        assertTrue(jtests.playDemo(java.time.Duration.ZERO).demo().playing());
        for (int i = 0; i < 300 && jtests.state().demo().playing(); i++) Thread.sleep(50);
        BuildState.DemoState played = jtests.state().demo();
        assertTrue(played.over() && played.failure() == null, String.valueOf(played));
        assertTrue(jtests.readDom().asText().contains("Order saved: Tea"));

        // its movie, written once the demo is over: a GIF of the steps, left in browser/target/ to be watched
        for (int i = 0; i < 600 && jtests.state().movie().status() != BuildState.MovieState.Status.WRITTEN
                && jtests.state().movie().status() != BuildState.MovieState.Status.FAILED; i++) Thread.sleep(50);
        BuildState.MovieState movie = jtests.state().movie();
        assertEquals(BuildState.MovieState.Status.WRITTEN, movie.status(), String.valueOf(movie));
        Path gif = new org.jtools.jtests.core.movie.MovieFolder(folder).file(movie.fileName());
        Files.copy(gif, Path.of("browser/target/demo.gif"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        javax.imageio.ImageReader reader = javax.imageio.ImageIO.getImageReadersByFormatName("gif").next();
        try (javax.imageio.stream.ImageInputStream in = javax.imageio.ImageIO.createImageInputStream(gif.toFile())) {
            reader.setInput(in);
            int count = reader.getNumImages(true);
            assertTrue(count > 3, "the steps filmed one after another: " + count + " frames");
            int hundredths = 0;
            for (int i = 0; i < count; i++) {
                javax.imageio.metadata.IIOMetadataNode root = (javax.imageio.metadata.IIOMetadataNode) reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                hundredths += Integer.parseInt(((javax.imageio.metadata.IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0)).getAttribute("delayTime"));
            }
            assertTrue(count <= hundredths / 10 + 2, "ten frames a second at most: " + count + " in " + hundredths / 100.0 + " s");
        } finally {
            reader.dispose();
        }
    }

    @Test
    void findsAnElementNamedAfterTheUser() {
        jtests.newTest("fixture", application.url("/home").toString(), JavaNames.fromWords("See my profile"), "See my profile", new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Profile of {{username}}\"},\"caption\":\"Open your profile\"}");
        assertInstanceOf(StepOutcome.Action.class, jtests.proposeNext(), "the link is found by the name the page shows, the user's");
        jtests.performProposal();
        BuildState done = jtests.state();
        assertTrue(done.testSource().contains("setName(\"Profile of \" + System.getenv(\"JTESTS_USERNAME\"))"), done.testSource());
        assertFalse(done.testSource().contains(FixtureApplication.USERNAME));
    }

    @Test
    void asksForTheLoginWhenTheSiteNeedsOne() {
        JTestsException missing = assertThrows(JTestsException.class, () -> jtests.newTest("fixture", application.url("/home").toString(),
                "OpenTheOrders", "Open the orders", Credentials.none()), "the page asks for a login");
        assertTrue(missing.getMessage().startsWith("Missing step: the login."), missing.getMessage());

        BuildState started = jtests.newTest("fixture", application.url("/home").toString(), "OpenTheOrders", "Open the orders",
                new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        assertFalse(started.login().steps().isEmpty(), "the login is the test's step 1");
        assertEquals(3, started.firstStepNumber());
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
        jtests.proposeNext();
        jtests.performProposal();
        String test = jtests.state().testSource();
        assertTrue(test.contains("System.getenv(\"JTESTS_USERNAME\")") && test.contains("System.getenv(\"JTESTS_PASSWORD\")"), test);
        assertFalse(test.contains(FixtureApplication.PASSWORD));
    }

    @Test
    void showsASavedPlanStepByStep() {
        List<BrowserStep> login = List.of(
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), BrowserStep.USERNAME, "Type your username."),
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), BrowserStep.PASSWORD, "Type your password."),
                new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "button[type=submit]"), null, "Sign in."));
        TestPlan plan = new TestPlan("OrderTea", "Order tea", application.url("/home"), null, login, false, null, List.of(
                new PlanStep(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"),
                        new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.LABEL, "Product"), null, "The order form is shown")),
                PlanStep.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Product"), "Tea", "Name the product")),
                new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save it"),
                        new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "[role=status]"), "Order saved: Tea", "It is saved"))));
        jtests.loadTest("fixture", plan);
        assertThrows(JTestsException.class, () -> jtests.startDemo(Credentials.none()), "it logs in: its login first");

        BuildState started = jtests.startDemo(new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        assertEquals(Connection.LOGGED_IN, started.connection(), started.message());
        assertEquals(1, started.demo().currentNumber(), "the demo starts at opening the site");
        assertEquals(2, jtests.demoNext().demo().currentNumber(), "then the login, typed as a person would");
        BuildState loggedIn = jtests.demoNext();
        assertEquals(3, loggedIn.demo().currentNumber(), String.valueOf(loggedIn.demo().failure()));
        assertTrue(jtests.readDom().asText().contains("Welcome"), "logged in by the demo itself");
        assertEquals(4, jtests.demoNext().demo().currentNumber());
        assertEquals(5, jtests.demoNext().demo().currentNumber());
        BuildState over = jtests.demoNext();
        assertTrue(over.demo().over());
        assertNull(over.demo().failure(), "every step done, every expected result held");
        assertEquals("The demo is over: every step was done.", over.message());
    }

    @Test
    void leavesAWrongLoginToTheUser() {
        BuildState state = jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, "wrong"));
        assertEquals(Connection.LOGIN_BY_HAND, state.connection());
        assertTrue(state.message().contains("check the credentials"), state.message());
        assertThrows(JTestsException.class, jtests::proposeNext);
    }

    @Test
    void hasTheModelAnalyseAScreenshot() {
        jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        model.answers.add("A home page greeting " + FixtureApplication.USERNAME + ", with links to Orders and Help.");
        String analysis = jtests.analysePage("", PagePrompt.View.SCREENSHOT);
        ModelRequest asked = model.asked.getLast();
        assertNotNull(asked.screenshotPng());
        assertEquals((byte) 0x89, asked.screenshotPng()[0], "a PNG");
        assertEquals('P', asked.screenshotPng()[1]);
        assertFalse(analysis.contains(FixtureApplication.USERNAME), "the answer is scrubbed too");
    }

    @Test
    void readsTheDomWithTheValuesTypedButNoPassword() {
        jtests.newTest("fixture", application.url("/home").toString(), JavaNames.fromWords("Name a product"), "Name a product", new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD));
        model.answers.add("{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        model.answers.add("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Product\"},\"value\":\"Green tea\",\"caption\":\"Name it\"}");
        jtests.proposeNext();
        jtests.performProposal();
        jtests.skipExpected();   // straight on to the next action
        Browser.PageDom dom = jtests.readDom();
        assertEquals(1, dom.frames().size());
        String html = dom.frames().getFirst().html();
        assertTrue(html.contains("value=\"Green tea\""), "the value typed is in the DOM read: " + html);
        assertFalse(html.contains(StepHighlighter.OVERLAY_ID), "the guide's overlay is not");
        assertFalse(html.contains("<script"));

        model.answers.add("An orders form.");
        jtests.analysePage("What is on this form?", PagePrompt.View.DOM);
        ModelRequest asked = model.asked.getLast();
        assertNull(asked.screenshotPng());
        assertTrue(asked.question().contains("Green tea") && asked.question().contains("What is on this form?"));
    }

    @Test
    void showsAWindowForTheLoginItCouldNotDoOutOfSight() {
        BuildState opened = jtests.connect("fixture", application.url("/home").toString(), new Credentials(FixtureApplication.USERNAME, "wrong"));
        assertEquals(Connection.LOGIN_BY_HAND, opened.connection());
        assertTrue(opened.windowShown() && opened.message().startsWith("A browser window opened for the login."), opened.message());
    }

    @Test
    void neverReadsAPasswordFromTheDom() {
        // a demo's login typed in its window, the password in its field
        BrowserStep user = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), BrowserStep.USERNAME, "Type your username.");
        BrowserStep password = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), BrowserStep.PASSWORD, "Type your password.");
        BrowserStep open = new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders");
        jtests.loadTest("fixture", new TestPlan("OpenOrders", "Open the orders", application.url("/home"), null, List.of(user, password), false,
                null, List.of(PlanStep.of(open))));
        jtests.startDemo(new Credentials(FixtureApplication.USERNAME, "wrong"));
        jtests.demoNext();
        jtests.demoNext();
        String html = jtests.readDom().asText();
        assertTrue(html.contains("type=\"password\""), html);
        assertFalse(html.contains("wrong"), "the password typed is not read");
    }

    @Test
    void writesATestThatGoesWhereTheSiteIsAndCompiles(@TempDir Path folder) throws Exception {
        BrowserStep start = new BrowserStep(StepAction.NAVIGATE, null, application.url("/orders?all#top").toString(), "Go where the test starts.");
        BrowserStep mine = new BrowserStep(StepAction.NAVIGATE, null, application.url("/users/") + BrowserStep.USERNAME, "Open my page");
        BrowserStep away = new BrowserStep(StepAction.NAVIGATE, null, "https://elsewhere.example/", "Leave");
        String test = org.jtools.jtests.core.script.JUnitTestWriter.write(TestPlan.ofActions("GoesWhereTheSiteIs", "Go where the site is",
                application.url("/home"), List.of(), false, start, List.of(mine, away)));
        assertTrue(test.contains("page.navigate(onTheSite(\"/orders?all#top\"));"), test);
        assertCompiles(test, "GoesWhereTheSiteIs", folder);
        // made where the site answered on another origin than its address's: the helper that keeps going there compiles too
        String redirected = org.jtools.jtests.core.script.JUnitTestWriter.write(new TestPlan("AnsweredElsewhere", "", java.net.URI.create("http://shop.example/"),
                java.net.URI.create("https://www.shop.example"), List.of(), false, null,
                List.of(PlanStep.of(new BrowserStep(StepAction.NAVIGATE, null, "https://www.shop.example/orders", "Open the orders")))));
        assertTrue(redirected.contains("origin.equals(\"http://shop.example\")"), redirected);
        assertCompiles(redirected, "AnsweredElsewhere", folder);
    }

    /** The test class as a person would compile it: against Playwright and JUnit, the classpath of these tests. */
    private static void assertCompiles(String script, String className, Path folder) throws Exception {
        Path source = folder.resolve(className + ".java");
        Files.writeString(source, script);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int status = javac.run(null, null, errors, "-cp", System.getProperty("java.class.path"),
                "-d", folder.toString(), "-proc:none", source.toString());
        assertEquals(0, status, errors + "\n" + script);
        assertTrue(new File(folder.toFile(), className + ".class").exists());
    }
}
