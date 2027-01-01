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
    void doubtsACheckOfAStepReadWhenTheSentenceAddsOneAfterIt() throws Exception {
        assertEquals("Your sentence adds a check after step 6 (Go to the checkout), a step of its own, and I read a check of step 6 itself: "
                + "if that is not what you meant, say “no”, then say it as “after step 6: check …”.",
                placeDoubt("add a check right after the checkout: the total shows", shop(), 2, new ChatCommand.Expect(6, "the total shows")));
        assertEquals("", placeDoubt("the checkout should check after paying: the total shows", shop(), 2, new ChatCommand.Expect(6, "the total shows")),
                "nothing added: a check of the step");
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
    void namesAStepByTheIngFormOfAVerbThatDropsItsE() throws Exception {
        List<PlanStep> steps = List.of(step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Payee\"},\"value\":\"Flat 4B rent\","
                + "\"caption\":\"Choose the payee Flat 4B rent\"}", null), step(click("button", "Continue", "Continue to the summary"), null));
        assertEquals(true, StepWords.namesAStep("choosing the payee", steps, 2));
        assertEquals(true, StepWords.namesAStep("continuing to the summary", steps, 2));
        // a stem too short to stand for a verb: "using" is never "use"
        assertEquals(false, StepWords.shares(List.of("using"), List.of("use")));
        assertEquals(false, StepWords.namesAStep("choosing the date", steps, 2));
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
        assertEquals("", StepWords.noneHasThem("remove all steps from the test, please", shop(), new ChatCommand.Remove(List.of(3, 4, 5, 6, 7))).english(),
                "every step: no step's words to have");
        assertEquals("", StepWords.noneHasThem("supprime toutes les étapes", shop(), new ChatCommand.Remove(List.of(3, 4, 5, 6, 7))).english());
        assertEquals("", StepWords.noneHasThem("check the coupon after the payment", shop(), new ChatCommand.Expect(7, "the coupon")).english(),
                "a check asked: its words are new");
        assertEquals("", StepWords.noneHasThem("rename the payment step: “Apply the coupon”", shop(), new ChatCommand.Rename(7, "Apply the coupon")).english(),
                "the new name is no step's");
    }

    /** A train booking's steps 3 to 9, as the round 6 set has them. */
    private static List<PlanStep> trains() throws Exception {
        return List.of(
                step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"From\"},\"value\":\"Lyon Part-Dieu\","
                        + "\"caption\":\"Type the departure station Lyon Part-Dieu\"}", null),
                step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"To\"},\"value\":\"Paris Gare de Lyon\","
                        + "\"caption\":\"Type the arrival station Paris Gare de Lyon\"}", null),
                step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Date\"},\"value\":\"12 March\","
                        + "\"caption\":\"Choose the date 12 March\"}", null),
                step(click("button", "Search", "Search the trains"), null),
                step(click("button", "08:04", "Choose the 08:04 train"), null),
                step(click("button", "Pay", "Pay with the saved card"), null),
                step(click("button", "Log out", "Log out"), null));
    }

    @Test
    void doubtsAStepWithFewerOfTheWordsThanAnother() throws Exception {
        assertEquals("Step 6 has fewer of your words than step 7 (Choose the 08:04 train): if you meant it, say “no”, then name the steps by their numbers.",
                doubt("get rid of the step where I pick the train", trains(), 3, List.of(6)));
        assertEquals("", doubt("get rid of the step where I pick the train", trains(), 3, List.of(7)));
        assertEquals("", doubt("remove the train search", trains(), 3, List.of(6)), "as many words: no doubt");
    }

    /** A recipe's steps 5 to 8, as the round 7 set has them. */
    private static List<PlanStep> recipeList() throws Exception {
        return List.of(
                step(click("button", "Add to list", "Add the ingredients to the shopping list"), null),
                step(click("link", "Shopping list", "Open the shopping list"), null),
                step("{\"action\":\"tick\",\"target\":{\"by\":\"role\",\"role\":\"checkbox\",\"name\":\"Tomatoes\"},\"caption\":\"Tick Tomatoes on the list\"}", null),
                step(click("button", "Clear the list", "Clear the list"), null));
    }

    @Test
    void doubtsSeveralStepsReadWhenTheWordsNameOneMoreThanTheOthers() throws Exception {
        assertEquals("Your words name step 8 (Clear the list) more than the others I read, steps 6 and 7: if you meant only step 8, say “no”, then name the steps by their numbers.",
                doubt("make clearing the list the very first thing the test does", recipeList(), 5, List.of(6, 7, 8)));
        assertEquals("Steps 6 and 7 have fewer of your words than step 8 (Clear the list): if you meant it, say “no”, then name the steps by their numbers.",
                doubt("make clearing the list the very first thing the test does", recipeList(), 5, List.of(6, 7)));
        assertEquals("", doubt("remove everything to do with the list", recipeList(), 5, List.of(5, 6, 7, 8)), "several asked for");
        assertEquals("", doubt("move the list steps to the end", recipeList(), 5, List.of(6, 7)), "steps");
        assertEquals("", doubt("make clearing the list the very first thing the test does", recipeList(), 5, List.of(8)));
    }

    @Test
    void readsLoggingInAndOutAsTwoThingsAndATimeAsAWord() throws Exception {
        assertEquals(-1, StepWords.namedBest("the step that logs in", trains()), "the login is not step 9, Log out");
        assertEquals(6, StepWords.namedBest("the logging out", trains()));
        assertEquals(4, StepWords.namedBest("the 08:04", trains()));
        assertEquals(1, StepWords.namedBest("la gare d'arrivée", trains()));
        assertEquals(4, StepWords.namedBest("le choix du train", trains()));
    }

    @Test
    void doubtsAPlaceNextToAnotherStepThanTheOneNamed() throws Exception {
        assertEquals("Your sentence says before step 3 (Type the departure station Lyon Part-Dieu), and I read a place next to step 4: if that is not what "
                + "you meant, say “no”, then say it with the step numbers.",
                placeDoubt("mets la date avant la gare de départ", trains(), 3, new ChatCommand.Move(List.of(5), 4, true)));
        assertEquals("", placeDoubt("mets la date avant la gare de départ", trains(), 3, new ChatCommand.Move(List.of(5), 3, true)));
        assertEquals("", placeDoubt("put the date after the departure", trains(), 3, new ChatCommand.Move(List.of(5), 4, true)), "before 4 is after 3");
    }

    @Test
    void doubtsAReadingThatLeavesOutAStepNamedBesideAnother() throws Exception {
        assertEquals("Your sentence names step 4, which I did not read: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepNumbering.leftOutByWords("le départ et l'arrivée doivent chacun vérifier que leur champ n'est pas vide", trains(), 3, List.of(3)).english());
        assertEquals("", StepNumbering.leftOutByWords("swap the date and the arrival", trains(), 3, List.of(4, 5)).english());
        assertEquals("", StepNumbering.leftOutByWords("remove the date", trains(), 3, List.of(5)).english());
        // "the tickets" fits two steps: "the seats" still says step 6 was meant
        List<PlanStep> tickets = List.of(step(click("button", "2", "Choose 2 tickets"), null), step(click("button", "Balcony", "Choose the Balcony seats"), null),
                step(click("button", "Add to basket", "Add the tickets to the basket"), null));
        assertEquals("Your sentence names step 6, which I did not read: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepNumbering.leftOutByWords("switch the order of the tickets and seats steps", tickets, 5, List.of(5, 7)).english());
    }

    /** The doubts as the chat says them in English. */
    private static String doubt(String sentence, List<PlanStep> steps, int first, List<Integer> named) {
        return StepWords.doubt(sentence, steps, first, named).english();
    }

    private static String placeDoubt(String sentence, List<PlanStep> steps, int first, ChatCommand read) {
        return StepWords.placeDoubt(sentence, steps, first, read).english();
    }
}
