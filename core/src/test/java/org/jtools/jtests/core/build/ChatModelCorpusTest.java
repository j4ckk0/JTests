package org.jtools.jtests.core.build;

/*-
 * #%L
 * JTests core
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
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.StepNumbering;
import org.jtools.jtests.core.build.chat.StepWordsTest;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.prompt.EditPrompt;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the chat says back for the changes of the steps a model reads — the chat corpus' sentences it sends to the
 * model ({@code chat-corpus-model.tsv}), and changes said to a hotel's test ({@code chat-model-hotel.tsv}) —, each
 * asked several times of a real model, as the product asks it: routed as {@link ChatCorpusTest} does, its steps named
 * by their numbers (StepNumbering), read by {@link EditReader#read} and said back by
 * {@link CommandCheck#readBack}. Each run is one of: right — the edit expected, said back —; wrong, said back
 * undoubted — a yes would do it —; wrong but doubted; none — no edit said back —; missed — taken as steps to add. A
 * sentence the chat asks about (a change, or steps to add?) is answered "a change", its route marked {@code ask:}. Off by default, it needs a model: {@code -Djtests.corpus.model=qwen2.5:7b}, with
 * {@code -Djtests.corpus.url} (Ollama's at 127.0.0.1:11434 by default) and {@code -Djtests.corpus.runs} (3). It writes
 * {@code target/chat-model/report.tsv} and asserts nothing: a model's rate is a measure, not a rule.
 */
@EnabledIfSystemProperty(named = "jtests.corpus.model", matches = ".+")
class ChatModelCorpusTest {

    private static final TestExecutor NO_RUNS = new TestExecutor() {
        @Override
        public void compile(Path sources, List<String> classNames, Path classes) {}

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            throw new UnsupportedOperationException("no runs here");
        }
    };

    /** A sentence, the test it is said to, and the edits it should be said back as. */
    record Case(String id, String set, String lang, String sentence, List<String> expected, String why, String test) {}

    /** The tests the sentences are said to: their steps, numbered from the first, after the site's opening and its login. */
    record Steps(List<PlanStep> steps, int first) {}

    /** A hotel booking's steps 3 to 8. */
    static List<PlanStep> hotel() throws Exception {
        return List.of(
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Destination\"},\"value\":\"Lyon\","
                        + "\"caption\":\"Search for hotels in Lyon\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "12 to 14 March", "Choose the dates 12 to 14 March"), null),
                StepWordsTest.step(StepWordsTest.click("link", "Hôtel Bellecour", "Open the hotel Bellecour"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Book", "Book the room"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Booking confirmed\"},"
                        + "\"value\":\"Booking confirmed\",\"caption\":\"Booking confirmed\"}"),
                StepWordsTest.step(StepWordsTest.click("link", "My bookings", "Open my bookings"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    @Test
    void theModelReadsTheChangesAsExpected(@TempDir Path folder) throws Exception {
        String modelName = System.getProperty("jtests.corpus.model");
        String url = System.getProperty("jtests.corpus.url", "http://127.0.0.1:11434");
        int runs = Integer.getInteger("jtests.corpus.runs", 3);
        Recorded model = new Recorded(new Ollama(url, modelName));

        Map<String, Steps> tests = new LinkedHashMap<>();
        tests.put("shop", new Steps(StepWordsTest.shop(), 2));
        tests.put("library", new Steps(ChatCorpusTest.library(), 3));
        tests.put("webmail", new Steps(ChatCorpusTest.webmail(), 3));
        tests.put("hotel", new Steps(hotel(), 3));
        tests.put("helpdesk", new Steps(ChatCorpusTest.helpdesk(), 3));
        tests.put("trains", new Steps(ChatCorpusTest.trains(), 3));
        tests.put("recipes", new Steps(ChatCorpusTest.recipes(), 2));
        tests.put("concerts", new Steps(ChatCorpusTest.concerts(), 3));
        tests.put("bank", new Steps(ChatCorpusTest.bank(), 3));
        tests.put("cars", new Steps(ChatCorpusTest.cars(), 3));
        tests.put("vet", new Steps(ChatCorpusTest.vet(), 3));
        tests.put("museum", new Steps(ChatCorpusTest.museum(), 3));
        // -Djtests.corpus.sets=helpdesk: those tests' sentences only, a round's held-out set measured alone
        List<String> sets = List.of(System.getProperty("jtests.corpus.sets", "").split(",")).stream().filter(set -> !set.isBlank()).toList();
        List<Case> cases = cases().stream().filter(one -> sets.isEmpty() || sets.contains(one.test())).toList();
        // -Djtests.corpus.ids=h083,m019: those sentences only, a cause of failure looked into
        List<String> ids = List.of(System.getProperty("jtests.corpus.ids", "").split(",")).stream().filter(id -> !id.isBlank()).toList();
        if (!ids.isEmpty()) cases = cases.stream().filter(one -> ids.contains(one.id())).toList();

        // the test as the chat holds it, for its refusals and doubts: each saved, then chosen
        Workbench workbench = new Workbench(new Workspace(folder), NO_RUNS, Map::of);
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, url, modelName, ""));
        Map<String, BuildState> states = new LinkedHashMap<>();
        for (Map.Entry<String, Steps> test : tests.entrySet()) {
            String name = Character.toUpperCase(test.getKey().charAt(0)) + test.getKey().substring(1);
            Site site = workbench.sites().save("", name, "https://" + test.getKey() + ".example/");
            List<BrowserStep> login = test.getValue().first() > TestPlan.LOGIN_STEP
                    ? List.of(new BrowserStep(StepAction.NAVIGATE, null, "https://" + test.getKey() + ".example/login", "Log in")) : List.of();
            workbench.library().save(site.id(), new TestPlan(name + "Test", "", URI.create("https://" + test.getKey() + ".example/"), null, login, false, null,
                    test.getValue().steps()));
            BuildState state = jtests.chooseTest(site.id(), name + "Test");
            if (state.firstStepNumber() != test.getValue().first()) throw new IllegalStateException(test.getKey() + " starts at " + state.firstStepNumber());
            states.put(test.getKey(), state);
        }

        List<String> report = new ArrayList<>();
        report.add(String.join("\t", "id", "set", "lang", "run", "outcome", "route", "said back", "expected", "sentence", "asked", "seconds", "answers"));
        Map<String, int[]> counts = new TreeMap<>();
        int timeouts = 0;
        for (Case one : cases) {
            Steps test = tests.get(one.test());
            BuildState state = states.get(one.test());
            ChatCorpusTest.Outcome first = ChatCorpusTest.outcome(one.sentence(), test.steps(), test.first());
            // "a change, or steps to add?": the user who meant a change says so, and the chat reads it as one it could not
            boolean askedFirst = first.route().equals("ask");
            ChatCorpusTest.Outcome routed = askedFirst ? ChatCorpusTest.unclear(one.sentence(), test.steps(), test.first()) : first;
            boolean asked = routed.route().equals("edit");
            int last = test.first() + test.steps().size() - 1;
            for (int run = 1; run <= (asked ? runs : 1); run++) {
                long start = System.nanoTime();
                model.answers().clear();
                String outcome, saidBack = "";
                switch (routed.route()) {
                    // steps added go after the last: the insert after it that the corpus may expect
                    case "build" -> outcome = one.expected().stream().anyMatch(each -> each.startsWith("insert " + last + " after: ")) ? "right" : "missed";
                    case "own" -> {
                        ChatCommand command = ChatCommand.read(one.sentence());
                        boolean refused;
                        try {
                            refused = !(command instanceof ChatCommand.Talk) && CommandCheck.refusal(state, command) != null;
                            // the steps it names looked up as doing it does: step 1, the login, a step not in the test
                            if (!refused && !(command instanceof ChatCommand.Talk)) CommandCheck.readBack(state, command, one.sentence());
                        } catch (JTestsException refusal) {
                            // the chat says why it cannot (step 2 is the login…): refused all the same
                            refused = true;
                        }
                        saidBack = refused ? "" : lastSteps(ChatCorpusTest.shown(command), last);
                        outcome = scored(one.expected(), refused ? null : saidBack, false, test.first(), last);
                    }
                    default -> {
                        Optional<ChatCommand> read;
                        if (routed.route().equals("words")) {
                            read = StepNumbering.readNumbered(StepNumbering.numbering(one.sentence(), test.steps(), test.first()).text());
                        } else {
                            String question = routed.asked();
                            try {
                                read = EditReader.read(model, question, EditPrompt.steps(test.first(), test.steps()), state);
                            } catch (JTestsException noEdit) {
                                read = Optional.empty();
                            } catch (LanguageModel.ModelException timedOut) {
                                // the product says the model did not answer: no edit read, and the pass goes on
                                read = Optional.empty();
                                timeouts++;
                            }
                        }
                        CommandCheck.ReadBack back;
                        try {
                            back = read.map(command -> CommandCheck.readBack(state, command, one.sentence())).orElse(null);
                        } catch (JTestsException refused) {
                            // the chat says why it cannot (step 2 is the login…): no edit said back
                            back = null;
                        }
                        saidBack = back == null || back.proposed() == null ? "" : ChatCorpusTest.shown(back.proposed());
                        saidBack = lastSteps(saidBack, last);
                        outcome = scored(one.expected(), saidBack.isEmpty() ? null : saidBack, back != null && back.doubted(), test.first(), last);
                    }
                }
                double seconds = (System.nanoTime() - start) / 1e9;
                report.add(String.join("\t", one.id(), one.set(), one.lang(), String.valueOf(run), outcome, (askedFirst ? "ask:" : "") + routed.route(), saidBack,
                        String.join(" | ", one.expected()), one.sentence(), routed.asked(), String.format(java.util.Locale.ROOT, "%.1f", seconds),
                        String.join(" || ", model.answers())));
                int[] count = counts.computeIfAbsent(one.set() + " " + one.lang(), key -> new int[OUTCOMES.size()]);
                count[OUTCOMES.indexOf(outcome)]++;
            }
        }
        System.out.println("model timeouts, counted as none: " + timeouts);
        Path written = Path.of(ChatModelCorpusTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent()
                .resolve("chat-model").resolve("report.tsv");
        Files.createDirectories(written.getParent());
        Files.write(written, report, StandardCharsets.UTF_8);
        StringBuilder summary = new StringBuilder("chat model " + modelName + ", " + runs + " runs (" + String.join(", ", OUTCOMES) + "):");
        counts.forEach((key, count) -> summary.append("\n  ").append(key).append(": ").append(Arrays.toString(count)));
        System.out.println(summary);
    }

    static final List<String> OUTCOMES = List.of("right", "wrong", "doubted", "none", "missed");

    /**
     * One run's outcome: {@code saidBack} null when no edit was said back. A reorder that leaves steps {@code first} to
     * {@code last} in the order expected is right, said otherwise or not: "move 10 before 5" for "move 10 after 4".
     */
    static String scored(List<String> expected, String saidBack, boolean doubted, int first, int last) {
        if (saidBack == null) return expected.contains("none") ? "right" : "none";
        boolean right = expected.stream().anyMatch(one -> matches(one, saidBack) || ChatCorpusTest.sameOrder(one, saidBack, first, last));
        return right ? "right" : doubted ? "doubted" : "wrong";
    }

    /** Whether an edit said back is one expected: "several: CMD ; CMD" each in order, "several: *" any several. */
    static boolean matches(String expected, String saidBack) {
        if (expected.equals("none")) return false;
        expected = afterThePrevious(expected);
        saidBack = afterThePrevious(saidBack);
        if (expected.startsWith("several: ") && saidBack.startsWith("several: ")) {
            String want = expected.substring("several: ".length()), got = saidBack.substring("several: ".length());
            if (want.equals("*")) return true;
            List<String> wants = List.of(want.split(" ; ")), gots = List.of(got.split(" ; "));
            if (wants.size() != gots.size()) return false;
            for (int i = 0; i < wants.size(); i++) {
                if (!ChatCorpusTest.matches(wants.get(i), new ChatCorpusTest.Outcome("own", gots.get(i), ""))) return false;
            }
            return true;
        }
        // a value's case aside: "replace backpack -> fleece jacket" is "replace Backpack -> fleece jacket"
        if (expected.startsWith("replace ") && saidBack.startsWith("replace ")) return expected.equalsIgnoreCase(saidBack);
        return ChatCorpusTest.matches(expected, new ChatCorpusTest.Outcome("own", saidBack, ""));
    }

    /** The last steps taken out, said by their numbers: "removeLast 2" is "remove 7,8" when the test ends at step 8. */
    static String lastSteps(String edit, int last) {
        java.util.regex.Matcher count = java.util.regex.Pattern.compile("^removeLast (\\d+)$").matcher(edit);
        if (!count.matches()) return edit;
        int k = Integer.parseInt(count.group(1));
        return "remove " + java.util.stream.IntStream.rangeClosed(last - k + 1, last).mapToObj(String::valueOf).collect(java.util.stream.Collectors.joining(","));
    }

    /** An insert before a step, said as the same insert after the step before it: "insert 4 before: …" is "insert 3 after: …". */
    private static String afterThePrevious(String edit) {
        java.util.regex.Matcher before = java.util.regex.Pattern.compile("^insert (\\d+) before: ").matcher(edit);
        return before.find() ? "insert " + (Integer.parseInt(before.group(1)) - 1) + " after: " + edit.substring(before.end()) : edit;
    }

    /** The corpus' sentences the model reads, with their expected edit; then the hotel's. */
    static List<Case> cases() throws Exception {
        Map<String, String[]> sentences = new LinkedHashMap<>();
        for (String[] file : new String[][] {{"chat-corpus.tsv", "shop"}, {"chat-corpus-library.tsv", "library"}, {"chat-corpus-webmail.tsv", "webmail"},
                {"chat-corpus-helpdesk.tsv", "helpdesk"}, {"chat-corpus-trains.tsv", "trains"},
                {"chat-corpus-recipes.tsv", "recipes"}, {"chat-corpus-concerts.tsv", "concerts"},
                {"chat-corpus-bank.tsv", "bank"}, {"chat-corpus-cars.tsv", "cars"}}) {
            for (String line : lines(file[0])) {
                String[] fields = line.split("\t", -1);
                sentences.put(fields[0], new String[] {fields[3], fields[4], file[1]});
            }
        }
        List<Case> cases = new ArrayList<>();
        for (String line : lines("chat-corpus-model.tsv")) {
            String[] fields = line.split("\t", -1);
            String[] said = sentences.get(fields[0]);
            if (said == null) throw new IllegalStateException("no sentence " + fields[0]);
            cases.add(new Case(fields[0], "corpus", said[0], said[1], List.of(fields[1].split(" \\| ")), fields[2], said[2]));
        }
        for (String line : lines("chat-model-hotel.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "hotel", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "hotel"));
        }
        for (String line : lines("chat-model-helpdesk.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "helpdesk", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "helpdesk"));
        }
        for (String line : lines("chat-model-trains.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "trains", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "trains"));
        }
        for (String line : lines("chat-model-recipes.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "recipes", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "recipes"));
        }
        for (String line : lines("chat-model-concerts.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "concerts", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "concerts"));
        }
        for (String line : lines("chat-model-bank.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "bank", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "bank"));
        }
        for (String line : lines("chat-model-cars.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "cars", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "cars"));
        }
        for (String line : lines("chat-model-vet.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "vet", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "vet"));
        }
        for (String line : lines("chat-model-museum.tsv")) {
            String[] fields = line.split("\t", -1);
            cases.add(new Case(fields[0], "museum", fields[1], fields[2], List.of(fields[3].split(" \\| ")), fields[4], "museum"));
        }
        return cases;
    }

    private static List<String> lines(String resource) throws IOException {
        try (InputStream in = ChatModelCorpusTest.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("no " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
        }
    }

    /** The model asked, what it answered kept, each answer on one line: the report shows why an edit was not read. */
    record Recorded(LanguageModel model, List<String> answers) implements LanguageModel {
        Recorded(LanguageModel model) { this(model, new ArrayList<>()); }

        @Override
        public String answer(ModelRequest request) throws ModelException {
            String answer = model.answer(request);
            answers.add(answer.replaceAll("\\s+", " ").strip());
            return answer;
        }

        @Override
        public String describe() { return model.describe(); }
    }

    /**
     * Ollama asked as JTests' own client asks it (OpenAiCompatibleModel, in the model module): the same body, its
     * thinking off — and -Djtests.corpus.temperature=0.8 to measure another temperature than the server's own.
     */
    record Ollama(String url, String model) implements LanguageModel {
        private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

        @Override
        public String answer(ModelRequest request) throws ModelException {
            Map<String, Object> body = Json.obj();
            body.put("model", model);
            body.put("stream", false);
            body.put("reasoning_effort", "none");
            body.put("max_tokens", request.answerTokens());
            String temperature = System.getProperty("jtests.corpus.temperature", "");
            if (!temperature.isEmpty()) body.put("temperature", Double.valueOf(temperature));
            body.put("messages", List.of(Map.of("role", "system", "content", request.system()), Map.of("role", "user", "content", request.question())));
            HttpRequest post = HttpRequest.newBuilder(URI.create(url.replaceAll("/+$", "") + "/v1/chat/completions")).timeout(Duration.ofMinutes(3))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build();
            try {
                HttpResponse<String> response = HTTP.send(post, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) throw new ModelException("HTTP " + response.statusCode() + ": " + response.body());
                if (Json.parse(response.body()) instanceof Map<?, ?> answer && answer.get("choices") instanceof List<?> choices && !choices.isEmpty()
                        && choices.getFirst() instanceof Map<?, ?> choice && choice.get("message") instanceof Map<?, ?> message
                        && message.get("content") instanceof String content) {
                    if ("length".equals(choice.get("finish_reason"))) throw new ModelException("cut at " + request.answerTokens() + " tokens");
                    return content;
                }
                throw new ModelException("not a chat completion: " + response.body());
            } catch (IOException failed) {
                throw new ModelException("Ollama not reached: " + failed.getMessage(), failed);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ModelException("interrupted");
            }
        }

        @Override
        public String describe() { return "Ollama " + model; }
    }
}
