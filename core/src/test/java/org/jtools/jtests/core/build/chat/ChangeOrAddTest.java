package org.jtools.jtests.core.build.chat;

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

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;

/** When the chat asks whether a sentence is a change of the steps or steps to add, and how it reads the answer. */
class ChangeOrAddTest {

    private static PlanStep step(String action) throws Exception {
        return new PlanStep(((NextStep.Proposed) StepParser.parse(action, URI.create("https://library.example"))).step(), null);
    }

    /** A library's steps 3 to 5: search, open the loans, log out. */
    private static List<PlanStep> library() throws Exception {
        return List.of(
                step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"searchbox\",\"name\":\"Search\"},\"value\":\"Dune\",\"caption\":\"Search for Dune\"}"),
                step("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"My loans\"},\"caption\":\"Open my loans\"}"),
                step("{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Log out\"},\"caption\":\"Log out\"}"));
    }

    @Test
    void asksWhenASentencePlacesOrReplacesWhatAStepDoes() throws Exception {
        assertTrue(ChangeOrAdd.mayBeAChange("look for Foundation instead of Dune", library()));
        assertTrue(ChangeOrAdd.mayBeAChange("after opening my loans, check that Dune is listed", library()));
        assertTrue(ChangeOrAdd.mayBeAChange("mets la recherche à la fin", library()), "an edit verb, in French on English steps");
        assertTrue(ChangeOrAdd.mayBeAChange("après avoir ouvert mes prêts, vérifie que Dune est listé", library()), "French words for the step's");
        assertTrue(ChangeOrAdd.mayBeAChange("don't check my loans", library()), "a check dropped, or a box left unticked");
        assertTrue(ChangeOrAdd.mayBeAChange("take out the search", library()), "a step taken out by its words");
        assertTrue(ChangeOrAdd.mayBeAChange("euh... tu peux virer la recherche ?", library()), "after a filler and a polite start, French");
        assertTrue(ChangeOrAdd.mayBeAChange("drop the one before last", library()), "a step by its place");
        assertTrue(ChangeOrAdd.mayBeAChange("swap the search and my loans", library()));
        assertTrue(ChangeOrAdd.mayBeAChange("remonte « mes prêts » tout en haut", library()), "a step's name in quotes");
        assertTrue(ChangeOrAdd.mayBeAChange("the search should look for Foundation", library()), "what a step should do");
        assertTrue(ChangeOrAdd.mayBeAChange("before my loans, add a step that opens the news", library()));
        assertTrue(ChangeOrAdd.mayBeAChange("call the search \"Look for Dune\"", library()), "a step renamed by its words");
        assertTrue(ChangeOrAdd.mayBeAChange("call the new step \"Look for Dune\"", library()), "a step, however new");
    }

    @Test
    void neverAsksForStepsThatOnlyAdd() throws Exception {
        assertFalse(ChangeOrAdd.mayBeAChange("open the profile", library()), "nothing placed or replaced");
        assertFalse(ChangeOrAdd.mayBeAChange("borrow Foundation instead of the comic", library()), "no step's words");
        assertFalse(ChangeOrAdd.mayBeAChange("look for Foundation instead of Dune", List.of()), "no step yet");
        assertFalse(ChangeOrAdd.mayBeAChange("after logging in, open my loans", library()), "a step after the login, not after a step");
        assertFalse(ChangeOrAdd.mayBeAChange("after opening the menu, click Settings", library()), "one word of a step only");
        assertFalse(ChangeOrAdd.mayBeAChange("remove Dune from my loans", library()), "a thing taken from a place on the page");
        assertFalse(ChangeOrAdd.mayBeAChange("put Dune in my loans before the search", library()), "a thing put in a place on the page");
        assertFalse(ChangeOrAdd.mayBeAChange("after logging out, open the home page", library()), "after the last step: steps added there");
        assertFalse(ChangeOrAdd.mayBeAChange("the next step should open my loans", library()), "the next step, to add");
        assertFalse(ChangeOrAdd.mayBeAChange("my loans should be shown on the home page", library()), "what the site shows, not what a step does");
        assertFalse(ChangeOrAdd.mayBeAChange("appelle la nouvelle recherche « Polars »", library()), "a new thing, no step does it yet");
        assertFalse(ChangeOrAdd.mayBeAChange("scroll to the bottom of the page", library()));
        assertFalse(ChangeOrAdd.mayBeAChange("don't check the newsletter box", library()), "no step's words: a box left unticked");
        assertFalse(ChangeOrAdd.mayBeAChange("move to the top of the page", library()), "the page moved, not a step");
        assertFalse(ChangeOrAdd.mayBeAChange("1. open my loans\n2. search for Foundation instead of Dune", library()), "several steps asked");
    }

    @Test
    void readsTheAnswer() {
        for (String change : List.of("change", "Change.", "change them", "modifier", "a change")) assertEquals(true, ChangeOrAdd.answer(change), change);
        for (String add : List.of("add", "Add!", "new steps", "ajoute", "nouvelles étapes")) assertEquals(false, ChangeOrAdd.answer(add), add);
        for (String other : List.of("yes", "remove step 3", "change step 3: click Save")) assertEquals(null, ChangeOrAdd.answer(other), other);
    }
}
