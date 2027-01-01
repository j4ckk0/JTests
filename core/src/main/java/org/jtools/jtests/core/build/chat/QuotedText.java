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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;

/**
 * A text the sentence quotes, kept by the edit read: a model may say it in its own words, or translate it, and a check
 * for “Booking confirmed” fails on a page that shows « Réservation confirmée ».
 */
public final class QuotedText {

    /** "…", “…”, « … », and '…' whose marks are no apostrophes within a word. */
    private static final Pattern QUOTE = Pattern.compile("\"([^\"]+)\"|“([^”]+)”|«([^»]+)»|(?<!\\p{L})'([^']+)'(?!\\p{L})");

    private QuotedText() {
    }

    /**
     * Why the edit read may not be the one asked: "Your sentence quotes “Réservation confirmée”, which my reading does not
     * keep: …"; empty when the edit carries no text, or keeps each text quoted. After a colon, only what follows it is the
     * edit's text; a quote that is already in a step names that step.
     */
    public static Said lost(String sentence, ChatCommand read, List<PlanStep> steps) {
        List<String> texts = texts(read);
        if (texts.isEmpty()) return Said.NOTHING;
        String kept = plain(String.join(" ", texts));
        String stepsSay = plain(String.join(" ", steps.stream().map(StepWords::text).toList()));
        int colon = sentence.indexOf(':');
        Matcher quote = QUOTE.matcher(colon < 0 ? sentence : sentence.substring(colon + 1));
        while (quote.find()) {
            String quoted = quote.group(1) != null ? quote.group(1) : quote.group(2) != null ? quote.group(2) : quote.group(3) != null ? quote.group(3) : quote.group(4);
            String plain = plain(quoted);
            if (plain.isEmpty() || kept.contains(plain) || stepsSay.contains(plain)) continue;
            // the first text lost says it: the user then says the whole edit again
            return Said.of("quote.lost", quoted.strip());
        }
        return Said.NOTHING;
    }

    /**
     * A step's new name as the sentence quotes it, when the model said it otherwise — « Fermer la session » read as
     * "Close the session" —: the one text the sentence quotes, after any colon, that no step says already. The edit as
     * read otherwise.
     */
    public static ChatCommand kept(String sentence, ChatCommand read, List<PlanStep> steps) {
        if (!(read instanceof ChatCommand.Rename rename) || !EditKind.speaksOfAName(sentence)) return read;
        int colon = sentence.indexOf(':');
        Matcher quote = QUOTE.matcher(colon < 0 ? sentence : sentence.substring(colon + 1));
        String only = null;
        while (quote.find()) {
            if (only != null) return read;
            only = quote.group(1) != null ? quote.group(1) : quote.group(2) != null ? quote.group(2) : quote.group(3) != null ? quote.group(3) : quote.group(4);
        }
        if (only == null || only.isBlank()) return read;
        String plain = plain(only);
        String stepsSay = plain(String.join(" ", steps.stream().map(StepWords::text).toList()));
        if (plain(rename.caption()).contains(plain) || stepsSay.contains(plain)) return read;
        return new ChatCommand.Rename(rename.number(), only.strip());
    }

    /** The texts an edit carries: what a step should do or check, its new explanation, a value replaced. */
    private static List<String> texts(ChatCommand read) {
        return switch (read) {
            case ChatCommand.Rename rename -> List.of(rename.caption());
            case ChatCommand.Change change -> List.of(change.instruction());
            case ChatCommand.Insert insert -> List.of(insert.request());
            case ChatCommand.Expect expect -> List.of(expect.request());
            case ChatCommand.ReplaceValue replace -> List.of(replace.from(), replace.to());
            case ChatCommand.Several several -> several.edits().stream().flatMap(each -> texts(each).stream()).toList();
            default -> List.of();
        };
    }

    /** Lower case, straight apostrophes, single spaces, accents kept: “J’accepte” is "j'accepte". */
    private static String plain(String text) {
        return Normalizer.normalize(ChatReader.straightApostrophes(text), Normalizer.Form.NFC).toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ").replaceAll("^[\\s.!?]+|[\\s.!?]+$", "");
    }
}
