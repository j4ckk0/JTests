package org.jtools.jtests.core.build;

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

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.jtools.jtests.core.build.chat.ChangeOrAdd;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.ChatReader;
import org.jtools.jtests.core.build.chat.Questions;
import org.jtools.jtests.core.build.chat.StepNumbering;
import org.jtools.jtests.core.build.chat.StepWordsTest;
import org.jtools.jtests.core.plan.PlanStep;
import org.junit.jupiter.api.Test;

/**
 * What users say to the chat, and where each sentence goes with no model: the chat's own reading
 * ({@link ChatCommand#read}), then the steps named by their words numbered and read again ({@link StepNumbering}), else
 * the model reading a change, the chat asking whether it is a change or steps to add, or steps to add. The corpus,
 * {@code chat-corpus.tsv}, says what each sentence should do; each run writes every outcome to
 * {@code target/chat-corpus/report.tsv}. A case marked ok must pass, one marked gap must still fail — a gap that passes
 * is marked ok, so that the corpus says what the chat does.
 */
class ChatCorpusTest {

    /** A corpus, and the test its sentences are said to: its own steps, numbered from {@code first}. */
    record Corpus(String name, String resource, List<PlanStep> steps, int first) {}

    record Case(String id, String half, String status, String lang, String sentence, List<String> expected, String why) {}

    /** The corpora: a shop's test, its steps 2 to 7, no login; a library's, its steps 3 to 7 after the login. */
    static List<Corpus> corpora() throws Exception {
        return List.of(new Corpus("shop", "chat-corpus.tsv", StepWordsTest.shop(), 2), new Corpus("library", "chat-corpus-library.tsv", library(), 3),
                new Corpus("webmail", "chat-corpus-webmail.tsv", webmail(), 3), new Corpus("helpdesk", "chat-corpus-helpdesk.tsv", helpdesk(), 3),
                new Corpus("trains", "chat-corpus-trains.tsv", trains(), 3), new Corpus("recipes", "chat-corpus-recipes.tsv", recipes(), 2),
                new Corpus("concerts", "chat-corpus-concerts.tsv", concerts(), 3), new Corpus("bank", "chat-corpus-bank.tsv", bank(), 3),
                new Corpus("cars", "chat-corpus-cars.tsv", cars(), 3));
    }

    /**
     * A car-rental site's steps 3 to 11, after the login: the pick-up location and date typed, the search (checked), the
     * car chosen (checked), the child seat ticked, the driver's details, the driver's name, the booking (checked), log out.
     */
    static List<PlanStep> cars() throws Exception {
        return List.of(
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Pick-up location\"},\"value\":\"Lyon Part-Dieu\","
                        + "\"caption\":\"Enter the pick-up location Lyon Part-Dieu\"}", null),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Pick-up date\"},\"value\":\"14/04/2027\","
                        + "\"caption\":\"Enter the pick-up date 14/04/2027\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Search", "Search the cars"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"12 cars available\"},"
                        + "\"value\":\"12 cars available\",\"caption\":\"12 cars available\"}"),
                StepWordsTest.step(StepWordsTest.click("link", "Peugeot 208", "Choose the Peugeot 208"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"39 € a day\"},"
                        + "\"value\":\"39 € a day\",\"caption\":\"39 € a day\"}"),
                StepWordsTest.step("{\"action\":\"tick\",\"target\":{\"by\":\"role\",\"role\":\"checkbox\",\"name\":\"Child seat\"},"
                        + "\"caption\":\"Tick the child seat\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Continue", "Continue to the driver's details"), null),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Driver's name\"},\"value\":\"Marie Durand\","
                        + "\"caption\":\"Enter the driver's name Marie Durand\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Book now", "Book the car"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Booking confirmed\"},"
                        + "\"value\":\"Booking confirmed\",\"caption\":\"Booking confirmed\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /**
     * A museum's ticket site, steps 3 to 12, after the login: the exhibition searched, opened (checked), the date, the adults,
     * the audio guide, the tickets added to the order (checked), a promo code, the payment (checked), the tickets downloaded, log out.
     */
    static List<PlanStep> museum() throws Exception {
        return List.of(
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"searchbox\",\"name\":\"Search exhibitions\"},\"value\":\"Monet\","
                        + "\"caption\":\"Search for Monet\"}", null),
                StepWordsTest.step(StepWordsTest.click("link", "Water Lilies", "Open the exhibition Water Lilies"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Open until 30 June\"},"
                        + "\"value\":\"Open until 30 June\",\"caption\":\"Open until 30 June\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "18 May", "Choose the date 18 May"), null),
                StepWordsTest.step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Adults\"},\"value\":\"2\","
                        + "\"caption\":\"Choose 2 adults\"}", null),
                StepWordsTest.step("{\"action\":\"tick\",\"target\":{\"by\":\"role\",\"role\":\"checkbox\",\"name\":\"Audio guide\"},"
                        + "\"caption\":\"Tick the audio guide\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Add to order", "Add the tickets to the order"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Order total 34 €\"},"
                        + "\"value\":\"Order total 34 €\",\"caption\":\"Order total 34 €\"}"),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Promo code\"},\"value\":\"ART10\","
                        + "\"caption\":\"Enter the promo code ART10\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Pay", "Pay the order"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Payment accepted\"},"
                        + "\"value\":\"Payment accepted\",\"caption\":\"Payment accepted\"}"),
                StepWordsTest.step(StepWordsTest.click("link", "Download tickets", "Download the tickets"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /**
     * A vet clinic's steps 3 to 11, after the login: the clinic, the pet and the reason chosen, the free slots searched
     * (checked), a slot chosen (checked), a note typed, the SMS reminder ticked, the appointment confirmed (checked), log out.
     */
    static List<PlanStep> vet() throws Exception {
        return List.of(
                StepWordsTest.step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Clinic\"},\"value\":\"Lyon Croix-Rousse\","
                        + "\"caption\":\"Choose the clinic Lyon Croix-Rousse\"}", null),
                StepWordsTest.step(StepWordsTest.click("radio", "Moka", "Choose the pet Moka"), null),
                StepWordsTest.step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Reason\"},\"value\":\"Vaccination\","
                        + "\"caption\":\"Choose the reason Vaccination\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Search", "Search the free slots"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"5 slots free\"},"
                        + "\"value\":\"5 slots free\",\"caption\":\"5 slots free\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "12 May 10:30", "Choose the slot 12 May 10:30"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Dr Martin\"},"
                        + "\"value\":\"Dr Martin\",\"caption\":\"Dr Martin\"}"),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Note\"},\"value\":\"First visit since the move\","
                        + "\"caption\":\"Type the note \\\"First visit since the move\\\"\"}", null),
                StepWordsTest.step("{\"action\":\"tick\",\"target\":{\"by\":\"role\",\"role\":\"checkbox\",\"name\":\"Send me a reminder by SMS\"},"
                        + "\"caption\":\"Tick the SMS reminder\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Confirm", "Confirm the appointment"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Appointment booked\"},"
                        + "\"value\":\"Appointment booked\",\"caption\":\"Appointment booked\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /**
     * An online bank's steps 3 to 11, after the login: the current account (checked), a new transfer, the payee, the
     * amount, the reference, the summary (checked), the transfer confirmed, the recent transactions (checked), log out.
     */
    static List<PlanStep> bank() throws Exception {
        return List.of(
                StepWordsTest.step(StepWordsTest.click("link", "Current account", "Open the Current account"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Balance\"},"
                        + "\"value\":\"Balance\",\"caption\":\"Balance\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "New transfer", "Start a new transfer"), null),
                StepWordsTest.step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Payee\"},\"value\":\"Flat 4B rent\","
                        + "\"caption\":\"Choose the payee Flat 4B rent\"}", null),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Amount\"},\"value\":\"250\","
                        + "\"caption\":\"Enter the amount 250\"}", null),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Reference\"},\"value\":\"March rent\","
                        + "\"caption\":\"Enter the reference March rent\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Continue", "Continue to the summary"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Check your transfer\"},"
                        + "\"value\":\"Check your transfer\",\"caption\":\"Check your transfer\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "Confirm the transfer", "Confirm the transfer"), null),
                StepWordsTest.step(StepWordsTest.click("link", "Recent transactions", "Open the recent transactions"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"March rent\"},"
                        + "\"value\":\"March rent\",\"caption\":\"March rent\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /**
     * A concert-ticket site's steps 3 to 10, after the login: the search, the concert (checked), 2 tickets, the balcony,
     * the basket filled (checked), opened, paid (checked), log out.
     */
    static List<PlanStep> concerts() throws Exception {
        return List.of(
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"searchbox\",\"name\":\"Search concerts\"},\"value\":\"jazz\","
                        + "\"caption\":\"Search for jazz\"}", null),
                StepWordsTest.step(StepWordsTest.click("link", "Jazz at the Docks", "Open the concert Jazz at the Docks"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Friday 20:30\"},"
                        + "\"value\":\"Friday 20:30\",\"caption\":\"Friday 20:30\"}"),
                StepWordsTest.step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Tickets\"},\"value\":\"2\","
                        + "\"caption\":\"Choose 2 tickets\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Balcony", "Choose the Balcony seats"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Add to basket", "Add the tickets to the basket"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"2 tickets in your basket\"},"
                        + "\"value\":\"2 tickets in your basket\",\"caption\":\"2 tickets in your basket\"}"),
                StepWordsTest.step(StepWordsTest.click("link", "Basket", "Open the basket"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Pay", "Pay with the saved card"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Payment accepted\"},"
                        + "\"value\":\"Payment accepted\",\"caption\":\"Payment accepted\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /** A recipe site's steps 2 to 8, no login: the search, the recipe, 6 servings, the shopping list filled (checked), opened, tomatoes ticked, cleared (checked). */
    static List<PlanStep> recipes() throws Exception {
        return List.of(
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"searchbox\",\"name\":\"Search recipes\"},\"value\":\"lasagne\","
                        + "\"caption\":\"Search for lasagne\"}", null),
                StepWordsTest.step(StepWordsTest.click("link", "Vegetable lasagne", "Open the recipe Vegetable lasagne"), null),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"spinbutton\",\"name\":\"Servings\"},\"value\":\"6\","
                        + "\"caption\":\"Set the servings to 6\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Add to shopping list", "Add the ingredients to the shopping list"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"9 items added\"},"
                        + "\"value\":\"9 items added\",\"caption\":\"9 items added\"}"),
                StepWordsTest.step(StepWordsTest.click("link", "Shopping list", "Open the shopping list"), null),
                StepWordsTest.step("{\"action\":\"tick\",\"target\":{\"by\":\"role\",\"role\":\"checkbox\",\"name\":\"Tomatoes\"},"
                        + "\"caption\":\"Tick Tomatoes on the list\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Clear the list", "Clear the list"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Your list is empty\"},"
                        + "\"value\":\"Your list is empty\",\"caption\":\"Your list is empty\"}"));
    }

    /** A train booking's steps 3 to 9: from, to, the date, the search (checked), the 08:04 train, paid (checked), log out. */
    static List<PlanStep> trains() throws Exception {
        return List.of(
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"From\"},\"value\":\"Lyon Part-Dieu\","
                        + "\"caption\":\"Type the departure station Lyon Part-Dieu\"}", null),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"To\"},\"value\":\"Paris Gare de Lyon\","
                        + "\"caption\":\"Type the arrival station Paris Gare de Lyon\"}", null),
                StepWordsTest.step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Date\"},\"value\":\"12 March\","
                        + "\"caption\":\"Choose the date 12 March\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Search", "Search the trains"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"3 trains found\"},"
                        + "\"value\":\"3 trains found\",\"caption\":\"3 trains found\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "08:04", "Choose the 08:04 train"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Pay", "Pay with the saved card"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Booking confirmed\"},"
                        + "\"value\":\"Booking confirmed\",\"caption\":\"Booking confirmed\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /** A helpdesk's steps 3 to 8: a new ticket, its title, its category, submitted (checked), my tickets, log out. */
    static List<PlanStep> helpdesk() throws Exception {
        return List.of(
                StepWordsTest.step(StepWordsTest.click("link", "New ticket", "Open New ticket"), null),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Title\"},\"value\":\"Printer jammed\","
                        + "\"caption\":\"Type the title Printer jammed\"}", null),
                StepWordsTest.step("{\"action\":\"select\",\"target\":{\"by\":\"role\",\"role\":\"combobox\",\"name\":\"Category\"},\"value\":\"Hardware\","
                        + "\"caption\":\"Choose the category Hardware\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Submit", "Submit the ticket"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Ticket created\"},"
                        + "\"value\":\"Ticket created\",\"caption\":\"Ticket created\"}"),
                StepWordsTest.step(StepWordsTest.click("link", "My tickets", "Open My tickets"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /** A webmail's steps 3 to 7: open the inbox, Bob's email, the reply written, sent (checked), log out. */
    static List<PlanStep> webmail() throws Exception {
        return List.of(
                StepWordsTest.step(StepWordsTest.click("link", "Inbox", "Open the inbox"), null),
                StepWordsTest.step(StepWordsTest.click("link", "Lunch on Friday", "Open the email Lunch on Friday from Bob"), null),
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"textbox\",\"name\":\"Reply\"},\"value\":\"See you there\","
                        + "\"caption\":\"Write the reply See you there\"}", null),
                StepWordsTest.step(StepWordsTest.click("button", "Send", "Send the reply"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Message sent\"},"
                        + "\"value\":\"Message sent\",\"caption\":\"Message sent\"}"),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /** A library's steps 3 to 7: search for Dune, open it, borrow it (checked), open the loans, log out. */
    static List<PlanStep> library() throws Exception {
        return List.of(
                StepWordsTest.step("{\"action\":\"fill\",\"target\":{\"by\":\"role\",\"role\":\"searchbox\",\"name\":\"Search\"},\"value\":\"Dune\","
                        + "\"caption\":\"Search for Dune\"}", null),
                StepWordsTest.step(StepWordsTest.click("link", "Dune", "Open the book Dune"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Borrow", "Borrow the book"),
                        "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Borrowed until 12 January\"},"
                        + "\"value\":\"Borrowed until 12 January\",\"caption\":\"Borrowed until 12 January\"}"),
                StepWordsTest.step(StepWordsTest.click("link", "My loans", "Open my loans"), null),
                StepWordsTest.step(StepWordsTest.click("button", "Log out", "Log out"), null));
    }

    /** Where a sentence goes: {@code route} own, words (own once its steps are numbered), edit, ask, build or question. */
    record Outcome(String route, String got, String asked) {}

    @Test
    void everySentenceGoesWhereTheCorpusSays() throws Exception {
        List<String> report = new ArrayList<>();
        report.add("id\thalf\tstatus\tlang\tpass\troute\tgot\texpected\tsentence\tmodel asked\tsaid (en)\tsaid (fr)");
        List<String> broken = new ArrayList<>();
        TreeMap<String, int[]> counts = new TreeMap<>();
        for (Corpus corpus : corpora()) for (Case one : corpus(corpus.resource())) {
            List<PlanStep> steps = corpus.steps();
            Outcome outcome = outcome(one.sentence(), steps, corpus.first());
            int last = corpus.first() + steps.size() - 1;
            boolean pass = one.expected().stream().anyMatch(expected -> expected.equals("none") ? none(outcome, corpus.steps(), corpus.first())
                    : matches(expected, outcome) || sameOrder(expected, outcome.got(), corpus.first(), last));
            ChatCommand read = command(one.sentence(), steps, corpus.first());
            report.add(String.join("\t", one.id(), one.half(), one.status(), one.lang(), pass ? "pass" : "FAIL", outcome.route(), outcome.got(),
                    String.join(" | ", one.expected()), one.sentence(), outcome.asked(),
                    read == null ? "" : read.said().english(), read == null ? "" : read.said().in(Locale.FRENCH)));
            if (!one.status().equals("decide")) {
                int[] count = counts.computeIfAbsent(corpus.name() + " " + one.half() + " " + one.lang(), key -> new int[2]);
                count[0] += pass ? 1 : 0;
                count[1]++;
            }
            if (one.status().equals("ok") && !pass) broken.add(one.id() + " no longer passes: " + one.sentence() + " → " + outcome);
            if (one.status().equals("gap") && pass) broken.add(one.id() + " passes now: mark it ok — " + one.sentence());
        }
        // beside the test classes, in the module's target, wherever the build runs from
        Path out = Path.of(ChatCorpusTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).resolveSibling("chat-corpus");
        Files.createDirectories(out);
        Files.write(out.resolve("report.tsv"), report, StandardCharsets.UTF_8);
        System.out.println("chat corpus: " + counts.entrySet().stream().map(entry -> entry.getKey() + " " + entry.getValue()[0] + "/" + entry.getValue()[1])
                .collect(Collectors.joining(", ")));
        assertEquals(List.of(), broken, "the corpus says what the chat does");
    }

    @Test
    void countsAReorderThatLeavesTheStepsInTheOrderExpected() {
        assertTrue(sameOrder("move 10 after 4", "move 10 before 5", 3, 11));
        assertTrue(sameOrder("moveToStart 7", "move 7 before 3", 3, 11));
        assertTrue(sameOrder("moveToEnd 4", "move 4 after 11", 3, 11));
        assertTrue(sameOrder("swap 3 10", "swap 10 3", 3, 11));
        assertTrue(sameOrder("swap 8 9", "move 9 before 8", 3, 11), "two steps side by side swapped: one moved past the other");
        assertTrue(sameOrder("move 6,7 before 5", "move 5 after 7", 3, 11));
        assertEquals(false, sameOrder("move 10 after 4", "move 10 before 4", 3, 11));
        assertEquals(false, sameOrder("move 5 after 7", "move 5 after 6", 3, 11));
        assertEquals(false, sameOrder("move 10 after 4", "move 12 after 4", 3, 11), "no step 12");
        assertEquals(false, sameOrder("remove 3", "remove 3", 3, 11), "no reorder: matches weighs it");
    }

    @Test
    void theCorpusIsWellFormed() throws Exception {
        List<Case> cases = new ArrayList<>();
        for (Corpus corpus : corpora()) cases.addAll(corpus(corpus.resource()));
        assertTrue(cases.size() > 300, "read whole: " + cases.size());
        assertEquals(cases.size(), cases.stream().map(Case::id).distinct().count(), "each id once");
        for (Case one : cases) {
            assertTrue(List.of("tune", "held").contains(one.half()), one.id());
            assertTrue(List.of("ok", "gap", "decide", "new").contains(one.status()), one.id());
            assertTrue(List.of("en", "fr").contains(one.lang()), one.id());
            for (String expected : one.expected()) {
                assertTrue(expected.matches("build|ask|edit|question|decide|talk|none|showYou|done|yes|no|undo|redo|show|loginByHand|explain \\d+|removeLast \\d+|removeAfter \\d+"
                        + "|(?:remove|dropCheck|duplicate|moveToStart|moveToEnd) \\d+(?:,\\d+)*|move \\d+(?:,\\d+)* (?:before|after) \\d+|swap \\d+ \\d+"
                        + "|(?:insert \\d+ (?:before|after)|insertStart|expect \\d+|rename \\d+|change \\d+|several): .+|replace .+ -> .+"), one.id() + ": " + expected);
            }
        }
    }

    /** The corpus, its comments left out. */
    static List<Case> corpus(String resource) throws Exception {
        List<Case> cases = new ArrayList<>();
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                ChatCorpusTest.class.getResourceAsStream(resource), StandardCharsets.UTF_8))) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] field = line.split("\t", -1);
                if (field.length != 7) throw new IllegalArgumentException("7 fields: " + line);
                cases.add(new Case(field[0], field[1], field[2], field[3], field[4], List.of(field[5].split("\\s+\\|\\s+")), field[6]));
            }
        }
        return cases;
    }

    /** Where the chat sends the sentence, as Conversation and TestBuilder decide, with no model. */
    static Outcome outcome(String sentence, List<PlanStep> steps, int first) {
        ChatCommand read = ChatCommand.read(sentence);
        return switch (read) {
            // a question about the site or JTests: never built, offered to the chat's Ask a question
            case ChatCommand.Build build when Questions.isQuestion(build.request()) -> new Outcome("question", "", "");
            case ChatCommand.Build build -> new Outcome(ChangeOrAdd.mayBeAChange(build.request(), steps) ? "ask" : "build", "", "");
            case ChatCommand.Unclear unclear -> unclear(sentence, steps, first);
            default -> new Outcome("own", shown(read), "");
        };
    }

    /**
     * Where the chat sends a sentence it cannot read by itself — or one the user, asked, said is a change: a question
     * about a step, steps it numbers by their words, else the model.
     */
    static Outcome unclear(String sentence, List<PlanStep> steps, int first) {
        Optional<ChatCommand> question = StepNumbering.question(sentence, steps, first);
        if (question.isPresent()) return new Outcome("words", shown(question.get()), "");
        StepNumbering.Numbering numbering = StepNumbering.numbering(sentence, steps, first);
        Optional<ChatCommand> own = StepNumbering.readNumbered(numbering.text());
        if (own.isPresent()) return new Outcome("words", shown(own.get()), numbering.text());
        return new Outcome("edit", "", numbering.text().isEmpty() || numbering.partial() ? sentence : numbering.text());
    }

    /** The command the chat reads by itself, null when it reads none. */
    private static ChatCommand command(String sentence, List<PlanStep> steps, int first) {
        ChatCommand read = ChatCommand.read(sentence);
        if (read instanceof ChatCommand.Unclear) {
            return StepNumbering.readNumbered(StepNumbering.numbering(sentence, steps, first).text()).orElse(null);
        }
        return read instanceof ChatCommand.Build ? null : read;
    }

    /**
     * No edit and no command, as the helpdesk's set says it: small talk, or a change of the steps before the test's own
     * — the site's opening, its login — or past its last, a step moved next to one past it, or a check dropped from
     * steps that have none, which the chat refuses.
     */
    static boolean none(Outcome outcome, List<PlanStep> steps, int first) {
        if (outcome.got().equals("talk")) return true;
        int last = first + steps.size() - 1;
        java.util.regex.Matcher numbers = java.util.regex.Pattern.compile("^(\\w+) (\\d+(?:,\\d+)*)(?: (?:before|after) (\\d+))?").matcher(outcome.got());
        if (!numbers.find()) return false;
        List<Integer> named = java.util.Arrays.stream(numbers.group(2).split(",")).map(Integer::parseInt).toList();
        if (named.stream().allMatch(number -> number < first || number > last)) return true;
        if (numbers.group(3) != null && Integer.parseInt(numbers.group(3)) > last) return true;
        return numbers.group(1).equals("dropCheck") && named.stream().allMatch(number -> number >= first && number <= last
                && steps.get(number - first).expected() == null);
    }

    /** Whether an expected outcome is the one the chat came to. */
    /**
     * Whether two reorders of steps {@code first} to {@code last} leave them in the same order: "move 10 before 5" is
     * "move 10 after 4", "moveToStart 7" is "move 7 before 3", "swap 3 10" is "swap 10 3". Never true of anything else.
     */
    static boolean sameOrder(String expected, String got, int first, int last) {
        List<Integer> want = reordered(expected, first, last), done = reordered(got, first, last);
        return want != null && want.equals(done);
    }

    /** The steps' order after a move, a move to an edge or a swap; null for any other edit, or one naming no such step. */
    private static List<Integer> reordered(String edit, int first, int last) {
        java.util.regex.Matcher move = java.util.regex.Pattern.compile("^(move|moveToStart|moveToEnd|swap) (\\d+(?:,\\d+)*)(?: (before|after) (\\d+)| (\\d+))?$").matcher(edit.strip());
        if (!move.matches()) return null;
        List<Integer> order = new ArrayList<>(java.util.stream.IntStream.rangeClosed(first, last).boxed().toList());
        List<Integer> moved = java.util.Arrays.stream(move.group(2).split(",")).map(Integer::parseInt).toList();
        if (!order.containsAll(moved)) return null;
        switch (move.group(1)) {
            case "swap" -> {
                if (moved.size() != 1 || move.group(5) == null) return null;
                int a = order.indexOf(moved.getFirst()), b = order.indexOf(Integer.parseInt(move.group(5)));
                if (b < 0) return null;
                java.util.Collections.swap(order, a, b);
            }
            case "moveToStart", "moveToEnd" -> {
                if (move.group(3) != null || move.group(5) != null) return null;
                order.removeAll(moved);
                order.addAll(move.group(1).equals("moveToStart") ? 0 : order.size(), moved);
            }
            default -> {
                if (move.group(3) == null) return null;
                int target = Integer.parseInt(move.group(4));
                if (moved.contains(target) || !order.contains(target)) return null;
                order.removeAll(moved);
                order.addAll(order.indexOf(target) + (move.group(3).equals("after") ? 1 : 0), moved);
            }
        }
        return order;
    }

    static boolean matches(String expected, Outcome outcome) {
        if (List.of("build", "ask", "edit", "question").contains(expected)) return expected.equals(outcome.route());
        if (outcome.got().isEmpty()) return false;
        // several edits: each in its turn, its text * or the same
        if (expected.startsWith("several: ") && outcome.got().startsWith("several: ")) {
            String[] want = expected.substring(9).split(" ; "), got = outcome.got().substring(9).split(" ; ");
            if (want.length != got.length) return false;
            for (int i = 0; i < want.length; i++) if (!matches(want[i].strip(), new Outcome(outcome.route(), got[i].strip(), outcome.asked()))) return false;
            return true;
        }
        int colon = expected.indexOf(": ");
        if (colon < 0) return expected.equals(outcome.got());
        int gotColon = outcome.got().indexOf(": ");
        if (gotColon < 0 || !expected.substring(0, colon).equals(outcome.got().substring(0, gotColon))) return false;
        String text = expected.substring(colon + 2).strip(), got = outcome.got().substring(gotColon + 2).strip();
        return text.equals("*") ? !got.isEmpty() : plain(text).equals(plain(got));
    }

    private static String plain(String text) {
        return ChatReader.straightApostrophes(text).toLowerCase(Locale.ROOT).replaceAll("^[\"“”«»'\\s]+|[\"“”«»'\\s.!?]+$", "");
    }

    /** A command in the corpus' notation. */
    static String shown(ChatCommand command) {
        return switch (command) {
            case ChatCommand.Remove remove -> "remove " + listed(remove.numbers());
            case ChatCommand.RemoveLast last -> "removeLast " + last.count();
            case ChatCommand.RemoveAfter after -> "removeAfter " + after.number();
            case ChatCommand.Move move -> "move " + listed(move.numbers()) + (move.before() ? " before " : " after ") + move.target();
            case ChatCommand.MoveToEdge edge -> (edge.start() ? "moveToStart " : "moveToEnd ") + listed(edge.numbers());
            case ChatCommand.Swap swap -> "swap " + swap.first() + " " + swap.second();
            case ChatCommand.Insert insert -> insert.number() == ChatCommand.Insert.START ? "insertStart: " + insert.request()
                    : "insert " + insert.number() + (insert.before() ? " before: " : " after: ") + insert.request();
            case ChatCommand.Expect expect -> "expect " + expect.number() + ": " + expect.request();
            case ChatCommand.DropCheck drop -> "dropCheck " + listed(drop.numbers());
            case ChatCommand.Duplicate duplicate -> "duplicate " + listed(duplicate.numbers());
            case ChatCommand.ReplaceValue replace -> "replace " + replace.from() + " -> " + replace.to();
            case ChatCommand.ShowSteps show -> "show";
            case ChatCommand.Talk talk -> "talk";
            case ChatCommand.Ask ask -> "question";
            case ChatCommand.ShowYou show -> "showYou";
            case ChatCommand.DoneShowing done -> "done";
            case ChatCommand.Explain explain -> "explain " + explain.number();
            case ChatCommand.LoginByHand login -> "loginByHand";
            case ChatCommand.Rename rename -> "rename " + rename.number() + ": " + rename.caption();
            case ChatCommand.Change change -> "change " + change.number() + ": " + change.instruction();
            case ChatCommand.Yes yes -> "yes";
            case ChatCommand.No no -> "no";
            case ChatCommand.Undo undo -> "undo";
            case ChatCommand.Redo redo -> "redo";
            case ChatCommand.Several several -> "several: " + several.edits().stream().map(ChatCorpusTest::shown).collect(java.util.stream.Collectors.joining(" ; "));
            case ChatCommand.Build build -> "build";
            case ChatCommand.Unclear unclear -> "unclear";
        };
    }

    private static String listed(List<Integer> numbers) {
        return numbers.stream().map(String::valueOf).collect(Collectors.joining(","));
    }
}
