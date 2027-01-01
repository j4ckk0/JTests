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

import java.net.URI;
import java.util.List;
import java.util.Set;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;

/** A sentence's steps named by their words named by their numbers, as the trial on real models asked for. */
class StepNumberingTest {

    private static final URI ORIGIN = URI.create("https://shop.example");

    private static PlanStep step(String action, String check) throws Exception {
        return new PlanStep(((NextStep.Proposed) StepParser.parse(action, ORIGIN)).step(),
                check == null ? null : ((NextStep.Proposed) StepParser.parse(check, ORIGIN)).step());
    }

    private static String click(String role, String name, String caption) {
        return "{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"" + role + "\",\"name\":\"" + name + "\"},\"caption\":\"" + caption + "\"}";
    }

    /** A shop's steps 2 to 7. */
    private static List<PlanStep> shop() throws Exception {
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
    void namesByItsNumberAStepItsWordsNameAlone() throws Exception {
        assertEquals("remove step 7", StepNumbering.numbered("remove the payment step", shop(), 2));
        assertEquals(java.util.Optional.of(new ChatCommand.Remove(List.of(7))), StepNumbering.readNumbered("remove step 7"), "a form the chat reads");
        assertEquals("move step 4 before step 6", StepNumbering.numbered("move the step that opens the cart before the checkout step", shop(), 2));
        assertEquals(java.util.Optional.of(new ChatCommand.Move(List.of(4), 6, true)), StepNumbering.readNumbered("move step 4 before step 6"));
        assertEquals("rename step 7: Open the cart", StepNumbering.numbered("rename the payment step: Open the cart", shop(), 2), "a new name kept");
        assertEquals("supprime l'étape 7", StepNumbering.numbered("supprime l'étape du paiement", shop(), 2));
        assertEquals("Supprime l’étape 7", StepNumbering.numbered("Supprime l’étape du paiement", shop(), 2).replace("l'étape", "l’étape"));
        assertEquals("step 6 should click Continue instead", StepNumbering.numbered("the checkout step should click Continue instead", shop(), 2));
        // what the sentence says of the step is never taken as its name: the model would be told the number alone
        assertEquals("l'étape 7 doit plutôt cliquer sur Reserve", StepNumbering.numbered("l'étape du paiement doit plutôt cliquer sur Reserve", shop(), 2));
        assertEquals("l'étape 7 devrait vérifier « Merci »", StepNumbering.numbered("l'étape du paiement devrait vérifier « Merci »", shop(), 2));
        assertEquals("step 7 should press Reserve instead", StepNumbering.numbered("the step that pays should press Reserve instead", shop(), 2));
    }

    @Test
    void namesTheStepOnceNamesAndKeepsWhatIsAddedToAStep() throws Exception {
        assertEquals("after step 6, add: click Finish", StepNumbering.numbered("once the checkout is open, add: click Finish", shop(), 2));
        assertEquals(java.util.Optional.of(new ChatCommand.Insert(6, false, "add: click Finish")), StepNumbering.readNumbered("after step 6, add: click Finish"));
        assertEquals("après l'étape 7, ajoute un clic sur OK", StepNumbering.numbered("une fois le paiement fait, ajoute un clic sur OK", shop(), 2));
        assertEquals("ajoute à l'étape 7 une vérif que le total est affiché",
                StepNumbering.numbered("ajoute à l'étape du paiement une vérif que le total est affiché", shop(), 2), "the check to add kept");
        assertEquals("", StepNumbering.numbered("once more, open the cart", shop(), 2), "once more names no step");
        assertEquals("j'aimerais que l'étape 7 confirme que le total est affiché",
                StepNumbering.numbered("j'aimerais que l'étape du paiement confirme que le total est affiché", shop(), 2), "what the step is asked kept");
        assertEquals("move step 4 before step 6", StepNumbering.numbered("move the step that opens the cart before the checkout step", shop(), 2),
                "a name of several words kept whole when its first word alone names another step");
        assertEquals("supprime l'étape 7", StepNumbering.numbered("supprime l'étape du paiement par carte bancaire", shop(), 2).replaceAll(" par.*", ""),
                "no clause after it: the name as before");
    }

    @Test
    void namesTheLoginByItsFixedNumberNeverTheLogOut() throws Exception {
        List<PlanStep> withLogOut = List.of(step(click("link", "Inbox", "Open the inbox"), null), step(click("button", "Log out", "Log out"), null));
        assertEquals("move step 2 to the very beginning", StepNumbering.numbered("move the login step to the very beginning", withLogOut, 3));
        assertEquals("supprime l'étape 2", StepNumbering.numbered("supprime l'étape de connexion", withLogOut, 3));
        assertEquals("move step 4 after step 2", StepNumbering.numbered("move the log out step after the login", withLogOut, 3));
        assertEquals("", StepNumbering.numbered("remove the login step", shop(), 2), "no login: no step 2 to name");
    }

    @Test
    void namesTheLoginTakenAloneAndTheSitesOpeningByWhatTheyDo() throws Exception {
        List<PlanStep> withLogOut = List.of(step(click("link", "Inbox", "Open the inbox"), null), step(click("button", "Log out", "Log out"), null));
        assertEquals("remove step 2", StepNumbering.numbered("remove the login", withLogOut, 3));
        assertEquals("supprime l'étape 2", StepNumbering.numbered("supprime la connexion", withLogOut, 3));
        assertEquals("", StepNumbering.numbered("remove the logout", withLogOut, 3), "the log out is no login");
        assertEquals("", StepNumbering.numbered("remove the login", shop(), 2), "no login: no step 2 to name");
        assertEquals("step 1 should go to /events instead", StepNumbering.numbered("the step that opens the site should go to /events instead", shop(), 2));
        assertEquals("l'étape 1 doit aller sur /evenements", StepNumbering.numbered("l'ouverture du site doit aller sur /evenements", shop(), 2));
        assertEquals("", StepNumbering.numbered("check the opening hours", shop(), 2), "an opening that is no step");
    }

    @Test
    void endsAStepsNameWhereTheSentenceSaysItAgain() throws Exception {
        List<PlanStep> seats = List.of(step(click("button", "Balcony", "Choose the Balcony seats"), null), step(click("button", "Log out", "Log out"), null));
        assertEquals("fais l'étape 3 deux fois", StepNumbering.numbered("fais l'étape des places deux fois", seats, 3));
        assertEquals("do step 3 again", StepNumbering.numbered("do the step that chooses the seats again", seats, 3));
        assertEquals("joue l'étape 3 de nouveau", StepNumbering.numbered("joue l'étape des sièges de nouveau", seats, 3));
    }

    @Test
    void numbersNoStepThatWordsNameWithOthersOrByItsPlace() throws Exception {
        assertEquals("", StepNumbering.numbered("move the backpack step first", shop(), 2), "two steps have the backpack");
        assertEquals("", StepNumbering.numbered("remove the last step", shop(), 2));
        assertEquals("", StepNumbering.numbered("remove the delivery step", shop(), 2), "no step has the words");
        assertEquals("", StepNumbering.numbered("remove step 7", shop(), 2));
        assertEquals(java.util.Optional.empty(), StepNumbering.readNumbered(""));
        assertEquals(java.util.Optional.empty(), StepNumbering.readNumbered("show the steps"), "not a change of the steps");
    }

    @Test
    void numbersTheStepAPlaceNamesWithoutTheWordStep() throws Exception {
        assertEquals("move step 2 after step 7", StepNumbering.numbered("move the inventory step after the payment", shop(), 2));
        assertEquals("add a step before step 7: check the total", StepNumbering.numbered("add a step before paying: check the total", shop(), 2));
        assertEquals("déplace l'étape 2 après l'étape 7", StepNumbering.numbered("déplace l'étape de l'inventaire après le paiement", shop(), 2));
        assertEquals("", StepNumbering.numbered("add a check after every step", shop(), 2));
        assertEquals("", StepNumbering.numbered("insert a step after step 3: open the cart", shop(), 2));
    }

    @Test
    void readsACheckNoLongerWantedAsTheChatsFormForDroppingIt() throws Exception {
        assertEquals("drop the check of step 7", StepNumbering.numbered("no need to check the order anymore", shop(), 2), "the check's own words");
        assertEquals(java.util.Optional.of(new ChatCommand.DropCheck(List.of(7))), StepNumbering.readNumbered("drop the check of step 7"));
        assertEquals("drop the check of step 7", StepNumbering.numbered("ne vérifie plus la commande", shop(), 2));
        assertEquals("drop the check of step 7", StepNumbering.numbered("Don’t check the payment.", shop(), 2));
        assertEquals("", StepNumbering.numbered("ne vérifie plus le panier", shop(), 2), "three steps have the cart");
    }

    @Test
    void tellsASentenceNumberedInPart() throws Exception {
        assertEquals(new StepNumbering.Numbering("move step 4 before the backpack step", true),
                StepNumbering.numbering("move the step that opens the cart before the backpack step", shop(), 2), "two steps have the backpack");
        assertEquals(new StepNumbering.Numbering("move step 4 before step 6", false),
                StepNumbering.numbering("move the step that opens the cart before the checkout step", shop(), 2));
        assertEquals(new StepNumbering.Numbering("move the first step after step 7", false),
                StepNumbering.numbering("move the first step after the payment step", shop(), 2), "a step named by its place is no name left");
    }

    @Test
    void numbersEveryStepThatHasTheWordsOfStepsNamedTogether() throws Exception {
        assertEquals("remove steps 3 to 5", StepNumbering.numbered("remove the steps about the cart", shop(), 2));
        assertEquals("supprime les étapes 3, 4 et 5", StepNumbering.numbered("supprime les étapes du panier", shop(), 2));
        assertEquals(java.util.Optional.of(new ChatCommand.Remove(List.of(3, 4, 5))), StepNumbering.readNumbered("supprime les étapes 3, 4 et 5"));
        assertEquals("remove steps 6 and 7", StepNumbering.numbered("remove the steps about the checkout and the payment", shop(), 2));
        assertEquals("move steps 3 to 5 after step 6", StepNumbering.numbered("move the steps about the cart after the checkout step", shop(), 2));
        assertEquals("duplicate steps 3 to 5", StepNumbering.numbered("duplicate the cart steps", shop(), 2));
        assertEquals("remove steps 6 and 7", StepNumbering.numbered("remove the checkout and payment steps", shop(), 2),
                "names joined by and, as the bank set's \"remove the template and reference steps\"");
    }

    @Test
    void numbersNoStepsNamedTogetherWhenANameFindsNone() throws Exception {
        assertEquals(new StepNumbering.Numbering("", false), StepNumbering.numbering("remove the steps about the delivery and the payment", shop(), 2),
                "the delivery finds no step: no reading of the sentence");
        assertEquals("remove steps 6 and 7", StepNumbering.numbered("remove the last two steps", shop(), 2), "named from the end: numbered");
        assertEquals("", StepNumbering.numbered("remove the two steps", shop(), 2));
        assertEquals("", StepNumbering.numbered("remove the steps after step 5", shop(), 2));
    }

    @Test
    void doubtsAnEditThatLeavesOutAStepTheSentenceNumbers() {
        assertEquals("Your sentence names step 1, which I did not read: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepNumbering.leftOut("alors l'étape 1 à la fin", Set.of(7)).english());
        assertFalse(StepNumbering.leftOut("swap the second step with the last one", Set.of(4, 7)).isEmpty(), "a step by its place");
        assertFalse(StepNumbering.leftOut("déplace la troisième étape à la fin", Set.of(7)).isEmpty());
        assertFalse(StepNumbering.leftOut("move step three to the end", Set.of(7)).isEmpty(), "a number in words");
    }

    @Test
    void doesNotDoubtAnEditThatReadsTheStepsNamed() {
        assertTrue(StepNumbering.leftOut("swap step three and step 5", Set.of(3, 5)).isEmpty());
        assertTrue(StepNumbering.leftOut("remove steps 3 to 5", Set.of(3, 4, 5)).isEmpty());
        assertTrue(StepNumbering.leftOut("supprime l'étape 3", Set.of(3)).isEmpty());
        assertTrue(StepNumbering.leftOut("change step 4: add 2 items as in step 6", Set.of(4)).isEmpty(), "after a colon, new words");
        assertTrue(StepNumbering.leftOut("check that the cart shows 2 items", Set.of(4)).isEmpty(), "a number, but no step's");
        assertTrue(StepNumbering.leftOut("move the payment step first", Set.of(7)).isEmpty(), "no number at all");
        assertTrue(StepNumbering.leftOut("remove step 3", Set.of()).isEmpty(), "an edit that reads no step");
    }

    @Test
    void doubtsAReadingThatLeavesOutTheFirstStepTheSentenceSays() {
        assertEquals("Your sentence names step 1, which I did not read: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepNumbering.leftOut("enlève la première étape", java.util.List.of(3)).english());
        assertEquals("Your sentence names step 1, which I did not read: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepNumbering.leftOut("swap the first step with the last one", java.util.List.of(3, 8)).english());
        assertEquals("", StepNumbering.leftOut("swap the first step with the last one", java.util.List.of(1, 8)).english());
        assertEquals("", StepNumbering.leftOut("first of all, remove step 4", java.util.List.of(4)).english());
        assertEquals("", StepNumbering.leftOut("insert a step that goes back to the first step after step 5", java.util.List.of(5, 6)).english(),
                "a page's step, gone to");
    }

    @Test
    void doubtsTheFirstAndTheLastStepsReadWithoutStepOne() {
        assertEquals("Your sentence names step 1, which I did not read: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepNumbering.leftOut("switch the first and the last steps", List.of(2, 8)).english());
        assertEquals("Your sentence names step 1, which I did not read: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepNumbering.leftOut("échange la première et la dernière étape", List.of(2, 8)).english());
    }

    @Test
    void numbersTheStepsNamedFromTheEnd() throws Exception {
        List<PlanStep> shop = StepWordsTest.shop();
        assertEquals("lose steps 6 and 7", StepNumbering.numbering("lose the last two steps", shop, 2).text());
        assertEquals("exchange steps 6 and 7", StepNumbering.numbering("exchange the last two", shop, 2).text());
        assertEquals("supprime l'étape 6", StepNumbering.numbering("supprime l'avant-dernière étape", shop, 2).text());
        assertEquals("échange les étapes 6 et 7", StepNumbering.numbering("échange les deux dernières étapes", shop, 2).text());
        assertEquals("remove step 6", StepNumbering.numbering("remove the one before last", shop, 2).text());
        assertEquals("", StepNumbering.numbering("insert a step before the last step: check the total", shop, 2).text(), "somewhere to put one");
        assertEquals("", StepNumbering.numbering("add the last two items to the cart", shop, 2).text(), "a page's items");
    }

    @Test
    void doubtsAReadingOfOtherStepsThanThoseNamedFromTheEnd() {
        String doubt = "Your sentence says “the last two”, steps 6 and 7 here, and my reading is not those: if that is not what you meant, say “no”, "
                + "then say it with the step numbers.";
        assertEquals(doubt, StepNumbering.fromTheEnd("lose the last two steps", 6, 2, new ChatCommand.Remove(List.of(5, 6, 7)), Set.of(5, 6, 7)).english());
        assertEquals("", StepNumbering.fromTheEnd("lose the last two steps", 6, 2, new ChatCommand.Remove(List.of(6, 7)), Set.of(6, 7)).english());
        assertFalse(StepNumbering.fromTheEnd("échange les deux dernières étapes", 6, 2, new ChatCommand.Swap(5, 6), Set.of(5, 6)).isEmpty());
        assertEquals("", StepNumbering.fromTheEnd("move the one before last to the start", 6, 2, new ChatCommand.MoveToEdge(List.of(6), true), Set.of(6)).english());
        assertEquals("", StepNumbering.fromTheEnd("move step 3 after the last two steps", 6, 2, new ChatCommand.Move(List.of(3), 7, false), Set.of(3, 6, 7)).english(),
                "a move at least of them");
    }
}
