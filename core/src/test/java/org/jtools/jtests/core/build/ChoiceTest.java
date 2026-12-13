package org.jtools.jtests.core.build;

/*-
 * #%L
 * JTests core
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
import java.util.List;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;

/** When the chat asks whether a sentence is a change of the steps or steps to add, and how it reads the answer. */
class ChoiceTest {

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
        assertTrue(Conversation.Choice.mayBeAChange("look for Foundation instead of Dune", library()));
        assertTrue(Conversation.Choice.mayBeAChange("after opening my loans, check that Dune is listed", library()));
        assertTrue(Conversation.Choice.mayBeAChange("mets la recherche à la fin", library()), "an edit verb, in French on English steps");
        assertTrue(Conversation.Choice.mayBeAChange("après avoir ouvert mes prêts, vérifie que Dune est listé", library()), "French words for the step's");
        assertTrue(Conversation.Choice.mayBeAChange("don't check my loans", library()), "a check dropped, or a box left unticked");
    }

    @Test
    void neverAsksForStepsThatOnlyAdd() throws Exception {
        assertFalse(Conversation.Choice.mayBeAChange("open the profile", library()), "nothing placed or replaced");
        assertFalse(Conversation.Choice.mayBeAChange("borrow Foundation instead of the comic", library()), "no step's words");
        assertFalse(Conversation.Choice.mayBeAChange("look for Foundation instead of Dune", List.of()), "no step yet");
        assertFalse(Conversation.Choice.mayBeAChange("after logging in, open my loans", library()), "a step after the login, not after a step");
        assertFalse(Conversation.Choice.mayBeAChange("after opening the menu, click Settings", library()), "one word of a step only");
        assertFalse(Conversation.Choice.mayBeAChange("scroll to the bottom of the page", library()));
        assertFalse(Conversation.Choice.mayBeAChange("don't check the newsletter box", library()), "no step's words: a box left unticked");
        assertFalse(Conversation.Choice.mayBeAChange("move to the top of the page", library()), "the page moved, not a step");
        assertFalse(Conversation.Choice.mayBeAChange("1. open my loans\n2. search for Foundation instead of Dune", library()), "several steps asked");
    }

    @Test
    void readsTheAnswer() {
        for (String change : List.of("change", "Change.", "change them", "modifier", "a change")) assertEquals(true, Conversation.Choice.answer(change), change);
        for (String add : List.of("add", "Add!", "new steps", "ajoute", "nouvelles étapes")) assertEquals(false, Conversation.Choice.answer(add), add);
        for (String other : List.of("yes", "remove step 3", "change step 3: click Save")) assertEquals(null, Conversation.Choice.answer(other), other);
    }
}
