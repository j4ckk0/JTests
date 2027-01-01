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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.StepWordsTest;
import org.junit.jupiter.api.Test;

class CommandCheckTest {

    /** The shop's test as the chat holds it: steps 2 to 7, no login. */
    private static BuildState shop() throws Exception {
        return new BuildState("shop", null, "", Said.NOTHING, "ShopTest", "", null, StepWordsTest.shop(), 2, 1, "", true, null, false, List.of(), false, false, null, Map.of());
    }

    @Test
    void refusesAMoveThatLeavesTheStepsAsTheyAre() throws Exception {
        CommandCheck.ReadBack back = CommandCheck.readBack(shop(), new ChatCommand.Move(List.of(3), 4, true), "step 3 can go");
        assertNull(back.proposed(), "a yes would do nothing");
        assertTrue(back.said().english().contains("but step 3 is already there."), back.said().english());
        assertNull(CommandCheck.readBack(shop(), new ChatCommand.Move(List.of(5), 4, false), "x").proposed(), "after the step before it");
        assertNull(CommandCheck.readBack(shop(), new ChatCommand.MoveToEdge(List.of(7), false), "x").proposed(), "the last to the end");
        assertNull(CommandCheck.readBack(shop(), new ChatCommand.MoveToEdge(List.of(2, 3), true), "x").proposed(), "the first two to the start");
    }

    @Test
    void refusesARenameToTheNameTheStepHas() throws Exception {
        CommandCheck.ReadBack back = CommandCheck.readBack(shop(), new ChatCommand.Rename(7, "pay."), "le titre de l'étape du paiement devrait être Payer");
        assertNull(back.proposed());
        assertTrue(back.said().english().contains("but step 7 is already named so."), back.said().english());
        assertNotNull(CommandCheck.readBack(shop(), new ChatCommand.Rename(7, "Payer"), "x").proposed());
    }

    @Test
    void refusesAValueReplacedThatOnlyACaptionSays() throws Exception {
        CommandCheck.ReadBack caption = CommandCheck.readBack(shop(), new ChatCommand.ReplaceValue("Go to the checkout", "Go to the new checkout"), "x");
        assertNull(caption.proposed(), "a caption is not a value a step types, chooses or checks");
        assertNotNull(CommandCheck.readBack(shop(), new ChatCommand.ReplaceValue("Blue Backpack", "Red Backpack"), "x").proposed(), "a check's text");
        assertNotNull(CommandCheck.readBack(shop(), new ChatCommand.ReplaceValue("backpack", "fleece jacket"), "everywhere it says backpack, put fleece jacket")
                .proposed(), "the check's Backpack, its case aside");
    }

    @Test
    void changesTheOneStepThatClicksAValueReplaced() throws Exception {
        CommandCheck.ReadBack back = CommandCheck.readBack(shop(), new ChatCommand.ReplaceValue("Checkout", "Buy now"), "the checkout should be Buy now");
        assertEquals(new ChatCommand.Change(6, "Go to the buy now"), back.proposed(), "no step types it: what step 6 clicks is changed");
    }

    @Test
    void tellsTheModelTheWayOutOfAnEditThatCannotBeDone() throws Exception {
        ChatCommand noCheck = new ChatCommand.DropCheck(List.of(6));
        assertTrue(CommandCheck.toAnswerAgain(shop(), noCheck, "the checkout is useless").contains("the edit is \"remove\""));
        assertNull(CommandCheck.toAnswerAgain(shop(), noCheck, "no need to verify the checkout"), "a check is meant: the person is told there is none");
        assertNull(CommandCheck.readBack(shop(), noCheck, "no need to verify the checkout").proposed());
        assertNull(CommandCheck.toAnswerAgain(shop(), new ChatCommand.Move(List.of(3), 4, true), "déplace l'étape 3 avant la première"), "already there: told too");
        assertTrue(CommandCheck.toAnswerAgain(shop(), new ChatCommand.ReplaceValue("blue card", "red card"), "x").contains("\"change\""));
        assertTrue(CommandCheck.toAnswerAgain(shop(), new ChatCommand.MoveToEdge(List.of(7), false), "x").contains("already at the end"));
        assertNull(CommandCheck.toAnswerAgain(shop(), new ChatCommand.Remove(List.of(6)), "remove the checkout"));
    }

    @Test
    void offersAMoveThatChangesTheOrder() throws Exception {
        assertNotNull(CommandCheck.readBack(shop(), new ChatCommand.Move(List.of(3), 5, true), "move step 3 before step 5").proposed());
        assertNotNull(CommandCheck.readBack(shop(), new ChatCommand.MoveToEdge(List.of(3), true), "move step 3 to the start").proposed());
    }

    @Test
    void doubtsAStepNumberedThatTheEditLeavesOut() throws Exception {
        CommandCheck.ReadBack back = CommandCheck.readBack(shop(), new ChatCommand.MoveToEdge(List.of(6), false), "move step 3 to the end");
        assertTrue(back.doubted(), back.said().english());
        assertFalse(CommandCheck.readBack(shop(), new ChatCommand.MoveToEdge(List.of(3), false), "move step 3 to the end").doubted());
        // after step 3 is before step 4: the step it goes next to is read too
        assertFalse(CommandCheck.readBack(shop(), new ChatCommand.Insert(4, true, "open the first result"), "add a step after 3 that opens the first result")
                .said().english().contains("which I did not read"));
        assertFalse(CommandCheck.readBack(shop(), new ChatCommand.Move(List.of(3), 6, true), "put step 3 before step 6").doubted(), "the target is read");
    }

    @Test
    void refusesAMoveNextToAStepThatIsNotThere() throws Exception {
        org.jtools.jtests.core.JTestsException refused = org.junit.jupiter.api.Assertions.assertThrows(org.jtools.jtests.core.JTestsException.class,
                () -> CommandCheck.readBack(shop(), new ChatCommand.Move(List.of(4), 9, false), "move the cart step after step 9"));
        assertTrue(refused.getMessage().contains("9"), refused.getMessage());
    }

    @Test
    void doubtsAStepAddedThatAStepDoesAlreadyAndANameNotSaid() throws Exception {
        CommandCheck.ReadBack added = CommandCheck.readBack(shop(), new ChatCommand.Insert(3, true, "open the cart"), "the cart should come before the backpack");
        assertTrue(added.said().english().contains("Step 4 (Open the cart) does that already"), added.said().english());
        CommandCheck.ReadBack named = CommandCheck.readBack(shop(), new ChatCommand.Rename(4, "Open my basket"), "le titre de l'étape 4 doit être : Ouvrir mon panier");
        assertTrue(named.said().english().contains("does not say the name “Open my basket”"), named.said().english());
        assertFalse(CommandCheck.readBack(shop(), new ChatCommand.Rename(4, "Ouvrir mon panier"), "le titre de l'étape 4 doit être : Ouvrir mon panier").doubted());
    }

    @Test
    void doubtsACheckDroppedWhenTheSentenceSpeaksOfNoCheck() throws Exception {
        assertTrue(CommandCheck.readBack(shop(), new ChatCommand.DropCheck(List.of(7)), "can you drop the payment at the end").doubted());
        assertFalse(CommandCheck.readBack(shop(), new ChatCommand.DropCheck(List.of(7)), "drop the check of the payment step").doubted());
    }

    @Test
    void dropsOnlyTheChecksThereAreWhenEveryStepsIsAsked() throws Exception {
        CommandCheck.ReadBack back = CommandCheck.readBack(shop(), new ChatCommand.DropCheck(List.of(2, 3, 4, 5, 6, 7)), "no step should check anything any more");
        List<Integer> dropped = ((ChatCommand.DropCheck) back.proposed()).numbers();
        assertTrue(dropped.contains(7) && dropped.size() < 6, String.valueOf(dropped));
        for (int number : dropped) assertNotNull(StepWordsTest.shop().get(number - 2).expected(), "step " + number + " has a check");
    }

    @Test
    void readsAStepsNewWordsWithoutTheInsteadTheSentenceSaysThemWith() {
        assertEquals("choose the dates 20 to 22 April",
                ((ChatCommand.Change) CommandCheck.withoutInstead(new ChatCommand.Change(4, "choose the dates 20 to 22 April instead"))).instruction());
        assertEquals("Search for hotels in Paris",
                ((ChatCommand.Change) CommandCheck.withoutInstead(new ChatCommand.Change(3, "Search for hotels in Paris instead of Lyon."))).instruction());
        assertEquals("prendre l'orchestre",
                ((ChatCommand.Change) CommandCheck.withoutInstead(new ChatCommand.Change(6, "prendre l'orchestre à la place"))).instruction());
        assertEquals("trier par date",
                ((ChatCommand.Insert) CommandCheck.withoutInstead(new ChatCommand.Insert(3, false, "trier par date plutôt"))).request());
        assertEquals("use coffee instead of tea in the search box",
                ((ChatCommand.Change) CommandCheck.withoutInstead(new ChatCommand.Change(3, "use coffee instead of tea in the search box"))).instruction(),
                "the old value is dropped only when it ends the words");
        assertEquals("instead", ((ChatCommand.Change) CommandCheck.withoutInstead(new ChatCommand.Change(3, "instead"))).instruction());
    }
}
