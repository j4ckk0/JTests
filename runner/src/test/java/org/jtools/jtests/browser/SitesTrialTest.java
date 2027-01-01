package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests runner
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

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;

import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.ChatEntry;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.jtools.jtests.model.OpenAiCompatibleModel;
import org.jtools.jtests.runner.JUnitTestExecutor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * A trial of Build's step finding on applications JTests was never tuned on, each started on this computer beforehand:
 * a page opened, a sentence said in the chat as a person says it, and the step the model finds judged by the element
 * it acts on — whatever the name it gave it — and by where it leads. A measure, never a gate. Only when asked:
 * {@code -Djtests.sites.folder}, a folder with {@code pages/applications.tsv} ({@link SitesPagesTest}) and {@code cases.tsv}
 * (id, app, lang, kind, start, sentence, right: alternatives {@code click <css>}, {@code fill <css> = <regex>}, {@code
 * check <css>}, {@code url <regex>}… separated by " || ").
 * {@code jtests.sites.mode}: {@code verify} (each case's elements are on its page, no model), {@code map} (each site analysed,
 * its map kept in {@code maps/}) or {@code trial}; {@code jtests.sites.model}, a model Ollama serves; {@code jtests.sites.map}:
 * {@code true} to give Build the map kept; {@code jtests.sites.apps}, some only; {@code jtests.sites.out}, the report.
 */
@EnabledIfSystemProperty(named = "jtests.sites.folder", matches = ".+")
class SitesTrialTest {

    private static final Path FOLDER = Path.of(System.getProperty("jtests.sites.folder", "."));
    private static final String MODEL = System.getProperty("jtests.sites.model", "");
    private static final Pattern ALTERNATIVE = Pattern.compile("(click|fill|select|tick|untick|press|check) (.+?)(?: = (.*))?");

    private record Application(String name, String url, String username, String password) {}

    private record Case(String id, String app, String lang, String kind, String start, String sentence, List<String> right) {}

    /** What a step did, seen on the page it was done on: right or not, and whether it acted on a right element. */
    private record Judged(boolean right, boolean rightElement, String from, String to) {}

    private static Map<String, Application> applications() throws Exception {
        Map<String, Application> applications = new LinkedHashMap<>();
        for (String line : Files.readAllLines(FOLDER.resolve("pages/applications.tsv"))) {
            String[] one = line.split("\t", -1);
            if (one.length > 3) applications.put(one[0], new Application(one[0], one[1], one[2], one[3]));
        }
        return applications;
    }

    private static List<Case> cases() throws Exception {
        List<String> only = List.of(System.getProperty("jtests.sites.apps", "").split(","));
        List<String> ids = List.of(System.getProperty("jtests.sites.ids", "").split(","));
        return Files.readAllLines(FOLDER.resolve("cases.tsv")).stream().skip(1).filter(line -> !line.isBlank()).map(line -> line.split("\t", -1))
                .map(one -> new Case(one[0], one[1], one[2], one[3], one[4], one[5], List.of(one[6].split(" \\|\\| "))))
                .filter(each -> only.getFirst().isEmpty() || only.contains(each.app())).filter(each -> ids.getFirst().isEmpty() || ids.contains(each.id())).toList();
    }

    @Test
    void measures() throws Exception {
        switch (System.getProperty("jtests.sites.mode", "verify")) {
            case "verify" -> verify();
            case "map" -> map();
            case "trial" -> trial();
            default -> throw new IllegalArgumentException("jtests.sites.mode: verify, map or trial");
        }
    }

    /** Each case's elements looked for on its page, as a person would find it: one each, in view. */
    private static void verify() throws Exception {
        Map<String, Application> applications = applications();
        Map<String, List<Case>> byApplication = new LinkedHashMap<>();
        for (Case each : cases()) byApplication.computeIfAbsent(each.app(), app -> new ArrayList<>()).add(each);
        for (Map.Entry<String, List<Case>> one : byApplication.entrySet()) {
            Application application = applications.get(one.getKey());
            try (PlaywrightBrowser browser = (PlaywrightBrowser) PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
                browser.open(URI.create(application.url()), new org.jtools.jtests.core.Credentials(application.username(), application.password()));
                for (Case each : one.getValue()) {
                    List<String> wrong = new ArrayList<>();
                    browser.onPage(page -> {
                        page.navigate(URI.create(application.url()).resolve(each.start()).toString());
                        page.waitForTimeout(1_500);
                        for (String alternative : each.right()) {
                            if (alternative.startsWith("url ")) {
                                Pattern.compile(alternative.substring(4));
                                if (Pattern.compile(alternative.substring(4)).matcher(page.url()).matches()) wrong.add("the start page is right already");
                                continue;
                            }
                            Matcher read = ALTERNATIVE.matcher(alternative);
                            if (!read.matches()) {
                                wrong.add("unreadable: " + alternative);
                                continue;
                            }
                            int found = page.querySelectorAll(read.group(2)).size();
                            if (found != 1) wrong.add(found + " elements: " + read.group(2));
                            else if (!page.locator(read.group(2)).isVisible()) wrong.add("not in view: " + read.group(2));
                        }
                    });
                    System.out.println("VERIFIED " + each.app() + " " + each.id() + " " + (wrong.isEmpty() ? "ok" : "PROBLEM " + wrong));
                }
            }
        }
    }

    private static JTests jtests(Path folder, Browsers browsers, LanguageModel model) {
        Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), Map::of);
        JTests jtests = new JTests(browsers, settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "trial", ""));
        return jtests;
    }

    private static Site site(JTests jtests, Application application) {
        Site site = jtests.workbench().sites().save("", application.name(), application.url());
        if (!application.username().isEmpty()) jtests.workbench().sites().setLogin(site.id(), application.username(), application.password());
        return site;
    }

    private static LanguageModel model() {
        return new OpenAiCompatibleModel("Ollama", "http://127.0.0.1:11434", MODEL, "", OpenAiCompatibleModel.Server.OLLAMA, null);
    }

    private static Path mapOf(String app) { return FOLDER.resolve("maps").resolve(app + "-" + MODEL.replace(':', '-') + ".md"); }

    /** Each application analysed as "Analyse the site" does, its pages named by the model; what came of it said, the map kept. */
    private static void map() throws Exception {
        Files.createDirectories(FOLDER.resolve("maps"));
        List<String> wanted = cases().stream().map(Case::app).distinct().toList();
        for (Application application : applications().values()) {
            if (!wanted.contains(application.name())) continue;
            Path folder = Files.createTempDirectory("jtests-sites-");
            long started = System.nanoTime();
            JTests jtests = jtests(folder, PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), model());
            try {
                Site site = site(jtests, application);
                jtests.analyseSite(site.id());
                for (int i = 0; i < 9_000 && jtests.siteMaps().analysis(site.id()).running(); i++) Thread.sleep(100);
                Files.writeString(mapOf(application.name()), jtests.siteMaps().markdown(site.id()));
                System.out.println("MAPPED " + application.name() + " " + jtests.siteMaps().read(site.id()).pages().size() + " pages in "
                        + (System.nanoTime() - started) / 1_000_000_000 + " s, complete: " + jtests.siteMaps().read(site.id()).complete()
                        + ". " + jtests.siteMaps().analysis(site.id()).note());
            } finally {
                jtests.close();
                delete(folder);
            }
        }
    }

    /** Answers the step before by a script, then hands over to the model. */
    private static final class Switched implements LanguageModel {
        final Deque<String> scripted = new ConcurrentLinkedDeque<>();
        final LanguageModel model;
        volatile boolean asked;

        Switched(LanguageModel model) { this.model = model; }

        @Override
        public String answer(ModelRequest request) throws ModelException {
            if (asked) return model.answer(request);
            return scripted.isEmpty() ? "{\"action\":\"done\",\"summary\":\"nothing more\"}" : scripted.removeFirst();
        }

        @Override
        public String describe() { return model.describe(); }

        @Override
        public int maxPageChars() { return model.maxPageChars(); }

        @Override
        public int maxTreeAndElementsChars() { return model.maxTreeAndElementsChars(); }

        @Override
        public boolean isSmall() { return model.isSmall(); }

        @Override
        public boolean isHelpedByEnglish() { return model.isHelpedByEnglish(); }
    }

    private static void trial() throws Exception {
        boolean withMap = Boolean.getBoolean("jtests.sites.map");
        Map<String, Application> applications = applications();
        Path out = Path.of(System.getProperty("jtests.sites.out"));
        Files.writeString(out, "id\tapp\tlang\tkind\tresult\tsaid\tseconds\tstep\tsentence\tchat\n");
        for (Case each : cases()) {
            long started = System.nanoTime();
            String[] result;
            try {
                result = tried(applications.get(each.app()), each, withMap);
            } catch (Exception | AssertionError broken) {
                result = new String[] {"BROKEN", "", String.valueOf(broken.getMessage()), ""};
            }
            Files.writeString(out, String.join("\t", each.id(), each.app(), each.lang(), each.kind(), result[0], result[1],
                    String.valueOf((System.nanoTime() - started) / 1_000_000_000), oneLine(result[2]), each.sentence(), oneLine(result[3])) + "\n",
                    StandardOpenOption.APPEND);
        }
    }

    private static String oneLine(String text) { return text.replaceAll("\\s+", " ").strip(); }

    /** What came of the case's sentence: how it is judged, the chat's doubt, the step, what the chat said. */
    private static String[] tried(Application application, Case each, boolean withMap) throws Exception {
        Path folder = Files.createTempDirectory("jtests-sites-");
        Switched switched = new Switched(model());
        Map<BrowserStep, Judged> judged = new ConcurrentHashMap<>();
        Browsers real = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true);
        JTests jtests = jtests(folder, visible -> judging((PlaywrightBrowser) real.launch(visible), each, switched, judged), switched);
        try {
            Site site = site(jtests, application);
            if (withMap) new Workspace(folder).writeSiteMap(site.id(), Files.readString(mapOf(application.name())));
            jtests.createTest(site.id(), "Trial");
            String start = URI.create(application.url()).resolve(each.start()).toString();
            switched.scripted.add("{\"action\":\"navigate\",\"value\":\"" + start + "\",\"caption\":\"Open the page the test starts from.\"}");
            jtests.chat("open the start page " + each.start());
            BuildState before = awaitBuilt(jtests);
            if (before.steps().size() != 1) return new String[] {"BROKEN", "", "the start page was not opened", said(before.chat())};
            switched.asked = true;
            jtests.chat(each.sentence());
            BuildState done = awaitBuilt(jtests);
            String chat = said(done.chat().subList(before.chat().size(), done.chat().size()));
            if (done.working()) return new String[] {"BROKEN", "", "still working", chat};
            if (done.steps().size() < 2) return new String[] {"NONE", "", "", chat};
            BrowserStep added = done.steps().get(1).action();
            Judged verdict = judged.get(added);
            String doubted = chat.contains("none of your words") || chat.contains(", which shows ") ? "doubted" : "";
            String step = added.describe() + (added.value() == null ? "" : " = " + added.value());
            if (verdict == null) return new String[] {"WRONG", doubted, step + " (never seen done)", chat};
            String result = verdict.right() ? "RIGHT" : verdict.rightElement() ? "WRONG_ACTION"
                    : added.action() == StepAction.NAVIGATE || each.kind().equals("go") ? "WRONG_PAGE" : "WRONG_ELEMENT";
            return new String[] {result, doubted, step + (done.steps().size() > 2 ? " (+" + (done.steps().size() - 2) + " more)" : ""), chat};
        } finally {
            jtests.close();
            delete(folder);
        }
    }

    /** The browser, each step the model found judged on the page as it was when the step was done. */
    private static Browser judging(PlaywrightBrowser browser, Case each, Switched switched, Map<BrowserStep, Judged> judged) {
        return (Browser) Proxy.newProxyInstance(SitesTrialTest.class.getClassLoader(), new Class<?>[] {Browser.class}, (proxy, method, arguments) -> {
            boolean judge = method.getName().equals("perform") && switched.asked;
            boolean[] on = new boolean[2];
            String[] from = {""};
            BrowserStep step = judge ? (BrowserStep) arguments[0] : null;
            if (judge) {
                browser.onPage(page -> {
                    from[0] = page.url();
                    for (String alternative : each.right()) judge(page, browser, step, alternative, on);
                });
            }
            Object result;
            try {
                result = method.invoke(browser, arguments);
            } catch (InvocationTargetException failed) {
                throw failed.getCause();
            }
            if (judge) {
                browser.onPage(page -> {
                    String to = page.url();
                    List<String> addresses = each.right().stream().filter(one -> one.startsWith("url ")).map(one -> one.substring(4)).toList();
                    boolean there = false;
                    // a page drawn by scripts changes its address a moment after the click
                    for (int i = 0; i < 20 && !addresses.isEmpty() && !step.action().isCheck(); i++) {
                        String now = to = page.url();
                        if (there = addresses.stream().anyMatch(address -> now.matches(address))) break;
                        page.waitForTimeout(100);
                    }
                    judged.putIfAbsent(step, new Judged(on[0] || there, on[1] || there, from[0], to));
                });
            }
            return result;
        });
    }

    /** Whether the step does what one alternative says, on its element: {@code on[0]}; whether it acts on that element at least: {@code on[1]}. */
    private static void judge(Page page, PlaywrightBrowser browser, BrowserStep step, String alternative, boolean[] on) {
        Matcher read = ALTERNATIVE.matcher(alternative);
        if (alternative.startsWith("url ") || !read.matches() || step.target() == null) return;
        String action = read.group(1);
        try {
            ElementHandle wanted = page.querySelector(read.group(2));
            if (wanted == null || browser.locator(step.target()).count() == 0) return;
            ElementHandle acted = browser.locator(step.target()).first().elementHandle();
            // a click on the text inside a button is a click on the button; a check may hold the text in a small block around it
            boolean same = (Boolean) page.evaluate("([wanted, acted, check]) => wanted === acted || wanted.contains(acted)"
                    + " || (wanted.labels && [...wanted.labels].some((label) => label.contains(acted)))"
                    + " || (check && acted.contains(wanted) && acted.innerText.length < 200)"
                    + " || (!check && acted.contains(wanted) && acted.querySelectorAll('a,button,input,select,textarea,[role=button]').length <= 1"
                    + " && acted.innerText.length < 200)", List.of(wanted, acted, action.equals("check")));
            if (!same) return;
            on[1] = true;
            boolean does = switch (action) {
                case "check" -> step.action().isCheck();
                case "click", "tick", "untick" -> step.action() == StepAction.CLICK || step.action().jsonName().equals(action)
                        || action.equals("click") && step.action() == StepAction.TICK;
                default -> step.action().jsonName().equals(action);
            };
            String value = read.group(3);
            if (does && (value == null || step.value() != null && Pattern.compile("(?iu)" + value).matcher(step.value().strip()).matches())) on[0] = true;
        } catch (PlaywrightException unreadable) {
            // a target the page cannot find is no right one
        }
    }

    /** The chat once the builder has done what was asked: ten minutes at most, a small model being slow. */
    private static BuildState awaitBuilt(JTests jtests) throws InterruptedException {
        for (int i = 0; i < 6000 && jtests.state().working(); i++) Thread.sleep(100);
        return jtests.state();
    }

    private static String said(List<ChatEntry> chat) { return String.join(" / ", chat.stream().map(ChatEntry::text).toList()); }

    private static void delete(Path folder) throws Exception {
        try (Stream<Path> files = Files.walk(folder)) {
            files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        }
    }
}
