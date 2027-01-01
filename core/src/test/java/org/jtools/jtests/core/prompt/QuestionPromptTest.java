package org.jtools.jtests.core.prompt;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class QuestionPromptTest {

    @Test
    void readsTheAnswerItsSourceAndACheckOnlyOfWhatTheSiteShows() {
        assertEquals(new QuestionPrompt.Answer("A Promo code field.", QuestionPrompt.Source.MAP, "check the Promo code field"),
                QuestionPrompt.read("Sure! {\"answer\": \"A Promo code field.\", \"source\": \"map\", \"check\": \"check the Promo code field\"}"));
        assertEquals(new QuestionPrompt.Answer("File ▸ Export tests…", QuestionPrompt.Source.GUIDE, ""),
                QuestionPrompt.read("{\"answer\": \"File ▸ Export tests…\", \"source\": \"guide\", \"check\": \"check the zip\"}"), "no check of the guide");
        assertEquals(new QuestionPrompt.Answer("I cannot tell.", QuestionPrompt.Source.NONE, ""),
                QuestionPrompt.read("{\"answer\": \"I cannot tell.\", \"source\": \"none\", \"check\": \"\"}"));
        assertEquals(new QuestionPrompt.Answer("The basket shows one backpack.", QuestionPrompt.Source.UNSAID, ""),
                QuestionPrompt.read("The basket shows one backpack."), "prose: its source unsaid, not none");
        assertEquals(QuestionPrompt.Source.UNSAID, QuestionPrompt.read("{\"answer\": \"Yes.\", \"source\": \"the page\"}").source());
        assertEquals(new QuestionPrompt.Answer("Le panier contient un article.", QuestionPrompt.Source.PAGE, ""),
                QuestionPrompt.read("{\"answer\": \"Le panier contient un article.\", \"source\": \"page\", \"check\": \"check that it shows <1>\".}"),
                "a mark after the last string, as qwen2.5:7b wrote it: its answer and source, its check left out");
        assertEquals(new QuestionPrompt.Answer("Le panier contient \"un\" sac.", QuestionPrompt.Source.PAGE, ""),
                QuestionPrompt.read("{\"answer\": \"Le panier contient \"un\" sac.\", \"source\": \"page\", \"check\": \"\"}"),
                "JSON broken by quotes left unescaped: its answer all the same");
        assertEquals(QuestionPrompt.MOST_ANSWER + 2, QuestionPrompt.read("x".repeat(5_000)).text().length(), "cut, an ellipsis said");
    }

    @Test
    void tellsTheModelWhenThePageIsCutShortAndWhenASourceIsMissing() {
        String cut = QuestionPrompt.of("is there a promo field?", new QuestionPrompt.Sources("https://shop.example/cart", "- button \"Pay\"", true, "",
                List.of())).question();
        assertTrue(cut.contains("(https://shop.example/cart; cut short: it goes on; for a question about this page only)"), cut);
        assertTrue(cut.contains("(none: the site was not analysed"), cut);
        String whole = QuestionPrompt.of("is there a promo field?", new QuestionPrompt.Sources("", "", false, "",
                List.of(new Passages.Passage("The workspace", "Kept there.")))).question();
        assertTrue(whole.contains("(none: the site is not open)"), whole);
        assertTrue(whole.contains("[The workspace] Kept there."), whole);
        assertFalse(whole.contains("cut short"), whole);
        assertFalse(whole.contains("answer in French"), whole);
        assertTrue(QuestionPrompt.of("comment exporter mes tests ?", new QuestionPrompt.Sources("", "", false, "", List.of())).question()
                .contains("The question is in French: answer in French."), "a small model forgets it");
    }

    @Test
    void readsTheUserGuideTheProgramCarries() {
        assertTrue(QuestionPrompt.guide().stream().anyMatch(passage -> passage.heading().endsWith("Export and import")),
                "doc/USER-GUIDE.md, put among the program's resources by core's pom");
    }
}
