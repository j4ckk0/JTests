package org.jtools.jtests.core.build.chat;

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

/** The kind of edit a model read, doubted against the sentence's verb: the misreadings a trial on real models showed. */
class EditKindTest {

    private static final ChatCommand CHECK = new ChatCommand.Expect(7, "verify the return date is saved");

    @Test
    void doubtsAnotherKindOfEditThanTheVerbAsks() {
        assertEquals("I read a check, while your sentence says “copy”: if that is not what you meant, say “no”, then say it with the step numbers.",
                doubt("copy the steps that type and save the return date", CHECK));
        assertEquals("I read a check, while your sentence says “call”: if that is not what you meant, say “no”, then say it with the step numbers.",
                doubt("call the search step: Look for the book", new ChatCommand.Expect(3, "Look for the book")));
        assertEquals("I read a check, while your sentence says “ne vérifie plus”: if that is not what you meant, say “no”, then say it with the step numbers.",
                doubt("ne vérifie plus la page du livre", new ChatCommand.Expect(4, "the book page is shown")), "check it no more");
        assertEquals("I read steps removed, while your sentence says “stop checking”: if that is not what you meant, say “no”, then say it with the step numbers.",
                doubt("stop checking the book page", new ChatCommand.Remove(List.of(4))), "the check only, not the step");
        assertEquals("I read steps moved, while your sentence says “Échange”: if that is not what you meant, say “no”, then say it with the step numbers.",
                doubt("Échange l'étape du paiement et la première", new ChatCommand.MoveToEdge(List.of(7), true)), "the user's own letters");
        assertEquals("I read a check dropped, while your sentence says “add a check”: if that is not what you meant, say “no”, then say it with the step numbers.",
                doubt("please add a check after the payment step", new ChatCommand.DropCheck(List.of(7))), "a please first");
    }

    @Test
    void saysNothingWhenTheVerbAsksForTheKindReadOrWhenThereIsNoVerbKnown() {
        assertEquals("", doubt("remove the payment step", new ChatCommand.Remove(List.of(7))));
        assertEquals("", doubt("remove the check of the payment step", new ChatCommand.DropCheck(List.of(7))));
        assertEquals("", doubt("drop the payment step", new ChatCommand.DropCheck(List.of(7))), "drop: a step or its check");
        assertEquals("", doubt("no need to check the loan anymore", new ChatCommand.DropCheck(List.of(5))));
        assertEquals("", doubt("move the payment step first", new ChatCommand.MoveToEdge(List.of(7), true)));
        assertEquals("", doubt("do the borrow step twice", new ChatCommand.Duplicate(List.of(5))));
        assertEquals("", doubt("add a step before logging out: open the profile", new ChatCommand.Insert(9, true, "open the profile")));
        assertEquals("", doubt("add a check after every step", new ChatCommand.Several(List.of(new ChatCommand.Expect(2, "x"), new ChatCommand.Expect(3, "x")))));
        assertEquals("", doubt("the borrow step should press Reserve instead", new ChatCommand.Change(5, "press Reserve")), "no verb first");
        assertEquals("", doubt("change the checkout step: check the total", new ChatCommand.Change(6, "check the total")), "change: any kind of change");
        assertEquals("", doubt("delete the verification step", new ChatCommand.Remove(List.of(5))), "a step that is a check, removed");
        assertEquals("", doubt("remove the check step", new ChatCommand.Remove(List.of(5))));
        assertEquals("", doubt("check the total after the cart step", new ChatCommand.Insert(4, false, "check the total")), "a step that checks");
    }

    /** The doubt as the chat says it in English. */
    private static String doubt(String sentence, ChatCommand read) {
        return EditKind.doubt(sentence, read).english();
    }

    private static String kind(ChatCommand edit) {
        return EditKind.kind(edit).english();
    }
}
