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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.jtools.jtests.core.step.InvalidStepException;
import org.junit.jupiter.api.Test;

/** The model's edit read as the chat's own command, on a test of steps 3 to 7 (a login, step 2): every field checked. */
class EditAnswerTest {

    private static Optional<ChatCommand> read(String answer) throws InvalidStepException {
        return EditAnswer.read(answer, 3, 7);
    }

    @Test
    void readsEachEditOfTheClosedSetAsTheChatsCommand() throws Exception {
        assertEquals(Optional.of(new ChatCommand.Remove(List.of(4, 5))), read("{\"edit\":\"remove\",\"steps\":[5,4,5]}"));
        assertEquals(Optional.of(new ChatCommand.Move(List.of(6), 3, true)), read("{\"edit\":\"move\",\"steps\":[6],\"before\":3}"));
        assertEquals(Optional.of(new ChatCommand.Move(List.of(3, 4), 7, false)), read("{\"edit\":\"move\",\"steps\":[3,4],\"after\":7}"));
        assertEquals(Optional.of(new ChatCommand.MoveToEdge(List.of(7), true)), read("{\"edit\":\"move\",\"steps\":[7],\"to\":\"start\"}"));
        assertEquals(Optional.of(new ChatCommand.Swap(3, 7)), read("{\"edit\":\"swap\",\"steps\":[7,3]}"));
        assertEquals(Optional.of(new ChatCommand.Rename(4, "Open the cart")), read("{\"edit\":\"rename\",\"step\":4,\"caption\":\" Open the cart \"}"));
        assertEquals(Optional.of(new ChatCommand.Change(4, "click Buy")), read("{\"edit\":\"change\",\"step\":4.0,\"request\":\"click Buy\"}"));
        assertEquals(Optional.of(new ChatCommand.Expect(5, "the cart shows 1")), read("{\"edit\":\"check\",\"step\":5,\"request\":\"the cart shows 1\"}"));
        assertEquals(Optional.of(new ChatCommand.DropCheck(5)), read("{\"edit\":\"drop_check\",\"steps\":5}"));
        assertEquals(Optional.of(new ChatCommand.Insert(4, false, "open the cart")), read("{\"edit\":\"insert\",\"after\":4,\"request\":\"open the cart\"}"));
        assertEquals(Optional.of(new ChatCommand.Insert(ChatCommand.Insert.START, true, "accept the cookies")),
                read("{\"edit\":\"insert\",\"after\":2,\"request\":\"accept the cookies\"}"), "after the login: before every step");
        assertEquals(Optional.of(new ChatCommand.Insert(ChatCommand.Insert.START, true, "go")), read("{\"edit\":\"insert\",\"at\":\"start\",\"request\":\"go\"}"));
        assertEquals(Optional.empty(), read("Sorry: {\"edit\":\"none\",\"reason\":\"two edits\"} that's all"));
        assertEquals(Optional.of(new ChatCommand.Duplicate(List.of(4))), read("{\"edit\":\"duplicate\",\"steps\":[4]}"));
        assertEquals(Optional.of(new ChatCommand.ReplaceValue("Alice", "Bob")), read("{\"edit\":\"replace_value\",\"from\":\"Alice\",\"to\":\"Bob\"}"));
        assertEquals(Optional.of(new ChatCommand.Several(List.of(new ChatCommand.Expect(3, "what it did"), new ChatCommand.Change(5, "click Buy")))),
                read("{\"edit\":\"several\",\"edits\":[{\"edit\":\"check\",\"step\":3,\"request\":\"what it did\"},"
                        + "{\"edit\":\"change\",\"step\":5,\"request\":\"click Buy\"}]}"));
    }

    @Test
    void refusesWhatTheTestDoesNotHaveOrTheSetDoesNotKnow() {
        for (String answer : List.of("{\"edit\":\"remove\",\"steps\":[2]}", "{\"edit\":\"remove\",\"steps\":[1]}", "{\"edit\":\"remove\",\"steps\":[8]}",
                "{\"edit\":\"remove\",\"steps\":[]}", "{\"edit\":\"remove\",\"steps\":[\"4\"]}", "{\"edit\":\"change\",\"step\":4.5,\"request\":\"x\"}",
                "{\"edit\":\"swap\",\"steps\":[4,4]}", "{\"edit\":\"swap\",\"steps\":[3,4,5]}", "{\"edit\":\"rename\",\"step\":4}",
                "{\"edit\":\"move\",\"steps\":[4],\"to\":\"middle\"}", "{\"edit\":\"rewrite_everything\"}",
                "{\"action\":\"click\"}", "no JSON at all", "{\"edit\":\"remove\",\"steps\":[3,4,5,6,7,3,4,5,6,7,3]}",
                "{\"edit\":\"replace_value\",\"from\":\"Bob\",\"to\":\"Bob\"}", "{\"edit\":\"replace_value\",\"to\":\"Bob\"}",
                "{\"edit\":\"several\",\"edits\":[{\"edit\":\"check\",\"step\":3,\"request\":\"x\"}]}",
                "{\"edit\":\"several\",\"edits\":[{\"edit\":\"check\",\"step\":3,\"request\":\"x\"},{\"edit\":\"change\",\"step\":3,\"request\":\"y\"}]}",
                "{\"edit\":\"several\",\"edits\":[{\"edit\":\"remove\",\"steps\":[3]},{\"edit\":\"check\",\"step\":4,\"request\":\"y\"}]}",
                "{\"edit\":\"several\",\"edits\":[{\"edit\":\"several\",\"edits\":[]},{\"edit\":\"check\",\"step\":4,\"request\":\"y\"}]}")) {
            InvalidStepException refused = assertThrows(InvalidStepException.class, () -> read(answer), answer);
            assertTrue(!refused.getMessage().isBlank(), answer);
        }
        assertThrows(InvalidStepException.class, () -> read("{\"edit\":\"change\",\"step\":4,\"request\":\"" + "x".repeat(501) + "\"}"), "too long");
    }
}
