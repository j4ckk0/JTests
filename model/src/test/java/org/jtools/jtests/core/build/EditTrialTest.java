package org.jtools.jtests.core.build;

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

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.build.chat.ChangeOrAdd;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.EditAnswer;
import org.jtools.jtests.core.build.chat.StepNumbering;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.EditPrompt;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.model.OpenAiCompatibleModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * A trial of the chat's reading of a change of the steps on a real model, served by Ollama: each sentence of the
 * trial's sets read as Build reads it — by the chat's own patterns ({@link ChatCommand}), else by the model ({@link
 * EditPrompt}, checked by {@link EditAnswer}, asked again with the reason as Build does) — and scored against what a
 * person means. A measure, never a gate: it runs only when asked, and fails on no score.
 * <pre>
 * mvn -o -pl model -am test -Dtest=EditTrialTest -Dsurefire.failIfNoSpecifiedTests=false -Djtests.trial.model=qwen3:1.7b
 * </pre>
 * {@code jtests.trial.model}: one model or several, comma-separated; {@code jtests.trial.sets}: shop, library,
 * booking, mail, support, bank (all by default; bank held out, never tuned on); {@code jtests.trial.runs}: runs of each, 2 by default — a model's answers vary from one run
 * to the next —; {@code jtests.trial.system}: a file whose text replaces the prompt's system text, to try a variant
 * before changing it; {@code jtests.trial.numbered}: false to ask the model the sentence as it was said, without the
 * steps it names by their words numbered first; {@code jtests.trial.url}: Ollama's address. Each set's lines go to {@code
 * model/target/edit-trial/}, the scores to the console. It lives in this module, in the chat's package: it needs the
 * Ollama client, and the chat's checks it reads with are its own.
 */
@EnabledIfSystemProperty(named = "jtests.trial.model", matches = ".+")
class EditTrialTest {

    @Test
    void readsEachSentenceAsBuildDoesAndScoresIt() throws Exception {
        String url = System.getProperty("jtests.trial.url", "http://127.0.0.1:11434");
        assumeTrue(answers(url), "Ollama does not answer at " + url);
        List<String> sets = List.of(System.getProperty("jtests.trial.sets", String.join(",", EditTrialSets.names())).split(","));
        int runs = Integer.parseInt(System.getProperty("jtests.trial.runs", "2"));
        String variant = System.getProperty("jtests.trial.system", "");
        String system = variant.isBlank() ? null : Files.readString(Path.of(variant));
        // the module's folder, which Maven names: the tests may run from the project's
        Path out = Files.createDirectories(Path.of(System.getProperty("basedir", "."), "target", "edit-trial"));
        List<String> scores = new ArrayList<>();
        for (String name : System.getProperty("jtests.trial.model").split(",")) {
            LanguageModel model = new OpenAiCompatibleModel("Ollama", url, name.strip(), "", OpenAiCompatibleModel.Server.OLLAMA, null);
            for (String set : sets) {
                List<String> lines = new ArrayList<>();
                scores.add(name.strip() + " on " + set.strip() + (system == null ? "" : " (" + variant + ")") + ": "
                        + trial(model, EditTrialSets.named(set.strip()), runs, system, lines));
                Files.write(out.resolve(name.strip().replace(':', '-') + "-" + set.strip() + ".txt"), lines);
            }
        }
        scores.forEach(System.out::println);
    }

    /** The scores of each run, the sentences the chat reads by itself, and those the model never read right. */
    private static String trial(LanguageModel model, EditTrialSets.Trial trial, int runs, String system, List<String> lines) throws Exception {
        Map<String, Integer> rightBySentence = new LinkedHashMap<>();
        List<Integer> totals = new ArrayList<>();
        int readByItself = 0, readRightByItself = 0, askedFirst = 0, byWords = 0, byWordsRight = 0;
        int partialAsked = 0, partialNumberedRight = 0, partialSaidRight = 0;
        // as Build does, unless -Djtests.trial.numbered=false: to measure the model on the sentence as it was said
        boolean numbering = !"false".equals(System.getProperty("jtests.trial.numbered"));
        for (int run = 1; run <= runs; run++) {
            int right = 0;
            for (EditTrialSets.Case each : trial.cases()) {
                ChatCommand routed = ChatCommand.read(each.sentence());
                if (routed instanceof ChatCommand.Build && ChangeOrAdd.mayBeAChange(each.sentence(), trial.planSteps())) {
                    // the chat asks whether it is a change or steps to add: the person says which
                    if (run == 1) {
                        askedFirst++;
                        lines.add("ASKED: CHANGE OR ADD? " + each.sentence() + (each.right().contains("Build") ? " (steps to add is right too)" : ""));
                    }
                    continue;
                }
                if (!(routed instanceof ChatCommand.Unclear)) {
                    boolean ok = each.right().contains("Build") && routed instanceof ChatCommand.Build || each.accepts(routed.toString());
                    if (run == 1) {
                        readByItself++;
                        if (ok) readRightByItself++;
                        lines.add((ok ? "BY ITSELF, RIGHT " : "BY ITSELF, WRONG ") + each.sentence() + " => " + routed);
                    }
                    continue;
                }
                StepNumbering.Numbering numberedSo = numbering ? StepNumbering.numbering(each.sentence(), trial.planSteps(), trial.first())
                        : new StepNumbering.Numbering("", false);
                String numbered = numberedSo.text();
                java.util.Optional<ChatCommand> own = StepNumbering.readNumbered(numbered);
                if (own.isPresent()) {
                    if (run == 1) {
                        byWords++;
                        boolean ok = each.accepts(own.get().toString());
                        if (ok) byWordsRight++;
                        lines.add((ok ? "BY ITS WORDS, RIGHT " : "BY ITS WORDS, WRONG ") + each.sentence() + " => " + numbered + " => " + own.get());
                    }
                    continue;
                }
                if (run == 1 && !numbered.isEmpty()) lines.add((numberedSo.partial() ? "NUMBERED IN PART " : "NUMBERED ") + each.sentence() + " => " + numbered);
                boolean partial = numberedSo.partial() && !numbered.isEmpty();
                if (partial) {
                    // numbered in part: Build asks the sentence as said; the model asked it so numbered too, to weigh them
                    String so = asked(model, trial, numbered, system, lines);
                    boolean soRight = so != null && each.accepts(so);
                    if (soRight) partialNumberedRight++;
                    partialAsked++;
                    lines.add("run " + run + " NUMBERED IN PART " + (soRight ? "RIGHT " : "WRONG ") + each.sentence() + " => " + (so == null ? "REFUSED" : so));
                }
                String got = asked(model, trial, numbered.isEmpty() || partial ? each.sentence() : numbered, system, lines);
                boolean ok = got != null && each.accepts(got);
                if (ok) right++;
                if (ok && partial) partialSaidRight++;
                rightBySentence.merge(each.sentence(), ok ? 1 : 0, Integer::sum);
                lines.add("run " + run + (ok ? " RIGHT " : " WRONG ") + each.sentence() + " => " + (got == null ? "REFUSED" : got));
            }
            totals.add(right);
        }
        int asked = trial.cases().size() - readByItself - askedFirst - byWords;
        List<String> never = rightBySentence.entrySet().stream().filter(e -> e.getValue() == 0).map(Map.Entry::getKey).toList();
        lines.add("never right: " + never);
        return "the chat " + readRightByItself + " right of " + readByItself + " by itself, " + byWordsRight + " right of " + byWords
                + " by the steps' words, " + askedFirst + " asked about first; the model "
                + totals + " right of " + asked
                + " per run" + (partialAsked == 0 ? "" : "; numbered in part, " + partialAsked + " asked: " + partialNumberedRight
                        + " right so, " + partialSaidRight + " as said")
                + (never.isEmpty() ? "" : "; never right: " + never);
    }

    /**
     * The edit the model reads, as Build asks it — again with the reason, as many times —: null when every answer was
     * refused. Each answer refused is a line, with the reason the model is given.
     */
    private static String asked(LanguageModel model, EditTrialSets.Trial trial, String sentence, String system, List<String> lines) throws Exception {
        String feedback = "";
        java.util.Set<String> refusedAnswers = new java.util.HashSet<>();
        for (int attempt = 1; attempt <= StepAsker.ATTEMPTS; attempt++) {
            ModelRequest request = EditPrompt.of(sentence, trial.steps(), feedback);
            if (system != null) request = new ModelRequest(system, request.question(), null);
            String answer = model.answer(request);
            try {
                return EditAnswer.read(answer, trial.first(), trial.last()).map(Object::toString).orElse("none");
            } catch (InvalidStepException refused) {
                feedback = EditPrompt.refused(answer, refused.getMessage());
                lines.add("    refused: " + refused.getMessage() + " | the answer: " + answer.replace('\n', ' ').strip());
                // as Build does: the same answer again ends the asking
                if (!refusedAnswers.add(answer.replaceAll("\\s+", ""))) break;
            }
        }
        return null;
    }

    private static boolean answers(String url) {
        try {
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            return http.send(HttpRequest.newBuilder(URI.create(url + "/api/tags")).timeout(Duration.ofSeconds(5)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (Exception unreachable) {
            return false;
        }
    }
}
