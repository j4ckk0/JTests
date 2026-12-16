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

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;

/** The steps a model read, doubted when one has none of the user's words: the mistakes a trial on real models showed. */
public class StepWordsTest {

    private static final URI ORIGIN = URI.create("https://shop.example");

    public static PlanStep step(String action, String check) throws Exception {
        return new PlanStep(((NextStep.Proposed) StepParser.parse(action, ORIGIN)).step(),
                check == null ? null : ((NextStep.Proposed) StepParser.parse(check, ORIGIN)).step());
    }

    public static String click(String role, String name, String caption) {
        return "{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"" + role + "\",\"name\":\"" + name + "\"},\"caption\":\"" + caption + "\"}";
    }

    /** A shop's steps 2 to 7. */
    public static List<PlanStep> shop() throws Exception {
        return List.of(
                step(click("link", "Inventory", "Open the inventory"), null),
                step(click("button", "Add to cart", "Add the backpack to the cart"), null),
                step(click("link", "Cart", "Open the cart"), null),
                step("{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Blue Backpack\"},\"value\":\"Blue Backpack\",\"caption\":\"Check the backpack is in the cart\"}", null),
                step(click("button", "Checkout", "Go to the checkout"), null),
                step(click("button", "Finish", "Pay"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Thank you\"},\"value\":\"Thank you for your order\",\"caption\":\"Thank you for your order\"}"));
    }

    @Test
    void doubtsTheNeighbouringStepAndNamesTheOneWithTheUsersWords() throws Exception {
        assertEquals("Step 6 has none of your words, step 7 (Pay) has: if you meant it, say “no”, then name the steps by their numbers.",
                doubt("move the payment step first", shop(), 2, List.of(6)));
        assertEquals("Steps 5 and 6 (Check the backpack is in the cart; Go to the checkout) have none of your words.",
                doubt("remove the payment step", shop(), 2, List.of(5, 6, 7)), "steps too many are said too");
        assertEquals("Step 6 (Go to the checkout) has none of your words.",
                doubt("remove the steps about the cart", shop(), 2, List.of(3, 4, 5, 6)));
        assertEquals("Step 3 has none of your words, step 7 (Pay) has: if you meant it, say “no”, then name the steps by their numbers.",
                doubt("répète l'étape « Pay »", shop(), 2, List.of(3)), "accents and quotes do not hide a step's words");
    }

    @Test
    void readsTheWordsTestsUseMostInFrenchAsInEnglish() throws Exception {
        assertEquals("Step 6 has none of your words, step 7 (Pay) has: if you meant it, say “no”, then name the steps by their numbers.",
                doubt("supprime l'étape du paiement", shop(), 2, List.of(6)));
        assertEquals("", doubt("supprime l'étape du paiement", shop(), 2, List.of(7)));
        assertEquals("", doubt("supprime les étapes du panier", shop(), 2, List.of(3, 4, 5)), "panier: the cart");
        assertEquals("Your sentence says after step 7 (Pay), and I read before it: if that is not what you meant, say “no”, then say it with the step numbers.",
                placeDoubt("déplace l'étape de l'inventaire après le paiement", shop(), 2, new ChatCommand.Move(List.of(2), 7, true)));
        assertEquals(List.of("nombre", "nuits", "night", "nights", "nuit"), StepWords.words("nombre de nuits"), "nom is not nombre");
    }

    @Test
    void saysNothingWhenTheStepsHaveTheWordsOrWhenNoStepHasThem() throws Exception {
        assertEquals("", doubt("remove the payment step", shop(), 2, List.of(7)));
        assertEquals("", doubt("move the step that opens the cart before the backpack step", shop(), 2, List.of(4)));
        assertEquals("", doubt("swap the first step with the last one", shop(), 2, List.of(2, 7)), "steps named by their place");
        assertEquals("", doubt("add a check after every step", shop(), 2, List.of(2, 3, 4)));
        assertEquals("", doubt("move the first step after the payment step", shop(), 2, List.of(2)), "a step named by its place");
        assertEquals("", doubt("the last step should click Checkout instead", shop(), 2, List.of(7)));
        assertEquals("", doubt("déplace la deuxième étape après le paiement", shop(), 2, List.of(3)));
        assertEquals("", doubt("supprime l'étape de la livraison", shop(), 2, List.of(6)), "no step has the words");
        assertEquals("", doubt("remove the payment step, step 6", shop(), 2, List.of(6)), "a number the user gave");
        assertEquals("", doubt("rename the payment step: Open the cart", shop(), 2, List.of(7)), "a new name is no step's name");
        assertEquals("", doubt("remove the payment step", shop(), 2, List.of()));
    }

    @Test
    void doubtsAPlaceReadOnTheOtherSideOfTheStepNamed() throws Exception {
        assertEquals("Your sentence says after step 6 (Go to the checkout), and I read before it: if that is not what you meant, "
                + "say “no”, then say it with the step numbers.",
                placeDoubt("insert a step after the checkout step: check the total", shop(), 2, new ChatCommand.Insert(6, true, "check the total")));
        assertEquals("Your sentence says after step 7 (Pay), and I read before it: if that is not what you meant, say “no”, then say it with the step numbers.",
                placeDoubt("move the inventory step after the payment step", shop(), 2, new ChatCommand.Move(List.of(2), 7, true)));
        assertEquals("Your sentence says before step 4 (Open the cart), and I read after it: if that is not what you meant, say “no”, then say it with the step numbers.",
                placeDoubt("add a step before opening the cart: check the total", shop(), 2, new ChatCommand.Insert(4, false, "check the total")));
    }

    @Test
    void saysNothingOfAPlaceReadAsSaidOrOfAStepNamedByNoWordsAlone() throws Exception {
        assertEquals("", placeDoubt("insert a step after the checkout step: check the total", shop(), 2, new ChatCommand.Insert(6, false, "x")));
        assertEquals("", placeDoubt("insert a step after the checkout step: check the total", shop(), 2, new ChatCommand.Insert(7, true, "x")),
                "before the next step is after it");
        assertEquals("", placeDoubt("move the inventory step before the payment step", shop(), 2, new ChatCommand.Move(List.of(2), 7, true)));
        assertEquals("", placeDoubt("move the cart step before the backpack step", shop(), 2, new ChatCommand.Move(List.of(4), 5, false)),
                "two steps have the backpack: none named alone");
        assertEquals("", placeDoubt("after the checkout step, before the payment step, check the total", shop(), 2,
                new ChatCommand.Insert(6, true, "x")), "both said");
        assertEquals("", placeDoubt("remove the payment step", shop(), 2, new ChatCommand.Remove(List.of(7))));
    }

    @Test
    void namesTheStepWithTheUsersOwnWordWhenAnotherSharesOnlyItsStart() throws Exception {
        List<PlanStep> end = List.of(
                step(click("button", "Book", "Book the room"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Booking confirmed\"},\"value\":\"Booking confirmed\",\"caption\":\"Booking confirmed\"}"),
                step(click("link", "My bookings", "Open my bookings"), null),
                step(click("button", "Log out", "Log out"), null));
        assertEquals("Your sentence says after step 6 (Book the room), and I read before it: if that is not what you meant, say “no”, then say it with the step numbers.",
                placeDoubt("move logging out to right after the booking", end, 6, new ChatCommand.Move(List.of(8), 6, true)));
        assertEquals("", placeDoubt("move logging out to right after my bookings", end, 6, new ChatCommand.Move(List.of(8), 7, false)));
    }

    @Test
    void doubtsAnEditOfAnotherStepWhenTheSentenceNamesTheLogin() {
        String doubt = "Your sentence names the login, step 2, and I read other steps: if you meant the login, say “no”: it is not edited here.";
        assertEquals(doubt, StepWords.loginDoubt("déplace la connexion après l'étape 5", 2, java.util.Set.of(7, 5)).english());
        assertEquals(doubt, StepWords.loginDoubt("move the login step to the end", 2, java.util.Set.of(8)).english());
        assertEquals("", StepWords.loginDoubt("move step 7 right after the login", 2, java.util.Set.of(7, 2)).english(), "the login read");
        assertEquals("", StepWords.loginDoubt("remove the step after the login", 2, java.util.Set.of(3)).english(), "a place next to the login");
        assertEquals("", StepWords.loginDoubt("supprime l'étape après la connexion", 2, java.util.Set.of(3)).english());
        assertEquals("", StepWords.loginDoubt("move the log out step first", 2, java.util.Set.of(8)).english(), "logging out is no login");
    }

    @Test
    void doubtsAStepTakenOutOrMovedWhenNoStepHasTheWordsThatNamedIt() throws Exception {
        String doubt = "No step has your words: if that is not the step you meant, say “no”, then name the steps by their numbers.";
        assertEquals(doubt, StepWords.noneHasThem("supprime l'étape des pièces jointes", shop(), new ChatCommand.Remove(List.of(5))).english());
        assertEquals(doubt, StepWords.noneHasThem("swap the coupon and the gift wrap", shop(), new ChatCommand.Swap(4, 5)).english());
        assertEquals("", StepWords.noneHasThem("remove the payment step", shop(), new ChatCommand.Remove(List.of(7))).english());
        assertEquals("", StepWords.noneHasThem("remove step 5", shop(), new ChatCommand.Remove(List.of(5))).english(), "a number");
        assertEquals("", StepWords.noneHasThem("remove the last step", shop(), new ChatCommand.Remove(List.of(7))).english(), "a place");
        assertEquals("", StepWords.noneHasThem("check the coupon after the payment", shop(), new ChatCommand.Expect(7, "the coupon")).english(),
                "a check asked: its words are new");
        assertEquals("", StepWords.noneHasThem("rename the payment step: “Apply the coupon”", shop(), new ChatCommand.Rename(7, "Apply the coupon")).english(),
                "the new name is no step's");
    }

    /** The doubts as the chat says them in English. */
    private static String doubt(String sentence, List<PlanStep> steps, int first, List<Integer> named) {
        return StepWords.doubt(sentence, steps, first, named).english();
    }

    private static String placeDoubt(String sentence, List<PlanStep> steps, int first, ChatCommand read) {
        return StepWords.placeDoubt(sentence, steps, first, read).english();
    }
}
