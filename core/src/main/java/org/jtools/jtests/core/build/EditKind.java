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
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A check, with no model, of the kind of edit a model read in a sentence, against the verb the sentence starts with: a
 * small model sometimes reads another kind of edit than the one asked — "copy the steps that save the date" read as a
 * check, "ne vérifie plus la page du livre" (check it no more) read as a check. When the verb asks for a kind the
 * reading is not, the chat says so before the user's yes. A sentence that starts otherwise is not doubted.
 */
final class EditKind {

    /** A verb a sentence may start with, and the kinds of edit it asks for: the first that matches is the sentence's. */
    private record Verb(Pattern start, Set<Class<? extends ChatCommand>> kinds) {}

    /** The sentence written without accents, in lower case, with straight apostrophes: what the verbs are matched on. */
    private static final List<Verb> VERBS = List.of(
            verb("no\\s+need\\s+to\\s+check|stop\\s+checking|don't\\s+check|do\\s+not\\s+check|ne\\s+verifie\\s+plus|ne\\s+plus\\s+verifier"
                    + "|arrete\\s+de\\s+verifier|(?:remove|delete|drop|supprime|enleve|retire)\\s+(?:the\\s+|la\\s+|les\\s+)?(?:checks?|verifications?)"
                    // not "delete the verification step": a step that is a check, which is removed
                    + "(?!\\s+(?:steps?|etapes?)(?!\\p{L}))",
                    ChatCommand.DropCheck.class),
            verb("remove|delete|drop|get\\s+rid\\s+of|supprim\\w*|enlev\\w*|retir\\w*", ChatCommand.Remove.class, ChatCommand.DropCheck.class),
            verb("move|put|deplac\\w*|mets|mettre", ChatCommand.Move.class, ChatCommand.MoveToEdge.class),
            verb("swap|exchange|echang\\w*|invers\\w*", ChatCommand.Swap.class),
            verb("rename|call|renomm\\w*|appelle", ChatCommand.Rename.class),
            verb("duplicate|repeat|copy|do\\s.*\\s(?:twice|again)|dupliqu\\w*|repet\\w*|copi\\w*", ChatCommand.Duplicate.class),
            verb("insert|inser\\w*|(?:add|ajoute|ajouter)\\s+(?:(?:a|an|another|one|two|\\d+|une|un|deux)\\s+)?(?:new\\s+|nouvelles?\\s+)?(?:steps?|etapes?)",
                    ChatCommand.Insert.class),
            verb("(?:add|ajoute|ajouter)\\s+(?:(?:a|an|une|un)\\s+)?(?:checks?|verifications?)|check|verifie\\w*",
                    // "check the total after the cart step": a check of that step, or a step of its own that checks
                    ChatCommand.Expect.class, ChatCommand.Several.class, ChatCommand.Insert.class));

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
    static String doubt(String sentence, ChatCommand read) {
        String asked = sentence.strip();
        // accents taken off one for one: the offsets in the plain text are those in the user's own
        String plain = Normalizer.normalize(asked, Normalizer.Form.NFC);
        plain = Normalizer.normalize(plain, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('’', '\'');
        if (plain.length() != Normalizer.normalize(asked, Normalizer.Form.NFC).length()) return "";
        asked = Normalizer.normalize(asked, Normalizer.Form.NFC);
        Matcher polite = ChatCommand.POLITE_START.matcher(plain);
        int from = polite.lookingAt() ? polite.end() : 0;
        String rest = plain.substring(from);
        for (Verb verb : VERBS) {
            Matcher start = verb.start().matcher(rest);
            if (!start.lookingAt()) continue;
            if (verb.kinds().contains(read.getClass())) return "";
            return "I read " + kind(read) + ", while your sentence says “" + asked.substring(from, from + start.end())
                    + "”: if that is not what you meant, say “no”, then say it with the step numbers.";
        }
        return "";
    }

    /** What an edit is, said in a few words. */
    static String kind(ChatCommand edit) {
        return switch (edit) {
            case ChatCommand.Remove _ -> "steps removed";
            case ChatCommand.DropCheck _ -> "a check dropped";
            case ChatCommand.Move _, ChatCommand.MoveToEdge _ -> "steps moved";
            case ChatCommand.Swap _ -> "two steps swapped";
            case ChatCommand.Rename _ -> "a step renamed";
            case ChatCommand.Change _ -> "a step changed";
            case ChatCommand.Insert _ -> "a step inserted";
            case ChatCommand.Expect _ -> "a check";
            case ChatCommand.Duplicate _ -> "steps duplicated";
            case ChatCommand.ReplaceValue _ -> "a value replaced";
            case ChatCommand.Several _ -> "several checks or changes";
            default -> "another edit";
        };
    }
}
