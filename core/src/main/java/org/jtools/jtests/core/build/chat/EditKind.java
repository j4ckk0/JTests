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

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Said;

/**
 * A check, with no model, of the kind of edit a model read in a sentence, against the verb the sentence starts with: a
 * small model sometimes reads another kind of edit than the one asked — "copy the steps that save the date" read as a
 * check, "ne vérifie plus la page du livre" (check it no more) read as a check. When the verb asks for a kind the
 * reading is not, the chat says so before the user's yes. A sentence that starts otherwise is not doubted.
 */
public final class EditKind {

    /** A verb a sentence may start with, and the kinds of edit it asks for: the first that matches is the sentence's. */
    private record Verb(Pattern start, Set<Class<? extends ChatCommand>> kinds) {}

    /** The sentence written without accents, in lower case, with straight apostrophes: what the verbs are matched on. */
    private static final List<Verb> VERBS = List.of(
            verb("no\\s+need\\s+to\\s+check|stop\\s+checking|don't\\s+check|do\\s+not\\s+check|ne\\s+verifie\\s+plus|ne\\s+plus\\s+verifier"
                    + "|arrete\\s+de\\s+verifier|(?:remove|delete|drop|supprime|enleve|retire)\\s+(?:the\\s+|la\\s+|les\\s+)?(?:checks?|verifications?)"
                    // not "delete the verification step": a step that is a check, which is removed
                    + "(?!\\s+(?:steps?|etapes?)(?!\\p{L}))",
                    ChatCommand.DropCheck.class),
            verb("remove|delete|drop|erase|get\\s+rid\\s+of|supprim\\w*|enlev\\w*|retir\\w*|effac\\w*|vire[rsz]?", ChatCommand.Remove.class, ChatCommand.DropCheck.class),
            verb("move|put|place|deplac\\w*|plac\\w*|mets|mettre|mettez", ChatCommand.Move.class, ChatCommand.MoveToEdge.class),
            verb("swap|exchange|switch|echang\\w*|invers\\w*|permut\\w*|intervert\\w*", ChatCommand.Swap.class),
            verb("rename|call|renomm\\w*|appelle", ChatCommand.Rename.class),
            verb("duplicate|repeat|copy|do\\s.*\\s(?:twice|again)|dupliqu\\w*|repet\\w*|copi\\w*|refai\\w*", ChatCommand.Duplicate.class),
            verb("insert|inser\\w*|(?:add|ajoute|ajouter)\\s+(?:(?:a|an|another|one|two|\\d+|une|un|deux)\\s+)?(?:new\\s+|nouvelles?\\s+)?(?:steps?|etapes?)",
                    ChatCommand.Insert.class),
            verb("(?:add|ajoute|ajouter)\\s+(?:(?:a|an|une|un)\\s+)?(?:checks?|verifications?)|check|verifie\\w*",
                    // "check the total after the cart step": a check of that step, or a step of its own that checks
                    ChatCommand.Expect.class, ChatCommand.Several.class, ChatCommand.Insert.class));

    /** A word about a step's name: a rename said so. */
    private static final Pattern NAMING = Pattern.compile("(?<!\\p{L})(?:renam\\w*|relabel\\w*|retitle\\w*|call\\w*|nam\\w*|title\\w*|caption\\w*|label\\w*"
            + "|renomm\\w*|appel\\w*|nomm\\w*|nom|intitul\\w*|libell\\w*|titre\\w*)(?!\\p{L})");
    /** A word about a check — not a checkout, a checkbox, a check-in —: what a check dropped needs the sentence to say. */
    private static final Pattern CHECK_SAID = Pattern.compile("(?<!\\p{L})(?:check(?!out|box|-?in(?!g))\\w*|verif\\w*|expect\\w*|assert\\w*|control\\w*)(?!\\p{L})");
    /** A value said to change everywhere: what a value replaced does, never one step's edit. */
    private static final Pattern EVERYWHERE = Pattern.compile("(?<!\\p{L})(?:everywhere|wherever|throughout\\s+the\\s+(?:whole\\s+)?test|in\\s+the\\s+(?:whole|entire)\\s+test"
            + "|(?:every|each)\\s+time|every\\s+(?!(?:steps?|checks?)(?!\\p{L}))\\S+(?=[^\\n]*\\sin\\s+the\\s+test(?!\\p{L}))|partout|dans\\s+tout\\s+le\\s+test"
            + "|(?:a\\s+)?chaque\\s+fois)(?!\\p{L})");
    /** Whether a sentence speaks of a step's name: "rename", "s'appellera", "le titre". */
    static boolean speaksOfAName(String sentence) {
        String plain = Normalizer.normalize(sentence, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        return NAMING.matcher(plain).find();
    }

    /** Whether a sentence speaks of a check: "no need to verify", "ne contrôle plus". */
    public static boolean speaksOfACheck(String sentence) {
        String plain = Normalizer.normalize(sentence, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        return CHECK_SAID.matcher(plain).find();
    }

    /** The test's start, as a sentence says it: right after the login. */
    private static final Pattern START_SAID = Pattern.compile("(?<!\\p{L})(?:(?:(?:right|just|straight|immediately)\\s+)?after\\s+(?:(?:logging|signing)\\s+in|(?:the\\s+)?login)"
            + "|(?:(?:juste|tout\\s+de\\s+suite|directement)\\s+)?apres\\s+(?:s'etre\\s+connecte\\w*|la\\s+connexion)|une\\s+fois\\s+connecte\\w*"
            + "|(?:at|to)\\s+the\\s+(?:very\\s+)?(?:start|beginning|top)|au\\s+(?:tout\\s+)?debut|en\\s+premier|tout\\s+en\\s+haut|(?:very\\s+)?first\\s+thing)(?!\\p{L})");
    /** The test's end, as a sentence says it: after every other step. */
    private static final Pattern END_SAID = Pattern.compile("(?<!\\p{L})(?:(?:after|apres)\\s+(?:everything\\s+else|all\\s+the\\s+(?:rest|others|other\\s+steps)|the\\s+rest"
            + "|tout\\s+le\\s+reste|toutes\\s+les\\s+autres)|(?:to|at)\\s+the\\s+(?:very\\s+)?(?:end|bottom)|(?:tout\\s+)?a\\s+la\\s+(?:toute\\s+)?fin|en\\s+dernier"
            + "|tout\\s+en\\s+bas|(?:very\\s+)?last\\s+thing)(?!\\p{L})");
    /** Any word that may name the test's start or end: without one, a step moved there was not asked for there. */
    private static final Pattern EDGE_SAID = Pattern.compile("(?<!\\p{L})(?:first\\w*|last\\w*|start\\w*|begin\\w*|top|bottom|ends?|ending|front|head"
            + "|earliest|latest|everything|anything|logging|login|log\\s+in|signing|premier\\w*|derni\\w*|debut|fin|finir|finit|tete|haut|bas"
            + "|commenc\\w*|termin\\w*|connect\\w*|connexion|avant\\s+tout|tout\\s+le\\s+reste|toutes\\s+les\\s+autres)(?!\\p{L})");
    /** Where a sentence's clauses part: a comma, "and", "then", "et", "puis". */
    private static final Pattern CLAUSES = Pattern.compile("\\s*(?:[,;]|\\s(?:and(?:\\s+then)?|then|et(?:\\s+puis)?|puis)\\s)\\s*");

    /** How many of a sentence's clauses, before any colon, start with a verb that edits the steps. */
    private static int editsAsked(String plain) {
        int colon = plain.indexOf(':');
        int asked = 0;
        for (String clause : CLAUSES.split(colon < 0 ? plain : plain.substring(0, colon))) {
            String start = clause.strip();
            if (VERBS.stream().anyMatch(verb -> verb.start().matcher(start).lookingAt())) asked++;
        }
        return asked;
    }

    @SafeVarargs
    private static Verb verb(String start, Class<? extends ChatCommand>... kinds) {
        return new Verb(Pattern.compile("^(?:" + start + ")(?!\\p{L})"), Set.of(kinds));
    }

    private EditKind() {
    }

    /**
     * Why the edit read may not be the one asked: "I read a check, while your sentence says “copy”: …"; empty when the
     * sentence starts with no verb known here, or with one that asks for the kind read.
     */
    public static Said doubt(String sentence, ChatCommand read) {
        String asked = sentence.strip();
        // accents taken off one for one: the offsets in the plain text are those in the user's own
        String plain = Normalizer.normalize(asked, Normalizer.Form.NFC);
        plain = Normalizer.normalize(plain, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('’', '\'');
        if (plain.length() != Normalizer.normalize(asked, Normalizer.Form.NFC).length()) return Said.NOTHING;
        asked = Normalizer.normalize(asked, Normalizer.Form.NFC);
        Matcher polite = ChatReader.POLITE_START.matcher(plain);
        int from = polite.lookingAt() ? polite.end() : 0;
        String rest = plain.substring(from);
        if (read instanceof ChatCommand.Rename && !NAMING.matcher(plain).find()) return Said.of("kind.noName", kind(read));
        if (!(read instanceof ChatCommand.Several) && editsAsked(rest) > 1) return Said.of("kind.oneOfSeveral");
        // "every 14/04/2027 in the test should become 21/04/2027" read as one step changed
        Matcher everywhere = EVERYWHERE.matcher(plain);
        if ((read instanceof ChatCommand.Change || read instanceof ChatCommand.Rename || read instanceof ChatCommand.Insert || read instanceof ChatCommand.Expect)
                && everywhere.find()) {
            return Said.of("kind.doubt", kind(read), asked.substring(everywhere.start(), everywhere.end()));
        }
        for (Verb verb : VERBS) {
            Matcher start = verb.start().matcher(rest);
            if (!start.lookingAt()) continue;
            // "drop the clearing at the end": a step taken out, unless the sentence speaks of a check
            if (read instanceof ChatCommand.DropCheck && !CHECK_SAID.matcher(plain).find()) {
                return Said.of("kind.doubt", kind(read), asked.substring(from, from + start.end()));
            }
            if (verb.kinds().contains(read.getClass())) return Said.NOTHING;
            return Said.of("kind.doubt", kind(read), asked.substring(from, from + start.end()));
        }
        return Said.NOTHING;
    }

    /**
     * Why a step moved or inserted may not be where the sentence says: "right after logging in", "une fois connecté" is
     * the test's start, step {@code first}; "after everything else", "à la toute fin" its end, after step {@code last}.
     * A move to the start or the end is doubted too when no word of the sentence may say either. Empty when the
     * sentence says neither, or both, or the edit puts it there.
     */
    public static Said placeDoubt(String sentence, ChatCommand read, int first, int last) {
        String asked = Normalizer.normalize(sentence.strip(), Normalizer.Form.NFC);
        String plain = Normalizer.normalize(asked, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('’', '\'');
        if (plain.length() != asked.length()) return Said.NOTHING;
        Matcher start = START_SAID.matcher(plain), end = END_SAID.matcher(plain);
        boolean startSaid = start.find(), endSaid = end.find();
        // "l'ouverture du site doit aller sur /evenements" read as a move to the start: no word of it says the start
        if (!startSaid && !endSaid && read instanceof ChatCommand.MoveToEdge && !EDGE_SAID.matcher(plain).find()) return Said.of("kind.noEdge", kind(read));
        if (startSaid == endSaid) return Said.NOTHING;
        Boolean atStart = switch (read) {
            case ChatCommand.MoveToEdge move -> move.start();
            case ChatCommand.Move move -> move.before() ? move.target() == first ? Boolean.TRUE : null
                    : move.target() == first - 1 ? Boolean.TRUE : move.target() == last ? Boolean.FALSE : null;
            case ChatCommand.Insert insert when insert.number() == ChatCommand.Insert.START -> Boolean.TRUE;
            case ChatCommand.Insert insert -> insert.before() ? insert.number() == first ? Boolean.TRUE : null
                    : insert.number() == first - 1 ? Boolean.TRUE : insert.number() == last ? Boolean.FALSE : null;
            default -> Boolean.valueOf(startSaid);
        };
        if (startSaid && !Boolean.TRUE.equals(atStart)) return Said.of("kind.notAtStart", kind(read), asked.substring(start.start(), start.end()));
        if (endSaid && !Boolean.FALSE.equals(atStart)) return Said.of("kind.notAtEnd", kind(read), asked.substring(end.start(), end.end()));
        return Said.NOTHING;
    }

    /** "before", "avant": the side of a step, said. */
    private static final Pattern BEFORE_SAID = Pattern.compile("(?<!\\p{L})(?:before|above|ahead\\s+of|avant|devant|au-dessus)(?!\\p{L})");
    private static final Pattern AFTER_SAID = Pattern.compile("(?<!\\p{L})(?:after|below|behind|following|apres|derriere|sous|au-dessous|en\\s+dessous)(?!\\p{L})");

    /** A place next to one step said by its number: "right after step 6" — not "after steps 4 and 5". */
    private static final Pattern NEXT_TO_A_NUMBER = Pattern.compile("(?<!\\p{L})(?:(?<before>before|avant)|after|apres)\\s+(?:step\\s+|l'etape\\s+|la\\s+)(?<step>\\d{1,3})"
            + "(?!\\d|\\s*(?:,|-|and|to|et|a|ou|or)\\s*(?:step\\s+|l'etape\\s+|la\\s+)?\\d)");

    /**
     * The edit read, put where the sentence says by a step's number: "move logging out to right after step 6" read as a
     * move to the start, or before step 6, is after step 6. A small model often misplaces what the person's own words
     * place. As it was when the sentence says no such place, or two, or the test's start or end.
     */
    public static ChatCommand placedAsSaid(String sentence, ChatCommand read) {
        String plain = Normalizer.normalize(sentence, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('’', '\'');
        Matcher place = NEXT_TO_A_NUMBER.matcher(plain);
        if (!place.find()) return read;
        int step = Integer.parseInt(place.group("step"));
        boolean before = place.group("before") != null;
        if (place.find() || START_SAID.matcher(plain).find() || END_SAID.matcher(plain).find()) return read;
        return switch (read) {
            case ChatCommand.MoveToEdge move when !move.numbers().contains(step) -> new ChatCommand.Move(move.numbers(), step, before);
            case ChatCommand.Move move when move.target() == step -> new ChatCommand.Move(move.numbers(), step, before);
            case ChatCommand.Insert insert -> new ChatCommand.Insert(step, before, insert.request());
            default -> read;
        };
    }

    /**
     * Why the place a model read is not the sentence's, told to the model for it to answer again: the start or the end
     * when the sentence says "before" or "after" a step, before a step when it says only "after", or the reverse. Null
     * when nothing of the sentence is against it, and when it says no place at all: a move is then likely not what was
     * asked, and {@link #placeDoubt} says so to the person — asked again, a model would only find it a likelier place.
     */
    public static String placeToAnswerAgain(String sentence, ChatCommand read) {
        String plain = Normalizer.normalize(sentence, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('’', '\'');
        boolean before = BEFORE_SAID.matcher(plain).find(), after = AFTER_SAID.matcher(plain).find();
        // an insert before the first step, for "after logging in": the start, as the sentence says
        if (before == after || START_SAID.matcher(plain).find()) return null;
        if (read instanceof ChatCommand.MoveToEdge && !EDGE_SAID.matcher(plain).find()) {
            return "The sentence says neither the test's start nor its end: give the number of the step it names in "
                    + (after ? "\"after\"." : "\"before\".");
        }
        Boolean readBefore = switch (read) {
            case ChatCommand.Move move -> move.before();
            case ChatCommand.Insert insert when insert.number() != ChatCommand.Insert.START -> insert.before();
            default -> null;
        };
        if (readBefore == null || readBefore == before) return null;
        return "The sentence says \"" + (before ? "before" : "after") + "\" a step: give that step's number in \"" + (before ? "before" : "after") + "\".";
    }

    /** What an edit is, said in a few words. */
    static Said kind(ChatCommand edit) {
        return Said.of(switch (edit) {
            case ChatCommand.Remove _ -> "kind.remove";
            case ChatCommand.DropCheck _ -> "kind.dropCheck";
            case ChatCommand.Move _, ChatCommand.MoveToEdge _ -> "kind.move";
            case ChatCommand.Swap _ -> "kind.swap";
            case ChatCommand.Rename _ -> "kind.rename";
            case ChatCommand.Change _ -> "kind.change";
            case ChatCommand.Insert _ -> "kind.insert";
            case ChatCommand.Expect _ -> "kind.expect";
            case ChatCommand.Duplicate _ -> "kind.duplicate";
            case ChatCommand.ReplaceValue _ -> "kind.replaceValue";
            case ChatCommand.Several _ -> "kind.several";
            default -> "kind.other";
        });
    }
}
