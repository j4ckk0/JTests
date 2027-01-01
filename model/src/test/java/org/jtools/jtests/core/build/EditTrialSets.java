package org.jtools.jtests.core.build;

/*-
 * #%L
 * JTests model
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

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.prompt.EditPrompt;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;

/**
 * The trial's six tests and their sentences, each with what a person means by it ({@link EditTrialTest}). A set
 * is never tuned on without saying so: a new one, written before any change made from it, is what measures fairly.
 */
final class EditTrialSets {

    /** A test's steps, as the model is told them too, its first and last numbers, and its sentences. */
    record Trial(List<PlanStep> planSteps, int first, int last, List<Case> cases) {
        String steps() {
            return EditPrompt.steps(first, planSteps);
        }
    }

    /**
     * A sentence and what a person means by it, as the chat's commands say themselves: an answer ending with * is a
     * prefix — the words of a request vary —; "Build" is steps to add, which the model is right not to be asked; "none"
     * is the model's answer that no edit does it.
     */
    record Case(String sentence, List<String> right) {
        boolean accepts(String got) {
            return right.stream().anyMatch(each -> each.endsWith("*") ? got.startsWith(each.substring(0, each.length() - 1)) : each.equals(got));
        }
    }

    private EditTrialSets() {
    }

    static List<String> names() {
        return List.of("shop", "library", "booking", "mail", "support", "bank");
    }

    static Trial named(String name) throws Exception {
        return switch (name) {
            case "shop" -> shop();
            case "library" -> library();
            case "booking" -> booking();
            case "mail" -> mail();
            case "support" -> support();
            case "bank" -> bank();
            default -> throw new IllegalArgumentException("No trial set " + name + ": " + names());
        };
    }

    private static PlanStep step(String action, String check) throws Exception {
        URI origin = URI.create("https://shop.example");
        BrowserStep done = ((NextStep.Proposed) StepParser.parse(action, origin)).step();
        return new PlanStep(done, check == null ? null : ((NextStep.Proposed) StepParser.parse(check, origin)).step());
    }

    private static String click(String role, String name, String caption) {
        return "{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"" + role + "\",\"name\":\"" + name + "\"},\"caption\":\"" + caption + "\"}";
    }

    private static String text(String text, String caption) {
        return "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"" + text + "\"},\"caption\":\"" + caption + "\"}";
    }

    /** A shop, no login: the sentences {@code EditPrompt} was tuned on, its steps 2 to 7. */
    private static Trial shop() throws Exception {
        List<PlanStep> steps = List.of(
                step(click("link", "Inventory", "Open the inventory"), null),
                step(click("button", "Add to cart", "Add the backpack to the cart"), text("1", "The cart shows 1")),
                step(click("link", "Cart", "Open the cart"), text("Your Cart", "The cart page is shown")),
                step("{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Blue Backpack\"},\"value\":\"Blue Backpack\",\"caption\":\"Check the backpack is in the cart\"}", null),
                step(click("button", "Checkout", "Go to the checkout"), null),
                step(click("button", "Finish", "Pay"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Thank you\"},\"value\":\"Thank you for your order\",\"caption\":\"Thank you for your order\"}"));
        return new Trial(steps, 2, 7, List.of(
                new Case("remove the step that opens the cart", List.of("Remove[numbers=[4]]")),
                new Case("remove the payment step", List.of("Remove[numbers=[7]]")),
                new Case("remove the steps about the checkout and the payment", List.of("Remove[numbers=[6, 7]]")),
                new Case("remove the steps about the cart", List.of("Remove[numbers=[4, 5]]", "Remove[numbers=[3, 4, 5]]", "Remove[numbers=[3, 4]]")),
                new Case("swap the first step with the last one", List.of("Swap[first=2, second=7]")),
                new Case("move the payment step first", List.of("MoveToEdge[numbers=[7], start=true]", "Move[numbers=[7], target=2, before=true]")),
                new Case("move the step that opens the cart before the backpack step", List.of("Move[numbers=[4], target=3, before=true]")),
                new Case("move the steps about the cart after the checkout step", List.of("Move[numbers=[4, 5], target=6, before=false]",
                        "Move[numbers=[3, 4, 5], target=6, before=false]")),
                new Case("rename the payment step: Finish the order", List.of("Rename[number=7, caption=Finish the order]")),
                new Case("rename the last step: Done", List.of("Rename[number=7, caption=Done]")),
                new Case("change the checkout step: click the Continue button instead", List.of("Change[number=6, *")),
                new Case("drop the check of the step that opens the cart", List.of("DropCheck[numbers=[4]]")),
                new Case("remove the check of the backpack step", List.of("DropCheck[numbers=[3]]")),
                new Case("insert a step before the checkout step: check the total", List.of("Insert[number=6, before=true, *")),
                new Case("supprime les étapes du panier", List.of("Remove[numbers=[4, 5]]", "Remove[numbers=[3, 4, 5]]", "Remove[numbers=[3, 4]]")),
                new Case("supprime l'étape du paiement", List.of("Remove[numbers=[7]]")),
                new Case("échange la première étape et la dernière", List.of("Swap[first=2, second=7]")),
                new Case("déplace l'étape du paiement au début", List.of("MoveToEdge[numbers=[7], start=true]", "Move[numbers=[7], target=2, before=true]")),
                new Case("renomme la dernière étape : Terminé", List.of("Rename[number=7, caption=Terminé]")),
                new Case("add a check after every step", List.of("Several[edits=[Expect*")),
                new Case("repeat the payment step", List.of("Duplicate[numbers=[7]]")),
                new Case("duplicate the steps about the checkout and the payment", List.of("Duplicate[numbers=[6, 7]]")),
                new Case("remove the duplicate steps", List.of("none"))));
    }

    /** A library, its login step 2, its own steps from 3: sentences written for a first trial, then read by the chat's own patterns. */
    private static Trial library() throws Exception {
        List<PlanStep> steps = List.of(
                step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"searchbox\",\"name\":\"Search\"},\"value\":\"Dune\",\"caption\":\"Search for Dune\"}", null),
                step(click("link", "Dune", "Open the first result"), text("Frank Herbert", "The book page is shown")),
                step(click("button", "Borrow", "Borrow the book"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Borrowed until\"},\"value\":\"Borrowed until\",\"caption\":\"The loan is confirmed\"}"),
                step(click("link", "My loans", "Open my loans"), null),
                step("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Return date\"},\"value\":\"2027-01-10\",\"caption\":\"Type the return date\"}", null),
                step(click("button", "Save", "Save the date"), text("Saved", "The date is saved")),
                step(click("button", "Log out", "Log out"), null));
        return new Trial(steps, 3, 9, List.of(
                new Case("delete the logout step", List.of("Remove[numbers=[9]]")),
                new Case("get rid of the step that saves the date", List.of("Remove[numbers=[8]]")),
                new Case("remove the search step and the step that opens the result", List.of("Remove[numbers=[3, 4]]")),
                new Case("put the logout step right after the borrowing", List.of("Move[numbers=[9], target=5, before=false]", "Move[numbers=[9], target=6, before=true]")),
                new Case("move the step that opens my loans to the end", List.of("MoveToEdge[numbers=[6], start=false]", "Move[numbers=[6], target=9, before=false]")),
                new Case("exchange the borrow step and the save step", List.of("Swap[first=5, second=8]", "Swap[first=8, second=5]")),
                new Case("call the search step: Look for the book", List.of("Rename[number=3, caption=Look for the book]")),
                new Case("the borrow step should press Reserve instead", List.of("Change[number=5, *")),
                new Case("no need to check the loan anymore", List.of("DropCheck[numbers=[5]]")),
                new Case("stop checking the book page", List.of("DropCheck[numbers=[4]]")),
                new Case("after opening my loans, check that Dune is listed", List.of("Expect[number=6, *", "Insert[number=6, before=false, *")),
                new Case("add a step before logging out: open the profile", List.of("Insert[number=9, before=true, *", "Insert[number=8, before=false, *")),
                new Case("do the borrow step twice", List.of("Duplicate[numbers=[5]]")),
                new Case("copy the steps that type and save the return date", List.of("Duplicate[numbers=[7, 8]]")),
                new Case("check what the borrow and the save steps did", List.of("Several[edits=[Expect[number=5, *")),
                new Case("look for Foundation instead of Dune", List.of("ReplaceValue[from=Dune, to=Foundation]", "Change[number=3, *")),
                new Case("enlève l'étape de déconnexion", List.of("Remove[numbers=[9]]")),
                new Case("mets la recherche à la fin", List.of("MoveToEdge[numbers=[3], start=false]", "Move[numbers=[3], target=9, before=false]")),
                new Case("renomme l'étape qui emprunte : Emprunter le livre", List.of("Rename[number=5, caption=Emprunter le livre]")),
                new Case("ne vérifie plus la page du livre", List.of("DropCheck[numbers=[4]]")),
                new Case("log in as another user", List.of("none", "Build")),
                new Case("make the test faster", List.of("none", "Build"))));
    }

    /**
     * A booking site, its login step 2: sentences written before any change made from them, scored first as they were;
     * four of the chat's patterns came from them since.
     */
    private static Trial booking() throws Exception {
        List<PlanStep> steps = List.of(
                step(click("link", "Book a room", "Open the booking page"), null),
                step("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Arrival\"},\"value\":\"2027-03-14\",\"caption\":\"Choose the arrival date\"}", null),
                step("{\"action\":\"select\",\"target\":{\"by\":\"label\",\"text\":\"Nights\"},\"value\":\"3\",\"caption\":\"Choose the number of nights\"}", null),
                step(click("button", "Sea view", "Pick the sea-view room"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Sea view room\"},\"value\":\"Sea view room\",\"caption\":\"The room is chosen\"}"),
                step("{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Guest name\"},\"value\":\"Sam Taylor\",\"caption\":\"Type the guest's name\"}", null),
                step(click("button", "Confirm", "Confirm the booking"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Booking confirmed\"},\"value\":\"Booking confirmed\",\"caption\":\"The booking is confirmed\"}"),
                step(click("link", "Receipt", "Download the receipt"), null));
        return new Trial(steps, 3, 9, List.of(
                new Case("drop the receipt step", List.of("Remove[numbers=[9]]")),
                new Case("take out the step that picks the room", List.of("Remove[numbers=[6]]")),
                new Case("the nights step and the room step should be swapped", List.of("Swap[first=5, second=6]", "Swap[first=6, second=5]")),
                new Case("choose the nights before the arrival date", List.of("Move[numbers=[5], target=4, before=true]", "Swap[first=4, second=5]")),
                new Case("move the name step to the beginning", List.of("MoveToEdge[numbers=[7], start=true]", "Move[numbers=[7], target=3, before=true]")),
                new Case("rename the confirm step: Book it", List.of("Rename[number=8, caption=Book it]")),
                new Case("the room step should pick the garden view instead", List.of("Change[number=6, *")),
                new Case("remove the check after the room step", List.of("DropCheck[numbers=[6]]")),
                new Case("check the total price after choosing the nights", List.of("Expect[number=5, *")),
                new Case("add a step after the name step: type the phone number", List.of("Insert[number=7, before=false, *", "Insert[number=8, before=true, *")),
                new Case("repeat the confirm step", List.of("Duplicate[numbers=[8]]")),
                new Case("type Alex instead of Sam in the name step", List.of("Change[number=7, *", "ReplaceValue[from=Sam, to=Alex]")),
                new Case("supprime l'étape du reçu", List.of("Remove[numbers=[9]]")),
                new Case("déplace l'étape du nom avant la date d'arrivée", List.of("Move[numbers=[7], target=4, before=true]")),
                new Case("renomme l'étape de confirmation : Réserver", List.of("Rename[number=8, caption=Réserver]")),
                new Case("ne vérifie plus le choix de la chambre", List.of("DropCheck[numbers=[6]]")),
                new Case("duplique l'étape des nuits", List.of("Duplicate[numbers=[5]]")),
                new Case("add a check after every step", List.of("Several[edits=[Expect*")),
                new Case("swap the arrival and the nights steps", List.of("Swap[first=4, second=5]", "Swap[first=5, second=4]")),
                new Case("remove the last two steps", List.of("Remove[numbers=[8, 9]]", "RemoveLast[count=2]")),
                new Case("book two rooms", List.of("none", "Build")),
                new Case("what is the cheapest room?", List.of("none", "Build"))));
    }

    private static String fill(String label, String value, String caption) {
        return "{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"" + label + "\"},\"value\":\"" + value + "\",\"caption\":\"" + caption + "\"}";
    }

    /**
     * A webmail, its login step 2, its own steps 3 to 10: sentences written on 13 December 2026 before the change
     * that reads a step named by its words in the chat, to measure it — held out until then, used since.
     */
    private static Trial mail() throws Exception {
        List<PlanStep> steps = List.of(
                step(click("link", "Inbox", "Open the inbox"), text("Inbox", "The inbox is shown")),
                step(click("button", "Compose", "Write a new message"), null),
                step(fill("To", "sam@example.com", "Type the recipient"), null),
                step(fill("Subject", "Meeting", "Type the subject"), null),
                step(fill("Message", "See you at ten", "Write the message"), null),
                step(click("button", "Send", "Send the message"), text("Message sent", "The message is sent")),
                step(click("link", "Sent", "Open the sent folder"), text("Meeting", "The message is in the sent folder")),
                step(click("button", "Log out", "Log out"), null));
        return new Trial(steps, 3, 10, List.of(
                new Case("remove the subject step", List.of("Remove[numbers=[6]]")),
                new Case("delete the steps that type the recipient and the subject", List.of("Remove[numbers=[5, 6]]")),
                new Case("move the logout step before the sent folder step", List.of("Move[numbers=[10], target=9, before=true]",
                        "Swap[first=9, second=10]", "Swap[first=10, second=9]")),
                new Case("put the subject step after the message step", List.of("Move[numbers=[6], target=7, before=false]",
                        "Swap[first=6, second=7]", "Swap[first=7, second=6]")),
                new Case("swap the recipient step and the subject step", List.of("Swap[first=5, second=6]", "Swap[first=6, second=5]")),
                new Case("move the compose step to the start", List.of("MoveToEdge[numbers=[4], start=true]", "Move[numbers=[4], target=3, before=true]")),
                new Case("rename the send step: Send it", List.of("Rename[number=8, caption=Send it]")),
                new Case("the subject step should type Lunch instead", List.of("Change[number=6, *", "ReplaceValue[from=Meeting, to=Lunch]")),
                new Case("drop the check of the inbox step", List.of("DropCheck[numbers=[3]]")),
                new Case("don't check the sent folder", List.of("DropCheck[numbers=[9]]")),
                new Case("add a step after the send step: open the inbox", List.of("Insert[number=8, before=false, *", "Insert[number=9, before=true, *")),
                new Case("the recipient step should check: the address is shown", List.of("Expect[number=5, *")),
                new Case("duplicate the message step", List.of("Duplicate[numbers=[7]]")),
                new Case("remove the last three steps", List.of("Remove[numbers=[8, 9, 10]]", "RemoveLast[count=3]")),
                new Case("supprime l'étape de déconnexion", List.of("Remove[numbers=[10]]")),
                new Case("déplace l'étape de l'objet avant le destinataire", List.of("Move[numbers=[6], target=5, before=true]",
                        "Swap[first=5, second=6]", "Swap[first=6, second=5]")),
                new Case("renomme l'étape d'envoi : Envoyer", List.of("Rename[number=8, caption=Envoyer]")),
                new Case("ne vérifie plus le dossier des messages envoyés", List.of("DropCheck[numbers=[9]]")),
                new Case("échange l'étape du sujet et celle du message", List.of("Swap[first=6, second=7]", "Swap[first=7, second=6]")),
                new Case("send a second message", List.of("none", "Build")),
                new Case("reply to the first message", List.of("none", "Build"))));
    }

    /**
     * A support desk, its login step 2, its own steps 3 to 11: sentences written on 13 December 2026, after the steps'
     * words were read and before the changes that followed — held out to measure them.
     */
    private static Trial support() throws Exception {
        List<PlanStep> steps = List.of(
                step(click("link", "Tickets", "Open the tickets"), text("Open tickets", "The tickets page is shown")),
                step(click("button", "New ticket", "Create a ticket"), null),
                step("{\"action\":\"select\",\"target\":{\"by\":\"label\",\"text\":\"Category\"},\"value\":\"Billing\",\"caption\":\"Choose the category\"}", null),
                step(fill("Title", "Wrong invoice", "Type the title"), null),
                step(fill("Description", "I was charged twice", "Describe the problem"), null),
                step(click("checkbox", "Urgent", "Mark the ticket as urgent"), null),
                step(click("button", "Submit", "Submit the ticket"), text("Ticket created", "The ticket is created")),
                step(click("link", "My tickets", "Open my tickets"), text("Wrong invoice", "The ticket is listed")),
                step(click("button", "Log out", "Log out"), null));
        return new Trial(steps, 3, 11, List.of(
                new Case("remove the urgent step", List.of("Remove[numbers=[8]]")),
                new Case("get rid of the category step", List.of("Remove[numbers=[5]]")),
                new Case("move the urgent step after the description", List.of("Move[numbers=[8], target=7, before=false]",
                        "Swap[first=7, second=8]", "Swap[first=8, second=7]")),
                new Case("put the title step before choosing the category", List.of("Move[numbers=[6], target=5, before=true]",
                        "Swap[first=5, second=6]", "Swap[first=6, second=5]")),
                new Case("swap the title and the description steps", List.of("Swap[first=6, second=7]", "Swap[first=7, second=6]")),
                new Case("move the step that opens my tickets before the submit step", List.of("Move[numbers=[10], target=9, before=true]",
                        "Swap[first=9, second=10]", "Swap[first=10, second=9]")),
                new Case("rename the submit step: Send the ticket", List.of("Rename[number=9, caption=Send the ticket]")),
                new Case("the category step should choose Technical instead", List.of("Change[number=5, *", "ReplaceValue[from=Billing, to=Technical]")),
                new Case("stop checking the tickets page", List.of("DropCheck[numbers=[3]]")),
                new Case("no need to check that the ticket is listed", List.of("DropCheck[numbers=[10]]")),
                new Case("add a step after submitting: check the ticket number", List.of("Insert[number=9, before=false, *",
                        "Insert[number=10, before=true, *", "Expect[number=9, *")),
                new Case("insert a step before the logout: open my profile", List.of("Insert[number=11, before=true, *", "Insert[number=10, before=false, *")),
                new Case("repeat the description step", List.of("Duplicate[numbers=[7]]")),
                new Case("remove everything after the submit step", List.of("RemoveAfter[number=9]", "Remove[numbers=[10, 11]]")),
                new Case("the submit step should check: the ticket number is shown", List.of("Expect[number=9, *")),
                new Case("supprime l'étape de la catégorie", List.of("Remove[numbers=[5]]")),
                new Case("déplace l'étape urgente après la description", List.of("Move[numbers=[8], target=7, before=false]",
                        "Swap[first=7, second=8]", "Swap[first=8, second=7]")),
                new Case("renomme l'étape du titre : Saisir le titre", List.of("Rename[number=6, caption=Saisir le titre]")),
                new Case("ne vérifie plus la liste de mes tickets", List.of("DropCheck[numbers=[10]]")),
                new Case("ne vérifie pas la page des tickets", List.of("DropCheck[numbers=[3]]")),
                new Case("échange les étapes du titre et de la description", List.of("Swap[first=6, second=7]", "Swap[first=7, second=6]")),
                new Case("create a second ticket", List.of("none", "Build")),
                new Case("close the ticket", List.of("none", "Build"))));
    }

    /**
     * A bank transfer, steps 3 to 11: held out — written, with what each sentence means, before any run, and never tuned
     * on. A change made for what the other sets show is measured here.
     */
    private static Trial bank() throws Exception {
        List<PlanStep> steps = List.of(
                step(click("link", "Accounts", "Open the accounts"), text("My accounts", "The accounts are shown")),
                step(click("link", "Current account", "Open the current account"), text("Balance", "The balance is shown")),
                step(click("button", "New transfer", "Start a transfer"), null),
                step(fill("Amount", "50", "Type the amount"), null),
                step("{\"action\":\"select\",\"target\":{\"by\":\"label\",\"text\":\"To account\"},\"value\":\"Savings\",\"caption\":\"Choose the account to pay\"}", null),
                step(fill("Reference", "Rent", "Type the reference"), null),
                step(click("checkbox", "Save as template", "Save the transfer as a template"), null),
                step(click("button", "Confirm", "Confirm the transfer"), text("Transfer sent", "The transfer is sent")),
                step(click("link", "History", "Open the history"), text("Rent", "The transfer is in the history")));
        return new Trial(steps, 3, 11, List.of(
                new Case("remove the template step", List.of("Remove[numbers=[9]]")),
                new Case("delete the reference step", List.of("Remove[numbers=[8]]")),
                new Case("move the reference step right after the amount", List.of("Move[numbers=[8], target=6, before=false]",
                        "Move[numbers=[7], target=8, before=false]", "Swap[first=7, second=8]", "Swap[first=8, second=7]")),
                new Case("put the amount step after choosing the account", List.of("Move[numbers=[6], target=7, before=false]",
                        "Swap[first=6, second=7]", "Swap[first=7, second=6]")),
                new Case("swap the amount and the reference steps", List.of("Swap[first=6, second=8]", "Swap[first=8, second=6]")),
                new Case("move the history step before the confirm step", List.of("Move[numbers=[11], target=10, before=true]",
                        "Swap[first=10, second=11]", "Swap[first=11, second=10]")),
                new Case("rename the confirm step: Send the transfer", List.of("Rename[number=10, caption=Send the transfer]")),
                new Case("the amount step should type 75 instead", List.of("Change[number=6, *", "ReplaceValue[from=50, to=75]")),
                new Case("stop checking the balance", List.of("DropCheck[numbers=[4]]")),
                new Case("no need to check that the transfer is sent", List.of("DropCheck[numbers=[10]]")),
                new Case("add a step after confirming: check the new balance", List.of("Insert[number=10, before=false, *",
                        "Insert[number=11, before=true, *", "Expect[number=10, *")),
                new Case("insert a step before the history: open the accounts", List.of("Insert[number=11, before=true, *",
                        "Insert[number=10, before=false, *")),
                new Case("repeat the amount step", List.of("Duplicate[numbers=[6]]")),
                new Case("remove everything after the confirm step", List.of("RemoveAfter[number=10]", "Remove[numbers=[11]]")),
                new Case("the history step should check: the reference Rent is listed", List.of("Expect[number=11, *")),
                new Case("remove the template and reference steps", List.of("Remove[numbers=[8, 9]]")),
                new Case("supprime l'étape du modèle", List.of("Remove[numbers=[9]]")),
                new Case("déplace l'étape de la référence juste après le montant", List.of("Move[numbers=[8], target=6, before=false]",
                        "Move[numbers=[7], target=8, before=false]", "Swap[first=7, second=8]", "Swap[first=8, second=7]")),
                new Case("renomme l'étape de confirmation : Envoyer le virement", List.of("Rename[number=10, caption=Envoyer le virement]")),
                new Case("ne vérifie plus le solde", List.of("DropCheck[numbers=[4]]")),
                new Case("échange les étapes du montant et de la référence", List.of("Swap[first=6, second=8]", "Swap[first=8, second=6]")),
                new Case("supprime la dernière étape", List.of("Remove[numbers=[11]]", "RemoveLast[count=1]")),
                new Case("make another transfer", List.of("none", "Build")),
                new Case("download the statement", List.of("none", "Build"))));
    }
}
