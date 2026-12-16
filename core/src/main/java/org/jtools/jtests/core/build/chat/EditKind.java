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
    /** A word about a check: what a check dropped needs the sentence to say. */
    private static final Pattern CHECK_SAID = Pattern.compile("(?<!\\p{L})(?:check\\w*|verif\\w*|expect\\w*|assert\\w*|control\\w*)(?!\\p{L})");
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
