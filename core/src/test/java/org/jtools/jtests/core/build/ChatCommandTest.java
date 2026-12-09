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

import java.util.List;

import org.junit.jupiter.api.Test;

/** What a chat message asks: a simple change of the steps, one in words, or what the test should do. */
class ChatCommandTest {

    @Test
    void readsTheSimpleChangesOfTheSteps() {
        assertEquals(new ChatCommand.Remove(3), ChatCommand.read("remove step 3"));
        assertEquals(new ChatCommand.Remove(3), ChatCommand.read("Delete step 3."));
        assertEquals(new ChatCommand.Remove(3), ChatCommand.read("supprime l'étape 3"));
        assertEquals(new ChatCommand.Move(4, 2, true), ChatCommand.read("move step 4 before step 2"));
        assertEquals(new ChatCommand.Move(2, 5, false), ChatCommand.read("Déplace l'étape 2 après l'étape 5"));
        assertEquals(new ChatCommand.Change(2, "Click the cart icon instead"), ChatCommand.read("change step 2: Click the cart icon instead"));
        assertEquals(new ChatCommand.Rename(2, "Open the cart"), ChatCommand.read("rename step 2: Open the cart"));
        assertEquals(new ChatCommand.LoginByHand(), ChatCommand.read("Log in by hand"));
        assertEquals(new ChatCommand.LoginByHand(), ChatCommand.read("connexion à la main"));
    }

    @Test
    void saysEachCommandAsTheUserWouldTypeIt() {
        // the words the chat shows for the page's step buttons: those the page sent before they sent the command itself
        assertEquals("remove step 3", new ChatCommand.Remove(3).said());
        assertEquals("move step 4 before step 3", new ChatCommand.Move(4, 3, true).said());
        assertEquals("move step 3 after step 4", new ChatCommand.Move(3, 4, false).said());
        assertEquals("rename step 3: Open the list of orders", new ChatCommand.Rename(3, "Open the list of orders").said());
        assertEquals("log in by hand", new ChatCommand.LoginByHand().said());
        for (ChatCommand command : List.of(new ChatCommand.Remove(3), new ChatCommand.Move(4, 3, true), new ChatCommand.Move(3, 4, false),
                new ChatCommand.Rename(3, "Open the list of orders"), new ChatCommand.LoginByHand(),
                new ChatCommand.Change(2, "Click the cart icon instead"), new ChatCommand.Build("Add the backpack"))) {
            assertEquals(command, ChatCommand.read(command.said()), "read back as it was: " + command.said());
        }
    }

    @Test
    void readsAnythingElseAsWhatTheTestShouldDo() {
        assertEquals(new ChatCommand.Build("1. login; 2. add the backpack to the cart"), ChatCommand.read("1. login; 2. add the backpack to the cart"));
        assertEquals(new ChatCommand.Build("remove the backpack from the cart"), ChatCommand.read("remove the backpack from the cart"));
    }

    @Test
    void readsOneStepForEachThingAsked() {
        assertEquals(List.of("add the backpack to the cart"), ChatCommand.stepsAsked("add the backpack to the cart"));
        assertEquals(List.of("login", "add the backpack to the cart", "check the cart shows 1"),
                ChatCommand.stepsAsked("1. login; 2. add the backpack to the cart 3. check the cart shows 1"));
        assertEquals(List.of("open the cart", "check it shows the backpack"), ChatCommand.stepsAsked("1) open the cart\n\n2) check it shows the backpack"));
        assertEquals(List.of("open the cart", "checkout"), ChatCommand.stepsAsked("- open the cart\n* checkout"));
        assertEquals(List.of("add 2 items to the cart"), ChatCommand.stepsAsked("add 2 items to the cart"), "a number in a sentence is no item");
    }
}
