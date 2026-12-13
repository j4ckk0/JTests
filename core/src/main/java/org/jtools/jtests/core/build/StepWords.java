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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * A check, with no model, of the steps a model read in a sentence that names them by their words: "remove the payment
 * step". A small model often takes the neighbouring step; when a step it named has none of the sentence's words while
 * other steps have some, the chat says so before the user's yes. The words tests use most count in English and in
 * French alike (SAME_WORDS). It says nothing when no step has the sentence's words, and nothing for a sentence that
 * gives step numbers or names a step by its place: "the first step", "the last 2 steps", "la deuxième étape".
 */
final class StepWords {

    /**
     * The words that name no step: the edits' verbs, the words for steps and places, in English and in French, written
     * without their accents.
     */
    private static final Set<String> NOT_NAMES = Set.of(
            "the", "and", "step", "steps", "that", "which", "this", "those", "these", "with", "after", "before", "then", "from",
            "into", "for", "its", "them", "one", "ones", "about", "instead", "should", "please", "also", "too", "where", "what",
            "remove", "delete", "drop", "get", "rid", "move", "put", "swap", "exchange", "rename", "call", "change", "insert", "add",
            "duplicate", "repeat", "copy", "check", "checks", "checking", "stop", "need", "anymore", "every", "all", "each",
            "first", "last", "second", "third", "next", "previous", "start", "end", "beginning", "twice", "right", "again",
            "two", "three", "four", "five", "deux", "trois", "quatre", "cinq",
            "etape", "etapes", "les", "des", "une", "qui", "que", "avec", "apres", "avant", "puis", "pour", "dans", "sur",
            "supprime", "supprimer", "enleve", "enlever", "retire", "retirer", "deplace", "deplacer", "mets", "mettre",
            "echange", "inverse", "renomme", "renommer", "appelle", "modifie", "modifier", "insere", "ajoute", "ajouter",
            "duplique", "repete", "copie", "verifie", "verifier", "verification", "plus", "premiere", "premier", "derniere",
            "dernier", "debut", "fin", "chaque", "toutes", "tous", "fois", "encore");

    private static final Pattern WORD = Pattern.compile("\\p{L}+");
    /**
     * The words tests use most, in English and in French, written without accents: a word of one stands for the
     * others, so that "supprime l'étape du paiement" finds the step "Pay". A stem of five letters or more stands for
     * the words it begins, a shorter one for itself only: "nom" is not "nombre".
     */
    private static final List<List<String>> SAME_WORDS = List.of(
            List.of("pay", "paid", "paying", "payment", "paiement", "payer", "paye", "regle", "reglement"),
            List.of("cart", "basket", "panier"),
            List.of("search", "recherch", "cherche", "chercher"),
            List.of("name", "nom"),
            List.of("receipt", "recu", "facture", "invoice"),
            List.of("room", "rooms", "chambre"),
            List.of("night", "nights", "nuit", "nuits"),
            List.of("arrival", "arrive", "arrivee"),
            List.of("login", "log", "connexion", "connecter", "connecte"),
            List.of("logout", "deconnexion", "deconnecter", "deconnecte"),
            List.of("order", "orders", "commande", "commander"),
            List.of("book", "books", "livre", "livres"),
            List.of("borrow", "emprunt"),
            List.of("loan", "loans", "pret", "prets"),
            List.of("save", "saved", "enregistr", "sauvegard"),
            List.of("confirm", "confirmation"),
            List.of("download", "telecharg"),
            List.of("open", "opens", "opening", "opened", "ouvre", "ouvrir", "ouvert", "ouverte", "ouverture"),
            List.of("product", "produit"),
            List.of("item", "items", "article", "articles"),
            List.of("price", "prix", "tarif"),
            List.of("home", "accueil"),
            List.of("account", "compte"),
            List.of("profile", "profil"),
            List.of("password", "motdepasse"),
            List.of("user", "username", "utilisateur"),
            List.of("inventory", "inventaire", "stock"),
            List.of("checkout", "caisse"),
            List.of("bag", "backpack", "sac"),
            List.of("total", "montant"),
            List.of("delivery", "shipping", "livraison"),
            List.of("address", "adresse"));
    /** A step named by its place, which the model reads from the list, not from the step's words. */
    private static final Pattern BY_PLACE = Pattern.compile("(?U)(?<!\\p{L})(?:first|second|third|fourth|fifth|last|next|previous"
            + "|premi[eè]re?s?|deuxi[eè]mes?|seconde?s?|troisi[eè]mes?|quatri[eè]mes?|cinqui[eè]mes?|derni[eè]re?s?|suivante?s?|pr[ée]c[ée]dente?s?)"
            + "\\s+(?:\\d+\\s+|\\p{L}+\\s+)?(?:steps?|[ée]tapes?|one)(?!\\p{L})");

    private StepWords() {
    }

    /**
     * Why the steps named may not be those the user meant: "Step 6 has none of your words, step 7 (Pay) has", or
     * "Step 6 (Go to the checkout) has none of your words"; empty when every step named has some of them, or when the
     * sentence's words name no step at all.
     *
     * @param sentence what the user wrote; what follows a colon is new words — a new name, what to do —, not a step's
     * @param steps    the test's own steps
     * @param first    the number of the first of them
     * @param named    the numbers of the steps the model read in it
     */
    static String doubt(String sentence, List<PlanStep> steps, int first, List<Integer> named) {
        if (named.isEmpty() || sentence.matches("(?s).*\\d.*") || BY_PLACE.matcher(sentence.toLowerCase(Locale.ROOT)).find()) return "";
        int colon = sentence.indexOf(':');
        List<String> asked = words(colon < 0 ? sentence : sentence.substring(0, colon));
        if (asked.isEmpty()) return "";
        List<Integer> without = new ArrayList<>();
        List<Integer> others = new ArrayList<>();
        boolean anyHas = false;
        for (int i = 0; i < steps.size(); i++) {
            int number = first + i;
            boolean has = shares(asked, words(text(steps.get(i))));
            anyHas |= has;
            if (named.contains(number) && !has) without.add(number);
            if (!named.contains(number) && has) others.add(number);
        }
        if (!anyHas || without.isEmpty()) return "";
        String doubtful = (without.size() == 1 ? "Step " : "Steps ") + joined(without);
        if (others.isEmpty()) {
            return doubtful + " (" + captions(steps, first, without) + ") " + (without.size() == 1 ? "has" : "have") + " none of your words.";
        }
        return doubtful + (without.size() == 1 ? " has" : " have") + " none of your words, " + (others.size() == 1 ? "step " : "steps ")
                + joined(others) + " (" + captions(steps, first, others) + ") " + (others.size() == 1 ? "has" : "have")
                + ": if you meant " + (others.size() == 1 ? "it" : "them") + ", say “no”, then name the steps by their numbers.";
    }

    /**
     * Whether these words name a step of the test: one step has {@code atLeast} of them — or all of them, when there
     * are fewer —, "opening my loans" and "Open my loans".
     */
    static boolean namesAStep(String text, List<PlanStep> steps, int atLeast) {
        List<List<String>> asked = wordsEach(text);
        if (asked.isEmpty()) return false;
        int needed = Math.min(atLeast, asked.size());
        return steps.stream().anyMatch(step -> {
            List<String> stepWords = words(text(step));
            return asked.stream().filter(one -> shares(one, stepWords)).count() >= needed;
        });
    }

    /** "before" or "after" a step, and the words that name it: "after the name step", "avant la date d'arrivée". */
    private static final Pattern PLACE = Pattern.compile("(?U)(?<!\\p{L})(before|after|avant|apr[eè]s)\\s+([^,.;:\\n]+)");

    /**
     * Why the place a model read may be the other side of the step the user named: "Your sentence says after step 7
     * (Type the guest's name), and I read before it", for a step inserted or moved. The step is the one the words after
     * "before" or "after" name best, alone; empty when the sentence says neither, both, or names no step alone.
     */
    static String placeDoubt(String sentence, List<PlanStep> steps, int first, ChatCommand read) {
        int colon = sentence.indexOf(':');
        String lower = (colon < 0 ? sentence : sentence.substring(0, colon)).toLowerCase(Locale.ROOT);
        Matcher place = PLACE.matcher(lower);
        if (!place.find()) return "";
        boolean saidBefore = place.group(1).equals("before") || place.group(1).equals("avant");
        String words = place.group(2);
        if (place.find()) return "";
        int named = namedBest(words, steps);
        if (named < 0) return "";
        int number = first + named;
        boolean readBefore;
        switch (read) {
            case ChatCommand.Insert insert when insert.number() == number -> readBefore = insert.before();
            case ChatCommand.Insert insert when !saidBefore && insert.before() && insert.number() == number + 1 -> { return ""; }
            case ChatCommand.Insert insert when saidBefore && !insert.before() && insert.number() == number - 1 -> { return ""; }
            case ChatCommand.Move move when move.target() == number -> readBefore = move.before();
            default -> { return ""; }
        }
        if (readBefore == saidBefore) return "";
        return "Your sentence says " + (saidBefore ? "before" : "after") + " step " + number + " (" + captions(steps, first, List.of(number))
                + "), and I read " + (readBefore ? "before" : "after") + " it: if that is not what you meant, say “no”, then say it with the step numbers.";
    }

    /** A word that may stand in a step's name: never one that joins or places it. */
    private static final String NAME_WORD = "(?!(?:before|after|and|or|of|to|the|with|then|instead|first|last)(?![\\p{L}'’-]))[\\p{L}'’-]+";
    /** Where the words of "the step that…" or "l'étape du…" end: a word that places, joins or goes on, or a mark. */
    private static final String NAME_END = "(?=\\s+(?:before|after|and|to|with|then|instead|first|last|avant|apr[eè]s|et|au|à|en|puis|par)(?![\\p{L}])|\\s*[,.;:!?]|\\s*$)";
    /** "the payment step", "the sent folder step": one to three words before "step" — never "steps", several. */
    private static final Pattern THE_X_STEP = Pattern.compile("(?U)(?<!\\p{L})the\\s+((?:" + NAME_WORD + "\\s+){1,3})step(?![\\p{L}])");
    /** "the step that opens the cart", "the step which saves the date". */
    private static final Pattern THE_STEP_THAT = Pattern.compile("(?U)(?<!\\p{L})the\\s+step\\s+(?:that|which)\\s+(.+?)" + NAME_END);
    /** "l'étape du paiement", "l'étape de l'objet", "l'étape d'envoi", "l'étape qui emprunte" — never "les étapes". */
    private static final Pattern L_ETAPE = Pattern.compile("(?U)(?<!\\p{L})l['’]\\s?[ée]tape\\s+(?:du|de\\s+la|de\\s+l['’]|des|de|d['’]|qui)\\s*(.+?)" + NAME_END);

    /** Where the words of several steps end: as a step's name does, but a name joined by "and" goes on. */
    private static final String NAMES_END = "(?=\\s+(?:before|after|to|with|then|instead|first|last|avant|apr[eè]s|au|à|en|puis|par)(?![\\p{L}])|\\s*[,.;:!?]|\\s*$)";
    /** "the steps about the cart", "the steps that type and save the return date", "the steps of the checkout and the payment". */
    private static final Pattern THE_STEPS_ABOUT = Pattern.compile("(?U)(?<!\\p{L})the\\s+steps\\s+(?:about|of|for|with|that|which|on)\\s+(.+?)" + NAMES_END);
    /** "the cart steps", "the checkout and payment steps". */
    private static final Pattern THE_X_STEPS = Pattern.compile("(?U)(?<!\\p{L})the\\s+((?:" + NAME_WORD + "\\s+|and\\s+){1,4})steps(?![\\p{L}])");
    /** "les étapes du panier", "les étapes qui tapent et enregistrent la date". */
    private static final Pattern LES_ETAPES = Pattern.compile("(?U)(?<!\\p{L})les\\s+[ée]tapes\\s+(?:du|de\\s+la|de\\s+l['’]|des|de|d['’]|qui|sur)\\s*(.+?)" + NAMES_END);

    /** The step a place names, not as "the … step": what follows "before" or "after", to the clause's end. */
    private static final Pattern PLACE_TARGET = Pattern.compile("(?U)(?<!\\p{L})(before|after|avant|apr[eè]s)\\s+"
            + "(?!(?:the\\s+)?(?:steps?|every|each|all)(?![\\p{L}])|l['’]\\s?[ée]tapes?|les\\s+[ée]tapes|chaque|toutes?(?![\\p{L}])|\\d)(.+?)" + NAME_END);
    /**
     * A check no longer wanted, the whole sentence: "no need to check the loan anymore", "stop checking the book page",
     * "don't check the sent folder", "ne vérifie plus la page du livre", and what names it.
     */
    private static final Pattern NO_CHECK = Pattern.compile("(?U)(?:please\\s+)?(?:no\\s+need\\s+to\\s+check|stop\\s+checking|no\\s+longer\\s+check"
            + "|(?:don't|dont|do\\s+not)\\s+check|ne\\s+v[ée]rifie[sz]?\\s+(?:plus|pas)|ne\\s+(?:plus|pas)\\s+v[ée]rifier|arr[eê]te[sz]?\\s+de\\s+v[ée]rifier)"
            + "\\s+(?:that\\s+|whether\\s+|que\\s+|qu'|si\\s+)?(.+?)(?:\\s+any\\s?more|\\s+anymore)?\\s*[.!]?");

    /**
     * The sentence with each step it names by its words — "the payment step", "the step that opens the cart",
     * "l'étape du paiement", or after "before" or "after": "after the borrowing" — named by its number instead, when
     * those words name one step alone: "remove step 7", "supprime l'étape 7", "after step 5". Steps named together —
     * "the steps about the cart", "les étapes du panier" — are every step that has the words: "remove steps 3 to 5". A check no longer
     * wanted, named by the words of its step or its own, is the chat's form: "drop the check of step 9". What follows
     * a colon, a new name or request, is kept as it is. Empty when it names no step so: the sentence is then read as
     * it was said.
     */
    static String numbered(String sentence, List<PlanStep> steps, int first) {
        return numbering(sentence, steps, first).text();
    }

    /** A sentence {@link #numbered}, and whether some step it names by words was left so: two steps have them. */
    record Numbering(String text, boolean partial) {}

    static Numbering numbering(String sentence, List<PlanStep> steps, int first) {
        // a check no longer wanted, named by its step's words or its own: the chat's form for dropping it
        Matcher noCheck = NO_CHECK.matcher(sentence.strip().toLowerCase(Locale.ROOT).replace('’', '\''));
        if (noCheck.matches()) {
            int named = namedBest(noCheck.group(1), steps);
            return new Numbering(named < 0 ? "" : "drop the check of step " + (first + named), false);
        }
        int colon = sentence.indexOf(':');
        String head = colon < 0 ? sentence : sentence.substring(0, colon), tail = colon < 0 ? "" : sentence.substring(colon);
        String lower = head.toLowerCase(Locale.ROOT);
        if (lower.length() != head.length()) return new Numbering("", false);
        boolean partial = false;
        // the spans named, each with its replacement, found by every pattern, then put in the sentence's order
        List<int[]> spans = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Pattern pattern : List.of(THE_STEP_THAT, THE_X_STEP, L_ETAPE)) {
            Matcher found = pattern.matcher(lower);
            while (found.find()) {
                int start = found.start(), end = pattern == THE_X_STEP ? found.end() : found.end(1);
                if (spans.stream().anyMatch(span -> start < span[1] && span[0] < end)) continue;
                String words = found.group(1);
                if (BY_PLACE.matcher(words).find()) continue;
                int named = namedBest(words, steps);
                if (named < 0) {
                    partial |= !words(words).isEmpty();
                    continue;
                }
                spans.add(new int[] {start, end});
                names.add((pattern == L_ETAPE ? "l'étape " : "step ") + (first + named));
            }
        }
        // several steps named by their words: every step that has them, each name joined by "and" finding one
        for (Pattern pattern : List.of(THE_STEPS_ABOUT, THE_X_STEPS, LES_ETAPES)) {
            Matcher found = pattern.matcher(lower);
            while (found.find()) {
                int start = found.start(), end = pattern == THE_X_STEPS ? found.end() : found.end(1);
                if (spans.stream().anyMatch(span -> start < span[1] && span[0] < end)) continue;
                String words = found.group(1);
                if (BY_PLACE.matcher(words).find() || words(words).isEmpty()) continue;
                List<Integer> named = namedAll(words, steps);
                if (named.isEmpty()) {
                    partial = true;
                    continue;
                }
                List<Integer> numbers = named.stream().map(index -> first + index).toList();
                spans.add(new int[] {start, end});
                names.add(pattern == LES_ETAPES ? enFrancais(numbers) : ChatCommand.described(numbers));
            }
        }
        // the step a place names without the word "step": "after the borrowing", "avant la date d'arrivée"
        Matcher place = PLACE_TARGET.matcher(lower);
        while (place.find()) {
            int start = place.start(2), end = place.end(2);
            if (spans.stream().anyMatch(span -> start < span[1] && span[0] < end)) continue;
            if (BY_PLACE.matcher(place.group(2)).find()) continue;
            int named = namedBest(place.group(2), steps);
            if (named < 0) {
                partial |= !words(place.group(2)).isEmpty();
                continue;
            }
            spans.add(new int[] {start, end});
            names.add((place.group(1).startsWith("a") && !place.group(1).equals("after") ? "l'étape " : "step ") + (first + named));
        }
        if (spans.isEmpty()) return new Numbering("", false);
        StringBuilder out = new StringBuilder(head);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < spans.size(); i++) order.add(i);
        order.sort((a, b) -> spans.get(b)[0] - spans.get(a)[0]);
        for (int i : order) out.replace(spans.get(i)[0], spans.get(i)[1], names.get(i));
        return new Numbering(out.append(tail).toString(), partial);
    }

    /**
     * The change of the steps the chat reads by itself in a sentence {@link #numbered} rewrote: "remove step 7" from
     * "remove the payment step". Empty when it is not one of the chat's own forms, which the model then reads.
     */
    static Optional<ChatCommand> readNumbered(String numbered) {
        if (numbered.isEmpty()) return Optional.empty();
        ChatCommand read = ChatCommand.read(numbered);
        boolean edit = read instanceof ChatCommand.Remove || read instanceof ChatCommand.RemoveLast || read instanceof ChatCommand.RemoveAfter
                || read instanceof ChatCommand.Move || read instanceof ChatCommand.MoveToEdge || read instanceof ChatCommand.Swap
                || read instanceof ChatCommand.Insert || read instanceof ChatCommand.Expect || read instanceof ChatCommand.DropCheck
                || read instanceof ChatCommand.Duplicate || read instanceof ChatCommand.Rename || read instanceof ChatCommand.Change;
        return edit ? Optional.of(read) : Optional.empty();
    }

    /**
     * The indexes of every step that has a word of each name these words join by "and": "the checkout and the payment"
     * finds the checkout's steps and the payment's; empty when a name finds none, which is no reading of them.
     */
    private static List<Integer> namedAll(String text, List<PlanStep> steps) {
        java.util.TreeSet<Integer> all = new java.util.TreeSet<>();
        for (String name : text.split("(?U)\\s+(?:and|et)\\s+")) {
            List<List<String>> asked = wordsEach(name);
            if (asked.isEmpty()) continue;
            List<Integer> found = new ArrayList<>();
            for (int i = 0; i < steps.size(); i++) {
                List<String> stepWords = words(text(steps.get(i)));
                if (asked.stream().anyMatch(one -> shares(one, stepWords))) found.add(i);
            }
            if (found.isEmpty()) return List.of();
            all.addAll(found);
        }
        return List.copyOf(all);
    }

    /** "les étapes 3, 4 et 5", "l'étape 4", as the chat reads them. */
    private static String enFrancais(List<Integer> numbers) {
        if (numbers.size() == 1) return "l'étape " + numbers.getFirst();
        List<String> each = numbers.stream().map(String::valueOf).toList();
        return "les étapes " + String.join(", ", each.subList(0, each.size() - 1)) + " et " + each.getLast();
    }

    /** The index of the one step that has the most of these words; -1 when none has any, or two have as many. */
    private static int namedBest(String text, List<PlanStep> steps) {
        List<List<String>> asked = wordsEach(text);
        int best = -1, most = 0;
        boolean alone = false;
        for (int i = 0; i < steps.size(); i++) {
            List<String> stepWords = words(text(steps.get(i)));
            int shared = (int) asked.stream().filter(one -> shares(one, stepWords)).count();
            if (shared > most) {
                best = i;
                most = shared;
                alone = true;
            } else if (shared == most && shared > 0) {
                alone = false;
            }
        }
        return alone ? best : -1;
    }

    /** "3, 4 and 5". */
    private static String joined(List<Integer> numbers) {
        String all = numbers.stream().map(String::valueOf).collect(Collectors.joining(", "));
        int last = all.lastIndexOf(", ");
        return last < 0 ? all : all.substring(0, last) + " and " + all.substring(last + 2);
    }

    private static String captions(List<PlanStep> steps, int first, List<Integer> numbers) {
        return numbers.stream().map(number -> steps.get(number - first).action().caption().replaceAll("[.\\s]+$", ""))
                .collect(Collectors.joining("; "));
    }

    /** What a step says of itself: its explanation, what it clicks or types, its check — never a stand-in for the login. */
    private static String text(PlanStep step) {
        StringBuilder text = new StringBuilder();
        for (BrowserStep each : step.expected() == null ? List.of(step.action()) : List.of(step.action(), step.expected())) {
            text.append(' ').append(each.caption());
            if (each.target() != null) text.append(' ').append(each.target().text());
            if (each.value() != null && !each.value().contains("{{")) text.append(' ').append(each.value());
        }
        return text.toString();
    }

    /** The words of a text that may name a step: lower case, without accents, three letters or more, then those that stand for each. */
    static List<String> words(String text) {
        return wordsEach(text).stream().flatMap(List::stream).toList();
    }

    /** Each word of a text that may name a step, with the words that stand for it: what is counted is the user's own. */
    private static List<List<String>> wordsEach(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        List<List<String>> each = new ArrayList<>();
        Matcher word = WORD.matcher(plain);
        while (word.find()) {
            String one = word.group();
            if (one.length() < 3 || NOT_NAMES.contains(one)) continue;
            List<String> same = new ArrayList<>(List.of(one));
            for (List<String> group : SAME_WORDS) {
                if (group.stream().anyMatch(stem -> stem.length() >= 5 ? one.startsWith(stem) : one.equals(stem))) {
                    group.stream().filter(other -> !other.equals(one)).forEach(same::add);
                }
            }
            each.add(same);
        }
        return each;
    }

    /** Whether a word of one is a word of the other, or begins it: "pay" and "payment", "borrow" and "borrowing". */
    private static boolean shares(List<String> asked, List<String> stepWords) {
        return asked.stream().anyMatch(one -> stepWords.stream().anyMatch(other -> one.startsWith(other) || other.startsWith(one)));
    }
}
