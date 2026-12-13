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

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;

/** The steps a model read, doubted when one has none of the user's words: the mistakes a trial on real models showed. */
class StepWordsTest {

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
    void doubtsTheNeighbouringStepAndNamesTheOneWithTheUsersWords() throws Exception {
        assertEquals("Step 6 has none of your words, step 7 (Pay) has: if you meant it, say “no”, then name the steps by their numbers.",
                StepWords.doubt("move the payment step first", shop(), 2, List.of(6)));
        assertEquals("Steps 5 and 6 (Check the backpack is in the cart; Go to the checkout) have none of your words.",
                StepWords.doubt("remove the payment step", shop(), 2, List.of(5, 6, 7)), "steps too many are said too");
        assertEquals("Step 6 (Go to the checkout) has none of your words.",
                StepWords.doubt("remove the steps about the cart", shop(), 2, List.of(3, 4, 5, 6)));
        assertEquals("Step 3 has none of your words, step 7 (Pay) has: if you meant it, say “no”, then name the steps by their numbers.",
                StepWords.doubt("répète l'étape « Pay »", shop(), 2, List.of(3)), "accents and quotes do not hide a step's words");
    }

    @Test
    void readsTheWordsTestsUseMostInFrenchAsInEnglish() throws Exception {
        assertEquals("Step 6 has none of your words, step 7 (Pay) has: if you meant it, say “no”, then name the steps by their numbers.",
                StepWords.doubt("supprime l'étape du paiement", shop(), 2, List.of(6)));
        assertEquals("", StepWords.doubt("supprime l'étape du paiement", shop(), 2, List.of(7)));
        assertEquals("", StepWords.doubt("supprime les étapes du panier", shop(), 2, List.of(3, 4, 5)), "panier: the cart");
        assertEquals("Your sentence says after step 7 (Pay), and I read before it: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepWords.placeDoubt("déplace l'étape de l'inventaire après le paiement", shop(), 2, new ChatCommand.Move(List.of(2), 7, true)));
        assertEquals(List.of("nombre", "nuits", "night", "nights", "nuit"), StepWords.words("nombre de nuits"), "nom is not nombre");
    }

    @Test
    void saysNothingWhenTheStepsHaveTheWordsOrWhenNoStepHasThem() throws Exception {
        assertEquals("", StepWords.doubt("remove the payment step", shop(), 2, List.of(7)));
        assertEquals("", StepWords.doubt("move the step that opens the cart before the backpack step", shop(), 2, List.of(4)));
        assertEquals("", StepWords.doubt("swap the first step with the last one", shop(), 2, List.of(2, 7)), "steps named by their place");
        assertEquals("", StepWords.doubt("add a check after every step", shop(), 2, List.of(2, 3, 4)));
        assertEquals("", StepWords.doubt("move the first step after the payment step", shop(), 2, List.of(2)), "a step named by its place");
        assertEquals("", StepWords.doubt("the last step should click Checkout instead", shop(), 2, List.of(7)));
        assertEquals("", StepWords.doubt("déplace la deuxième étape après le paiement", shop(), 2, List.of(3)));
        assertEquals("", StepWords.doubt("supprime l'étape de la livraison", shop(), 2, List.of(6)), "no step has the words");
        assertEquals("", StepWords.doubt("remove the payment step, step 6", shop(), 2, List.of(6)), "a number the user gave");
        assertEquals("", StepWords.doubt("rename the payment step: Open the cart", shop(), 2, List.of(7)), "a new name is no step's name");
        assertEquals("", StepWords.doubt("remove the payment step", shop(), 2, List.of()));
    }

    @Test
    void doubtsAPlaceReadOnTheOtherSideOfTheStepNamed() throws Exception {
        assertEquals("Your sentence says after step 6 (Go to the checkout), and I read before it: if that is not what you meant, "
                + "say “no”, then say it with the step numbers.",
                StepWords.placeDoubt("insert a step after the checkout step: check the total", shop(), 2, new ChatCommand.Insert(6, true, "check the total")));
        assertEquals("Your sentence says after step 7 (Pay), and I read before it: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepWords.placeDoubt("move the inventory step after the payment step", shop(), 2, new ChatCommand.Move(List.of(2), 7, true)));
        assertEquals("Your sentence says before step 4 (Open the cart), and I read after it: if that is not what you meant, say “no”, then say it with the step numbers.",
                StepWords.placeDoubt("add a step before opening the cart: check the total", shop(), 2, new ChatCommand.Insert(4, false, "check the total")));
    }

    @Test
    void saysNothingOfAPlaceReadAsSaidOrOfAStepNamedByNoWordsAlone() throws Exception {
        assertEquals("", StepWords.placeDoubt("insert a step after the checkout step: check the total", shop(), 2, new ChatCommand.Insert(6, false, "x")));
        assertEquals("", StepWords.placeDoubt("insert a step after the checkout step: check the total", shop(), 2, new ChatCommand.Insert(7, true, "x")),
                "before the next step is after it");
        assertEquals("", StepWords.placeDoubt("move the inventory step before the payment step", shop(), 2, new ChatCommand.Move(List.of(2), 7, true)));
        assertEquals("", StepWords.placeDoubt("move the cart step before the backpack step", shop(), 2, new ChatCommand.Move(List.of(4), 5, false)),
                "two steps have the backpack: none named alone");
        assertEquals("", StepWords.placeDoubt("after the checkout step, before the payment step, check the total", shop(), 2,
                new ChatCommand.Insert(6, true, "x")), "both said");
        assertEquals("", StepWords.placeDoubt("remove the payment step", shop(), 2, new ChatCommand.Remove(List.of(7))));
    }

    @Test
    void namesByItsNumberAStepItsWordsNameAlone() throws Exception {
        assertEquals("remove step 7", StepWords.numbered("remove the payment step", shop(), 2));
        assertEquals(java.util.Optional.of(new ChatCommand.Remove(List.of(7))), StepWords.readNumbered("remove step 7"), "a form the chat reads");
        assertEquals("move step 4 before step 6", StepWords.numbered("move the step that opens the cart before the checkout step", shop(), 2));
        assertEquals(java.util.Optional.of(new ChatCommand.Move(List.of(4), 6, true)), StepWords.readNumbered("move step 4 before step 6"));
        assertEquals("rename step 7: Open the cart", StepWords.numbered("rename the payment step: Open the cart", shop(), 2), "a new name kept");
        assertEquals("supprime l'étape 7", StepWords.numbered("supprime l'étape du paiement", shop(), 2));
        assertEquals("Supprime l’étape 7", StepWords.numbered("Supprime l’étape du paiement", shop(), 2).replace("l'étape", "l’étape"));
        assertEquals("step 6 should click Continue instead", StepWords.numbered("the checkout step should click Continue instead", shop(), 2));
    }

    @Test
    void numbersNoStepThatWordsNameWithOthersOrByItsPlace() throws Exception {
        assertEquals("", StepWords.numbered("move the backpack step first", shop(), 2), "two steps have the backpack");
        assertEquals("", StepWords.numbered("remove the last step", shop(), 2));
        assertEquals("", StepWords.numbered("remove the delivery step", shop(), 2), "no step has the words");
        assertEquals("", StepWords.numbered("remove step 7", shop(), 2));
        assertEquals(java.util.Optional.empty(), StepWords.readNumbered(""));
        assertEquals(java.util.Optional.empty(), StepWords.readNumbered("show the steps"), "not a change of the steps");
    }

    @Test
    void numbersTheStepAPlaceNamesWithoutTheWordStep() throws Exception {
        assertEquals("move step 2 after step 7", StepWords.numbered("move the inventory step after the payment", shop(), 2));
        assertEquals("add a step before step 7: check the total", StepWords.numbered("add a step before paying: check the total", shop(), 2));
        assertEquals("déplace l'étape 2 après l'étape 7", StepWords.numbered("déplace l'étape de l'inventaire après le paiement", shop(), 2));
        assertEquals("", StepWords.numbered("add a check after every step", shop(), 2));
        assertEquals("", StepWords.numbered("insert a step after step 3: open the cart", shop(), 2));
    }

    @Test
    void readsACheckNoLongerWantedAsTheChatsFormForDroppingIt() throws Exception {
        assertEquals("drop the check of step 7", StepWords.numbered("no need to check the order anymore", shop(), 2), "the check's own words");
        assertEquals(java.util.Optional.of(new ChatCommand.DropCheck(List.of(7))), StepWords.readNumbered("drop the check of step 7"));
        assertEquals("drop the check of step 7", StepWords.numbered("ne vérifie plus la commande", shop(), 2));
        assertEquals("drop the check of step 7", StepWords.numbered("Don’t check the payment.", shop(), 2));
        assertEquals("", StepWords.numbered("ne vérifie plus le panier", shop(), 2), "three steps have the cart");
    }

    @Test
    void tellsASentenceNumberedInPart() throws Exception {
        assertEquals(new StepWords.Numbering("move step 4 before the backpack step", true),
                StepWords.numbering("move the step that opens the cart before the backpack step", shop(), 2), "two steps have the backpack");
        assertEquals(new StepWords.Numbering("move step 4 before step 6", false),
                StepWords.numbering("move the step that opens the cart before the checkout step", shop(), 2));
        assertEquals(new StepWords.Numbering("move the first step after step 7", false),
                StepWords.numbering("move the first step after the payment step", shop(), 2), "a step named by its place is no name left");
    }

    @Test
    void numbersEveryStepThatHasTheWordsOfStepsNamedTogether() throws Exception {
        assertEquals("remove steps 3 to 5", StepWords.numbered("remove the steps about the cart", shop(), 2));
        assertEquals("supprime les étapes 3, 4 et 5", StepWords.numbered("supprime les étapes du panier", shop(), 2));
        assertEquals(java.util.Optional.of(new ChatCommand.Remove(List.of(3, 4, 5))), StepWords.readNumbered("supprime les étapes 3, 4 et 5"));
        assertEquals("remove steps 6 and 7", StepWords.numbered("remove the steps about the checkout and the payment", shop(), 2));
        assertEquals("move steps 3 to 5 after step 6", StepWords.numbered("move the steps about the cart after the checkout step", shop(), 2));
        assertEquals("duplicate steps 3 to 5", StepWords.numbered("duplicate the cart steps", shop(), 2));
    }

    @Test
    void numbersNoStepsNamedTogetherWhenANameFindsNone() throws Exception {
        assertEquals(new StepWords.Numbering("", false), StepWords.numbering("remove the steps about the delivery and the payment", shop(), 2),
                "the delivery finds no step: no reading of the sentence");
        assertEquals("", StepWords.numbered("remove the last two steps", shop(), 2));
        assertEquals("", StepWords.numbered("remove the two steps", shop(), 2));
        assertEquals("", StepWords.numbered("remove the steps after step 5", shop(), 2));
    }
}
