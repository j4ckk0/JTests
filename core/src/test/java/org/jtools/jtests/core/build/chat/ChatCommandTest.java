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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
    void readsEveryCommandTheFrenchHelpGives() {
        String help = ChatCommand.Unclear.HELP.in(java.util.Locale.FRENCH);
        Map<String, ChatCommand> examples = new LinkedHashMap<>();
        examples.put("supprimer l’étape 5", new ChatCommand.Remove(5));
        examples.put("supprimer les étapes 5 à 8", new ChatCommand.Remove(List.of(5, 6, 7, 8)));
        examples.put("supprimer les étapes 5, 6 et 8", new ChatCommand.Remove(List.of(5, 6, 8)));
        examples.put("supprimer les 2 dernières étapes", new ChatCommand.RemoveLast(2));
        examples.put("supprimer les étapes après l’étape 5", new ChatCommand.RemoveAfter(5));
        examples.put("déplacer l’étape 4 avant l’étape 2", new ChatCommand.Move(4, 2, true));
        examples.put("déplacer les étapes 5 à 7 après l’étape 2", new ChatCommand.Move(List.of(5, 6, 7), 2, false));
        examples.put("déplacer l’étape 6 au début", new ChatCommand.MoveToEdge(List.of(6), true));
        examples.put("échanger les étapes 3 et 4", new ChatCommand.Swap(3, 4));
        examples.put("après l’étape 3 : ouvrir le panier", new ChatCommand.Insert(3, false, "ouvrir le panier"));
        examples.put("au début : accepter les cookies", new ChatCommand.Insert(ChatCommand.Insert.START, true, "accepter les cookies"));
        examples.put("modifier l’étape 3 : cliquer plutôt sur le panier", new ChatCommand.Change(3, "cliquer plutôt sur le panier"));
        examples.put("renommer l’étape 3 : Ouvrir le panier", new ChatCommand.Rename(3, "Ouvrir le panier"));
        examples.put("l’étape 4 doit vérifier : le panier affiche 1", new ChatCommand.Expect(4, "le panier affiche 1"));
        examples.put("supprimer la vérification de l’étape 4", new ChatCommand.DropCheck(List.of(4)));
        examples.put("dupliquer les étapes 3 à 5", new ChatCommand.Duplicate(List.of(3, 4, 5)));
        examples.put("mettre “Bob” au lieu de “Alice” partout", new ChatCommand.ReplaceValue("Alice", "Bob"));
        examples.put("montrer les étapes", new ChatCommand.ShowSteps());
        examples.put("que fait l’étape 4 ?", new ChatCommand.Explain(4));
        examples.put("connexion à la main", new ChatCommand.LoginByHand());
        examples.put("annuler", new ChatCommand.Undo());
        examples.put("rétablir", new ChatCommand.Redo());
        List<String> wrong = new ArrayList<>();
        examples.forEach((example, expected) -> {
            if (!help.contains("« " + example + " »")) wrong.add("not in the help: " + example);
            ChatCommand read = ChatCommand.read(example);
            if (!expected.equals(read)) wrong.add(example + " → " + read);
        });
        assertEquals(List.of(), wrong);
        // the infinitive the help gives, and the forms a person says to it
        assertEquals(new ChatCommand.ShowSteps(), ChatCommand.read("montrez-moi les étapes"));
        assertEquals(new ChatCommand.ShowSteps(), ChatCommand.read("affiche les étapes du test"));
    }

    @Test
    void readsTheCommandsTheFrenchPageSuggests() {
        // As the page writes them: build.messageNext's examples, and build.changeStep filled, a space after it.
        assertEquals(new ChatCommand.Remove(3), ChatCommand.read("supprimer l’étape 3"));
        assertEquals(new ChatCommand.Move(4, 2, true), ChatCommand.read("déplacer l’étape 4 avant l’étape 2"));
        assertEquals(new ChatCommand.Change(2, "cliquer sur le panier"), ChatCommand.read("modifier l’étape 2 : cliquer sur le panier"));
    }

    @Test
    void readsSeveralStepsRemovedAtOnceAndThePleaseAroundACommand() {
        ChatCommand fiveToEight = new ChatCommand.Remove(List.of(5, 6, 7, 8));
        assertEquals(fiveToEight, ChatCommand.read("remove steps 5 to 8, please"));
        assertEquals(fiveToEight, ChatCommand.read("Please delete steps 5-8."));
        assertEquals(fiveToEight, ChatCommand.read("remove steps 8 through 5"));
        assertEquals(fiveToEight, ChatCommand.read("supprime les étapes 5 à 8 s'il te plaît"));
        assertEquals(new ChatCommand.Remove(List.of(5, 6, 8)), ChatCommand.read("remove steps 5, 6 and 8"));
        assertEquals(new ChatCommand.Remove(List.of(5, 6, 8)), ChatCommand.read("enlève les étapes 5, 6 et 8 svp"));
        assertEquals(new ChatCommand.Remove(3), ChatCommand.read("remove step 3 please"));
        assertEquals(new ChatCommand.Remove(List.of(3)), new ChatCommand.Remove(3), "one step is a list of one");
        assertEquals(new ChatCommand.Rename(3, "Open the cart"), ChatCommand.read("rename step 3: Open the cart, please"));
        assertEquals(new ChatCommand.Move(4, 2, true), ChatCommand.read("could you move step 4 before step 2, thanks"));
    }

    @Test
    void readsTheLastStepsSeveralMovedASwapAndAnInsert() {
        assertEquals(new ChatCommand.RemoveLast(1), ChatCommand.read("remove the last step"));
        assertEquals(new ChatCommand.RemoveLast(3), ChatCommand.read("Delete the last 3 steps, please"));
        assertEquals(new ChatCommand.RemoveLast(3), ChatCommand.read("remove the 3 last steps"));
        assertEquals(new ChatCommand.RemoveLast(1), ChatCommand.read("supprime la dernière étape"));
        assertEquals(new ChatCommand.RemoveLast(2), ChatCommand.read("supprime les 2 dernières étapes"));
        assertEquals(new ChatCommand.RemoveAfter(5), ChatCommand.read("remove everything after step 5"));
        assertEquals(new ChatCommand.RemoveAfter(5), ChatCommand.read("delete all the steps after step 5"));
        assertEquals(new ChatCommand.RemoveAfter(5), ChatCommand.read("supprime tout après l'étape 5"));

        assertEquals(new ChatCommand.Move(List.of(5, 6, 7), 2, false), ChatCommand.read("move steps 5 to 7 after step 2"));
        assertEquals(new ChatCommand.Move(List.of(5, 6), 2, true), ChatCommand.read("déplace les étapes 5 et 6 avant l'étape 2"));
        assertEquals(new ChatCommand.MoveToEdge(List.of(6), true), ChatCommand.read("move step 6 to the start"));
        assertEquals(new ChatCommand.MoveToEdge(List.of(5, 6, 7), false), ChatCommand.read("move steps 5-7 to the end"));
        assertEquals(new ChatCommand.MoveToEdge(List.of(6), true), ChatCommand.read("déplace l'étape 6 au début"));
        assertEquals(new ChatCommand.MoveToEdge(List.of(6), false), ChatCommand.read("mets l'étape 6 à la fin"));

        assertEquals(new ChatCommand.Swap(3, 4), ChatCommand.read("swap steps 3 and 4"));
        assertEquals(new ChatCommand.Swap(3, 4), ChatCommand.read("swap step 3 with step 4"));
        assertEquals(new ChatCommand.Swap(3, 4), ChatCommand.read("échange les étapes 3 et 4"));

        assertEquals(new ChatCommand.Insert(3, false, "Click the cart"), ChatCommand.read("after step 3, Click the cart"));
        assertEquals(new ChatCommand.Insert(3, false, "click the cart"), ChatCommand.read("insert after step 3: click the cart"));
        assertEquals(new ChatCommand.Insert(5, true, "check the cart shows 1"), ChatCommand.read("add before step 5: check the cart shows 1, please"));
        assertEquals(new ChatCommand.Insert(3, false, "clique sur le panier"), ChatCommand.read("après l'étape 3 : clique sur le panier"));
        assertEquals(new ChatCommand.Insert(ChatCommand.Insert.START, true, "accept the cookies"), ChatCommand.read("start with accept the cookies"));
        assertEquals(new ChatCommand.Insert(ChatCommand.Insert.START, true, "accept the cookies"), ChatCommand.read("at the start: accept the cookies"));
        assertEquals(new ChatCommand.Insert(ChatCommand.Insert.START, true, "accepte les cookies"), ChatCommand.read("commence par accepte les cookies"));
    }

    @Test
    void readsAStepsCheckSetOrDropped() {
        assertEquals(new ChatCommand.Expect(4, "the cart shows 1"), ChatCommand.read("step 4 should check: the cart shows 1"));
        assertEquals(new ChatCommand.Expect(4, "the cart shows 1"), ChatCommand.read("Step 4 should check that the cart shows 1, please"));
        assertEquals(new ChatCommand.Expect(5, "'Order saved'"), ChatCommand.read("step 5 should show 'Order saved'"));
        assertEquals(new ChatCommand.Expect(4, "the cart shows 1"), ChatCommand.read("check at step 4: the cart shows 1"));
        assertEquals(new ChatCommand.Expect(4, "The cart shows 1"), ChatCommand.read("set the check of step 4: The cart shows 1"));
        assertEquals(new ChatCommand.Expect(4, "the cart shows 1"), ChatCommand.read("add a check to step 4: the cart shows 1"));
        assertEquals(new ChatCommand.Expect(4, "le panier affiche 1"), ChatCommand.read("l'étape 4 doit vérifier que le panier affiche 1"));
        assertEquals(new ChatCommand.Expect(4, "le panier affiche 1"), ChatCommand.read("vérifie à l'étape 4 : le panier affiche 1"));
        assertEquals(new ChatCommand.Expect(4, "le panier affiche 1"), ChatCommand.read("change la vérification de l'étape 4 : le panier affiche 1"));

        assertEquals(new ChatCommand.DropCheck(4), ChatCommand.read("drop the check of step 4"));
        assertEquals(new ChatCommand.DropCheck(4), ChatCommand.read("remove the expected result of step 4, please"));
        assertEquals(new ChatCommand.DropCheck(List.of(4, 5, 6)), ChatCommand.read("delete the checks of steps 4 to 6"));
        assertEquals(new ChatCommand.DropCheck(4), ChatCommand.read("supprime la vérification de l'étape 4"));
        assertEquals(new ChatCommand.DropCheck(List.of(4, 5)), ChatCommand.read("enlève les vérifications des étapes 4 et 5"));

        assertEquals(new ChatCommand.Insert(4, false, "check the cart shows 1"), ChatCommand.read("after step 4, check the cart shows 1"),
                "a check of its own, after the step: inserted");
        assertEquals(new ChatCommand.Build("check the cart shows 1"), ChatCommand.read("check the cart shows 1"), "a check added at the end");
    }

    @Test
    void readsTheStepNumbersInWordsAndOnlyThem() {
        assertEquals(new ChatCommand.RemoveLast(2), ChatCommand.read("remove the last two steps"));
        assertEquals(new ChatCommand.RemoveLast(3), ChatCommand.read("Delete the three last steps, please"));
        assertEquals(new ChatCommand.RemoveLast(2), ChatCommand.read("supprime les deux dernières étapes"));
        assertEquals(new ChatCommand.Move(List.of(5, 6, 7), 2, false), ChatCommand.read("move steps five to seven after step two"));
        assertEquals(new ChatCommand.Swap(3, 4), ChatCommand.read("swap steps Three and Four"));
        assertEquals(new ChatCommand.Remove(17), ChatCommand.read("remove step seventeen"));
        assertEquals(new ChatCommand.Remove(7), ChatCommand.read("remove step seven"));
        assertEquals(new ChatCommand.Remove(List.of(17, 18)), ChatCommand.read("supprime les étapes dix-sept et dix-huit"));
        assertEquals(new ChatCommand.MoveToEdge(List.of(6), false), ChatCommand.read("déplace l'étape six à la fin"));
        assertEquals(new ChatCommand.RemoveAfter(5), ChatCommand.read("remove everything after step five"));
        assertEquals(new ChatCommand.DropCheck(4), ChatCommand.read("drop the check of step four"));

        assertEquals(new ChatCommand.Rename(3, "Open two carts"), ChatCommand.read("rename step three: Open two carts"), "the words kept");
        assertEquals(new ChatCommand.Insert(3, false, "add two items"), ChatCommand.read("after step three: add two items"));
        assertEquals(new ChatCommand.Build("add two backpacks to the cart"), ChatCommand.read("add two backpacks to the cart"), "no step named");
        assertEquals(new ChatCommand.Build("Click step one of the wizard"), ChatCommand.read("Click step one of the wizard"),
                "a request is sent as the user said it");
        assertEquals("remove steps 5, 6", SpokenNumbers.inFigures("remove steps 5, six"), "figures and words mixed");
    }

    @Test
    void readsTheOrdersAsPeopleTypeThemPolitelyWithTypographicApostrophesAndQuestionMarks() {
        ChatCommand removeFive = new ChatCommand.Remove(5);
        for (String said : List.of("supprime l’étape 5", "Supprime l’Étape 5", "s'il te plaît, supprime l'étape 5", "s’il vous plaît supprime l’étape 5",
                "veuillez supprimer l'étape 5", "pourriez-vous supprimer l'étape 5 ?", "peux-tu supprimer l'étape 5 ?", "tu peux supprimer l'étape 5",
                "est-ce que tu peux supprimer l'étape 5 ?", "could you please remove step 5", "please, could you remove step 5?", "can you remove step 5?",
                "supprime l'étape 5, s'il te plaît", "supprime l’étape 5 svp", "remove step 5 please!")) {
            assertEquals(removeFive, ChatCommand.read(said), said);
        }
        assertEquals(new ChatCommand.Rename(3, "L’ouverture du panier"), ChatCommand.read("renomme l’étape 3 : L’ouverture du panier"),
                "the user's own words keep their apostrophe");
        assertEquals(new ChatCommand.Insert(3, false, "ouvre l’onglet"), ChatCommand.read("après l’étape 3 : ouvre l’onglet"));
        assertEquals(new ChatCommand.RemoveLast(2), ChatCommand.read("supprime les deux dernières étapes, s’il te plaît"));
        assertEquals(new ChatCommand.Build("tu peux ajouter le sac au panier ?"), ChatCommand.read("tu peux ajouter le sac au panier ?"),
                "a request goes to the model as the user said it");
        assertEquals(new ChatCommand.Build("What does the cart page show?"), ChatCommand.read("What does the cart page show?"), "a question about the page is no order");
    }

    @Test
    void readsAChangeOfTheStepsWithoutNumbersAsOneForTheModelToReadAndYesAndNo() {
        for (String said : List.of("remove the steps about the cart", "delete the step that opens the cart", "supprime les étapes du panier",
                "drop the duplicate steps", "remove the second step", "supprime l'étape du paiement", "déplace l’étape du paiement au début", "drop the check of the last step", "rename the last step: Done",
                "move the payment step first", "swap the first step with the last one", "add a check after every step", "check each step",
                // worded otherwise: sentences a trial on a test the prompt was never tuned on sent to Build
                "get rid of the step that saves the date", "exchange the borrow step and the save step", "call the search step: Look for the book",
                "the borrow step should press Reserve instead", "no need to check the loan anymore", "stop checking the book page",
                "add a step before logging out: open the profile", "do the borrow step twice", "check what the borrow and the save steps did",
                "ne vérifie plus la page du livre", "l'étape du paiement doit cliquer sur Payer",
                // a third test, of a booking site, sent these to Build
                "swap the arrival and the nights steps", "take out the step that picks the room", "remove the check after the room step",
                "the nights step and the room step should be swapped", "échange l'étape du nom et celle de la date",
                // a fourth test's, a bank transfer, held out: names joined by "and"
                "remove the template and reference steps", "drop the cart and the payment steps")) {
            assertEquals(new ChatCommand.Unclear(said), ChatCommand.read(said), said);
        }
        for (String said : List.of("remove the backpack from the cart", "delete the item in the cart", "move to the checkout page",
                "change the quantity to 2", "check that the cart shows 1", "supprime le sac du panier", "move to the next step",
                "put Tea in the Product field and go to the next step", "put Tea and Milk in the cart and go to the payment steps",
                "change the quantity and follow the steps", "rename the file and complete the next steps", "put the backpack in the cart\nthen go to the checkout step",
                "mets Tea dans le champ puis passe à l'étape suivante", "move on to the payment step", "go to the next step",
                "the next step should open the cart", "add a step that opens the cart", "don't check the newsletter box",
                "call the support line", "exchange the backpack for the bag", "l'étape suivante doit ouvrir le panier", "do the checkout",
                "the shipping step should be shown", "check what the payment step shows",
                "swap the bag for the backpack then go to the next step", "échange le sac puis passe à l'étape suivante")) {
            assertEquals(new ChatCommand.Build(said), ChatCommand.read(said), "an action on the page: " + said);
        }
        for (String said : List.of("yes", "Yes!", "ok", "do it", "oui", "d'accord", "vas-y", "oui, merci")) {
            assertEquals(new ChatCommand.Yes(), ChatCommand.read(said), said);
        }
        for (String said : List.of("no", "No.", "cancel", "non", "laisse tomber")) {
            assertEquals(new ChatCommand.No(), ChatCommand.read(said), said);
        }
    }

    @Test
    void readsADuplicateAndTheQuestionsThatChangeNothing() {
        assertEquals(new ChatCommand.Duplicate(List.of(4)), ChatCommand.read("duplicate step 4"));
        assertEquals(new ChatCommand.Duplicate(List.of(3, 4, 5)), ChatCommand.read("repeat steps 3 to 5, please"));
        assertEquals(new ChatCommand.Duplicate(List.of(4)), ChatCommand.read("copy step four once more"));
        assertEquals(new ChatCommand.Duplicate(List.of(4)), ChatCommand.read("duplique l'étape 4"));
        assertEquals(new ChatCommand.Duplicate(List.of(3, 4, 5)), ChatCommand.read("répète les étapes 3 à 5 encore une fois"));
        assertEquals(new ChatCommand.Unclear("duplicate the cart step"), ChatCommand.read("duplicate the cart step"), "for the model to read");

        for (String said : List.of("show the steps", "Show me the steps", "list all the steps", "what are the steps?", "montre-moi les étapes",
                "affiche les étapes du test", "quelles sont les étapes ?")) {
            assertEquals(new ChatCommand.ShowSteps(), ChatCommand.read(said), said);
        }
        assertEquals(new ChatCommand.Explain(4), ChatCommand.read("what does step 4 do?"));
        assertEquals(new ChatCommand.Explain(4), ChatCommand.read("explain step four"));
        assertEquals(new ChatCommand.Explain(4), ChatCommand.read("que fait l’étape 4 ?"));
        assertEquals(new ChatCommand.Explain(4), ChatCommand.read("describe step 4"));
        assertEquals(new ChatCommand.Rename(4, "Open the cart"), ChatCommand.read("describe step 4: Open the cart"), "with words: a rename");
    }

    @Test
    void readsAValueReplacedEverywhereAsTheUserWroteIt() {
        ChatCommand bob = new ChatCommand.ReplaceValue("Alice", "Bob");
        for (String said : List.of("use 'Bob' instead of 'Alice' everywhere", "use “Bob” instead of “Alice” in every step", "replace \"Alice\" with \"Bob\" everywhere",
                "remplace « Alice » par « Bob » partout", "mets « Bob » au lieu de « Alice » partout", "utilise ‘Bob’ à la place de ‘Alice’ dans toutes les étapes")) {
            assertEquals(bob, ChatCommand.read(said), said);
        }
        assertEquals(new ChatCommand.ReplaceValue("Tea", "Earl Grey"), ChatCommand.read("Use 'Earl Grey' instead of 'Tea' everywhere, please"));
        assertEquals(new ChatCommand.Unclear("use 'Bob' instead of 'Bob' everywhere"), ChatCommand.read("use 'Bob' instead of 'Bob' everywhere"));
        assertEquals(new ChatCommand.Build("use 'Bob' instead of 'Alice'"), ChatCommand.read("use 'Bob' instead of 'Alice'"), "not everywhere: a step to add");
    }

    @Test
    void readsUndoAndRedo() {
        for (String undo : List.of("undo", "Undo that.", "please undo the last change", "annule", "annule ça", "défais la dernière modification")) {
            assertEquals(new ChatCommand.Undo(), ChatCommand.read(undo), undo);
        }
        for (String redo : List.of("redo", "Redo it!", "refais", "rétablis ça s'il te plaît")) {
            assertEquals(new ChatCommand.Redo(), ChatCommand.read(redo), redo);
        }
        assertEquals(new ChatCommand.Unclear("undo step 3"), ChatCommand.read("undo step 3"), "an undo names no step");
    }

    @Test
    void neverSendsTheModelAChangeOfTheStepsItCannotRead() {
        for (String unclear : List.of("delete the first 2 steps", "move steps 5 to 8 after step 2 then remove step 3", "remove step 5 and add a check",
                "remove steps 1 to 100000", "supprime les 2 premières étapes", "swap step 3 with the last one")) {
            assertEquals(new ChatCommand.Unclear(unclear), ChatCommand.read(unclear), unclear);
        }
        // a request that only starts like one, naming no step, is the model's
        assertEquals(new ChatCommand.Build("change the quantity to 2"), ChatCommand.read("change the quantity to 2"));
        assertEquals(new ChatCommand.Build("please add the backpack to the cart"), ChatCommand.read("please add the backpack to the cart"));
    }

    @Test
    void saysEachCommandAsTheUserWouldTypeIt() {
        // the words the chat shows for the page's step buttons: those the page sent before they sent the command itself
        assertEquals("remove step 3", new ChatCommand.Remove(3).said().english());
        assertEquals("move step 4 before step 3", new ChatCommand.Move(4, 3, true).said().english());
        assertEquals("move step 3 after step 4", new ChatCommand.Move(3, 4, false).said().english());
        assertEquals("rename step 3: Open the list of orders", new ChatCommand.Rename(3, "Open the list of orders").said().english());
        assertEquals("log in by hand", new ChatCommand.LoginByHand().said().english());
        assertEquals("remove steps 5 to 8", new ChatCommand.Remove(List.of(8, 5, 6, 7)).said().english());
        assertEquals("remove steps 5 and 6", new ChatCommand.Remove(List.of(5, 6)).said().english());
        assertEquals("remove steps 2, 4 and 7", new ChatCommand.Remove(List.of(2, 4, 7, 4)).said().english());
        for (ChatCommand command : List.of(new ChatCommand.Remove(3), new ChatCommand.Remove(List.of(5, 6, 7, 8)),
                new ChatCommand.Remove(List.of(5, 6)), new ChatCommand.Remove(List.of(2, 4, 7)), new ChatCommand.Move(4, 3, true), new ChatCommand.Move(3, 4, false),
                new ChatCommand.Rename(3, "Open the list of orders"), new ChatCommand.LoginByHand(), new ChatCommand.Undo(), new ChatCommand.Redo(), new ChatCommand.Yes(), new ChatCommand.No(),
                new ChatCommand.Duplicate(List.of(4)), new ChatCommand.Duplicate(List.of(3, 4, 5)), new ChatCommand.ShowSteps(), new ChatCommand.Explain(4),
                new ChatCommand.ReplaceValue("Alice", "Bob"), new ChatCommand.ReplaceValue("Tea", "Earl Grey"),
                new ChatCommand.Expect(4, "the cart shows 1"), new ChatCommand.DropCheck(4), new ChatCommand.DropCheck(List.of(4, 5, 6)),
                new ChatCommand.RemoveLast(1), new ChatCommand.RemoveLast(3), new ChatCommand.RemoveAfter(5),
                new ChatCommand.Move(List.of(5, 6, 7), 2, false), new ChatCommand.MoveToEdge(List.of(6), true),
                new ChatCommand.MoveToEdge(List.of(2, 4), false), new ChatCommand.Swap(3, 4), new ChatCommand.Insert(3, false, "click the cart"),
                new ChatCommand.Insert(5, true, "check the cart"), new ChatCommand.Insert(ChatCommand.Insert.START, true, "accept the cookies"),
                new ChatCommand.Change(2, "Click the cart icon instead"), new ChatCommand.Build("Add the backpack"),
                new ChatCommand.ShowYou(), new ChatCommand.DoneShowing())) {
            assertEquals(command, ChatCommand.read(command.said().english()), "read back as it was: " + command.said());
            String french = command.said().in(java.util.Locale.FRENCH);
            assertEquals(command, ChatCommand.read(french), "read back as it was, in French: " + french);
        }
    }

    @Test
    void saysWhatEachCommandDoesToTheTest() {
        assertEquals(ChatCommand.Effect.QUESTION, ChatCommand.read("show me the steps").effect());
        assertEquals(ChatCommand.Effect.QUESTION, ChatCommand.read("thanks").effect());
        assertEquals(ChatCommand.Effect.AT_ONCE, ChatCommand.read("remove step 3").effect());
        assertEquals(ChatCommand.Effect.BY_THE_BUILDER, ChatCommand.read("add the backpack to the cart").effect());
        assertEquals(ChatCommand.Effect.SHOWING, ChatCommand.read("done").effect());
        assertEquals(ChatCommand.Effect.HISTORY, ChatCommand.read("undo").effect());
        assertEquals(ChatCommand.Effect.ANSWER, ChatCommand.read("yes").effect());
    }

    @Test
    void readsTheUserShowingWhatToDo() {
        for (String show : List.of("let me show you", "Let me show you how", "I'll show you", "watch me", "je vais te montrer", "je vous montre",
                "laisse-moi te montrer", "ok, let me show you")) {
            assertEquals(new ChatCommand.ShowYou(), ChatCommand.read(show), show);
        }
        for (String done : List.of("done", "Done!", "I'm done", "that's it", "c'est fini", "j'ai fini", "terminé", "ok done")) {
            assertEquals(new ChatCommand.DoneShowing(), ChatCommand.read(done), done);
        }
        // the page's own showing, and the list's
        assertEquals(new ChatCommand.ShowSteps(), ChatCommand.read("show me the steps"));
        assertEquals(new ChatCommand.Build("show the cart"), ChatCommand.read("show the cart"));
        assertEquals(new ChatCommand.Build("let me show you the cart"), ChatCommand.read("let me show you the cart"));
        assertEquals(new ChatCommand.Yes(), ChatCommand.read("c'est bon"), "still a yes");
    }

    @Test
    void readsAnythingElseAsWhatTheTestShouldDo() {
        assertEquals(new ChatCommand.Build("1. login; 2. add the backpack to the cart"), ChatCommand.read("1. login; 2. add the backpack to the cart"));
        assertEquals(new ChatCommand.Build("remove the backpack from the cart"), ChatCommand.read("remove the backpack from the cart"));
    }

    @Test
    void readsOneStepForEachThingAsked() {
        assertEquals(List.of("add the backpack to the cart"), ChatReader.stepsAsked("add the backpack to the cart"));
        assertEquals(List.of("login", "add the backpack to the cart", "check the cart shows 1"),
                ChatReader.stepsAsked("1. login; 2. add the backpack to the cart 3. check the cart shows 1"));
        assertEquals(List.of("open the cart", "check it shows the backpack"), ChatReader.stepsAsked("1) open the cart\n\n2) check it shows the backpack"));
        assertEquals(List.of("open the cart", "checkout"), ChatReader.stepsAsked("- open the cart\n* checkout"));
        assertEquals(List.of("add 2 items to the cart"), ChatReader.stepsAsked("add 2 items to the cart"), "a number in a sentence is no item");
    }

    @Test
    void saysChecksThatAllAskTheSameOnce() {
        assertEquals("steps 2 to 4 should each check: what the step did", new ChatCommand.Several(List.of(new ChatCommand.Expect(3, "what the step did"),
                new ChatCommand.Expect(2, "what the step did"), new ChatCommand.Expect(4, "what the step did"))).said().english());
        assertEquals("step 2 should check: the total; step 4 should check: the receipt", new ChatCommand.Several(List.of(
                new ChatCommand.Expect(2, "the total"), new ChatCommand.Expect(4, "the receipt"))).said().english());
        assertEquals("step 2 should check: the total; change step 3: click Next", new ChatCommand.Several(List.of(
                new ChatCommand.Expect(2, "the total"), new ChatCommand.Change(3, "click Next"))).said().english());
    }

    @Test
    void sendsACheckNoLongerWantedToBeReadAsAChange() {
        assertInstanceOf(ChatCommand.Unclear.class, ChatCommand.read("don't check that the cart shows 1"));
        assertInstanceOf(ChatCommand.Unclear.class, ChatCommand.read("no longer check the cart"));
        assertInstanceOf(ChatCommand.Unclear.class, ChatCommand.read("ne vérifie pas la page du livre"));
        assertInstanceOf(ChatCommand.Build.class, ChatCommand.read("don't check the newsletter box"), "a box left unticked, maybe");
    }

    @Test
    void tellsALineThatIsACheckFromItsFirstWords() {
        for (String line : List.of("Check that 4 issues are still open", "check the total is 12 €", "Please verify the cart shows 1", "Make sure the receipt is sent",
                "check if there is an error", "Vérifie que Betty Davis habite à Sun Prairie", "puis vérifie le total", "Assure-toi que le reçu est envoyé")) {
            assertTrue(ChatReader.opensWithACheck(line), line);
        }
        for (String line : List.of("Add the tea and check the badge", "check the Urgent box", "check the box that is first", "Check out", "check out the cart that is full",
                "check Remember me", "Checkout is next", "open the cart, then make sure it is empty", "coche la case Urgent", "")) {
            assertFalse(ChatReader.opensWithACheck(line), line);
        }
    }

    @Test
    void tellsALineThatAsksToVerifySomething() {
        for (String line : List.of("check that the cart shows 1", "verify that the total is 12 €", "make sure the receipt is sent",
                "vérifie que le panier affiche 1", "vérifier que la salle est affichée", "assure-toi que le reçu est envoyé")) {
            assertTrue(ChatReader.asksToVerify(line), line);
        }
        for (String line : List.of("open the cart", "add the backpack to the cart", "ouvre le panier", "click Checkout", "click Confirm")) {
            assertFalse(ChatReader.asksToVerify(line), line);
        }
    }
}
