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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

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
    void putsAnEditWhereTheSentenceSaysByAStepsNumber() {
        ChatCommand toStart = new ChatCommand.MoveToEdge(List.of(8), true), afterSix = new ChatCommand.Move(List.of(8), 6, false);
        assertEquals(afterSix, EditKind.placedAsSaid("move logging out to right after step 6", toStart), "\"logging\" out says no start");
        assertEquals(afterSix, EditKind.placedAsSaid("déplace l'étape 8 juste après l’étape 6", new ChatCommand.Move(List.of(8), 6, true)));
        assertEquals(new ChatCommand.Insert(6, false, "sort"), EditKind.placedAsSaid("after step 6, sort", new ChatCommand.Insert(6, true, "sort")));
        assertEquals(new ChatCommand.Insert(2, false, "sort"), EditKind.placedAsSaid("right after step 2, sort", new ChatCommand.Insert(3, false, "sort")));
        for (String said : List.of("make step 8 the first thing done after step 2", "move step 8 to the start", "put step 8 after steps 4 and 5",
                "put step 8 after step 4, before step 6", "move step 6 after step 8")) {
            assertEquals(toStart, EditKind.placedAsSaid(said, toStart), said);
        }
    }

    @Test
    void asksAgainForAPlaceTheSentenceDoesNotSay() {
        ChatCommand toStart = new ChatCommand.MoveToEdge(List.of(8), true), beforeSix = new ChatCommand.Move(List.of(8), 6, true);
        assertTrue(EditKind.placeToAnswerAgain("la référence doit passer avant le montant", toStart).contains("in \"before\""));
        assertTrue(EditKind.placeToAnswerAgain("right after step 6, trie par date", new ChatCommand.Insert(6, true, "trie par date")).contains("says \"after\""));
        assertTrue(EditKind.placeToAnswerAgain("déplace l'étape 8 après l'étape 6", beforeSix).contains("says \"after\""));
        assertNull(EditKind.placeToAnswerAgain("make step 8 open the menu", toStart), "no place said: doubted, not asked again");
        assertNull(EditKind.placeToAnswerAgain("move step 8 before step 6", beforeSix));
        assertNull(EditKind.placeToAnswerAgain("move step 8 before step 6, not after", beforeSix), "both said: not known which");
        assertNull(EditKind.placeToAnswerAgain("put step 8 right after logging in", toStart));
        assertNull(EditKind.placeToAnswerAgain("make step 8 the first thing done after step 2", toStart));
        assertNull(EditKind.placeToAnswerAgain("after logging in, close the banner", new ChatCommand.Insert(3, true, "close the banner")), "the start, said by the login");
    }

    @Test
    void saysNothingWhenTheVerbAsksForTheKindReadOrWhenThereIsNoVerbKnown() {
        assertEquals("", doubt("remove the payment step", new ChatCommand.Remove(List.of(7))));
        assertEquals("", doubt("remove the check of the payment step", new ChatCommand.DropCheck(List.of(7))));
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

    @Test
    void doubtsARenameOfASentenceThatSpeaksOfNoName() {
        assertEquals("I read a step renamed, while your sentence speaks of no name: if that is not what you meant, say “no”, then say it with the step numbers.",
                EditKind.doubt("the hotel step should open Hôtel Carlton instead", new ChatCommand.Rename(5, "Open the hotel Carlton")).english());
        assertTrue(EditKind.doubt("relabel the dates step as \"Pick the dates\"", new ChatCommand.Rename(4, "Pick the dates")).isEmpty());
        assertTrue(EditKind.doubt("appelle l'étape de réservation « Réserver »", new ChatCommand.Rename(6, "Réserver")).isEmpty());
    }

    @Test
    void doubtsOneEditReadOfSeveralAsked() {
        assertEquals("Your sentence asks for several changes, and I read only one: if you meant them all, say “no”, then say them one by one.",
                EditKind.doubt("move the search to the end and add a step that closes the popup", new ChatCommand.MoveToEdge(List.of(3), false)).english());
        assertFalse(EditKind.doubt("déplace la recherche à la fin et ajoute une étape qui ferme la popup", new ChatCommand.MoveToEdge(List.of(3), false)).isEmpty());
        assertTrue(EditKind.doubt("remove step 3 and step 5", new ChatCommand.Remove(List.of(3, 5))).isEmpty(), "one edit of two steps");
        assertTrue(EditKind.doubt("change step 4: remove the coupon and check the total", new ChatCommand.Change(4, "remove the coupon and check the total")).isEmpty(),
                "after a colon, what the step does");
    }

    @Test
    void doubtsACheckDroppedWhenTheSentenceSpeaksOfNone() {
        assertEquals("I read a check dropped, while your sentence says “drop”: if that is not what you meant, say “no”, then say it with the step numbers.",
                doubt("drop the payment step", new ChatCommand.DropCheck(List.of(7))));
        assertEquals("", doubt("drop the payment step's verification", new ChatCommand.DropCheck(List.of(7))));
    }

    @Test
    void doubtsOneStepsEditOfAValueSaidToChangeEverywhere() {
        assertEquals("I read a step changed, while your sentence says “every 14/04/2027”: if that is not what you meant, say “no”, then say it with the step numbers.",
                doubt("every 14/04/2027 in the test should become 21/04/2027", new ChatCommand.Change(4, "enter 21/04/2027")));
        assertFalse(EditKind.doubt("dans tout le test, « Lyon » devient « Nice »", new ChatCommand.Rename(3, "Nice")).isEmpty());
        assertEquals("", doubt("every 14/04/2027 in the test should become 21/04/2027", new ChatCommand.ReplaceValue("14/04/2027", "21/04/2027")));
        assertEquals("", doubt("drop every check in the test", new ChatCommand.DropCheck(List.of(5, 6))), "every check: not a value");
    }

    @Test
    void doubtsAPlaceReadAwayFromTheStartOrTheEndTheSentenceSays() {
        // the test's own steps are 3 to 11: its start is before step 3, after the login; its end after step 11
        assertEquals("I read steps moved, while your sentence says “juste après s'être connecté”, the start of the test, right after the login: if that is not what you meant, say “no”, then say it with the step numbers.",
                EditKind.placeDoubt("l'étape 8 devrait ouvrir le test, juste après s'être connecté", new ChatCommand.Move(List.of(8), 11, false), 3, 11).english());
        assertEquals("I read steps moved, while your sentence says “après tout le reste”, the end of the test: if that is not what you meant, say “no”, then say it with the step numbers.",
                EditKind.placeDoubt("repousse les étapes 3 et 4 après tout le reste", new ChatCommand.Move(List.of(3, 4), 6, false), 3, 11).english());
        assertTrue(EditKind.placeDoubt("l'étape 8 devrait ouvrir le test, juste après s'être connecté", new ChatCommand.Move(List.of(8), 3, true), 3, 11).isEmpty());
        assertTrue(EditKind.placeDoubt("une fois connecté, ferme le bandeau", new ChatCommand.Insert(2, false, "ferme le bandeau"), 3, 11).isEmpty(), "after the login");
        assertTrue(EditKind.placeDoubt("send the child seat to the very bottom", new ChatCommand.MoveToEdge(List.of(7), false), 3, 11).isEmpty());
        assertTrue(EditKind.placeDoubt("push the seat after everything else", new ChatCommand.Move(List.of(7), 11, false), 3, 11).isEmpty());
        assertTrue(EditKind.placeDoubt("remove the first thing", new ChatCommand.Remove(List.of(3)), 3, 11).isEmpty(), "no step placed");
    }

    @Test
    void doubtsAMoveToAnEdgeTheSentenceNeverNames() {
        assertEquals("I read steps moved to the start or the end of the test, while your sentence names neither: if that is not what you meant, say “no”, then say it with the step numbers.",
                EditKind.placeDoubt("l'ouverture du site doit aller sur /evenements", new ChatCommand.MoveToEdge(List.of(4), true), 3, 11).english());
        assertEquals("I read steps moved to the start or the end of the test, while your sentence names neither: if that is not what you meant, say “no”, then say it with the step numbers.",
                EditKind.placeDoubt("l'étape des places doit prendre l'orchestre à la place", new ChatCommand.MoveToEdge(List.of(6), true), 3, 11).english());
        assertTrue(EditKind.placeDoubt("bump the dates up to first", new ChatCommand.MoveToEdge(List.of(4), true), 3, 11).isEmpty());
        assertTrue(EditKind.placeDoubt("mets la recherche en tête", new ChatCommand.MoveToEdge(List.of(3), true), 3, 11).isEmpty());
        assertTrue(EditKind.placeDoubt("la déconnexion doit finir le test", new ChatCommand.MoveToEdge(List.of(9), false), 3, 11).isEmpty());
        assertTrue(EditKind.placeDoubt("l'ouverture du site doit aller sur /evenements", new ChatCommand.Change(4, "aller sur /evenements"), 3, 11).isEmpty(), "not a move");
    }
}
