package org.jtools.jtests.core.prompt;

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
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.port.ModelRequest;

/**
 * What the person asks, as the model is told it: their own words, or their English for a small model, which finds
 * its way on a page far less often when asked in French. The page's elements and the map's pages are looked for by
 * the words of both, for the site may be in either language.
 *
 * @param text  the request the model reads
 * @param words what the elements and the pages that match are found by
 */
public record Wording(String text, String words) {

    /** Beyond that length a request is a list of things to do, where a translation loses some: it is told as it is. */
    static final int LONGEST = 200;
    static final int ANSWER_TOKENS = 200;

    static final String SYSTEM = """
            You translate into English what a person asks of a web application. Answer with the translation alone, on one line.
            An order stays the same order, in the imperative: to go, to open, to fill, to set, to tick. Write "Check that" only
            when the person asks to verify something ("Vérifie que", "Assure-toi que").
            Copy as they are, untranslated: what is between quotes, names, addresses, numbers, and the words already in English.
            Examples:
            Va voir les factures -> Go to the invoices
            Mets 3 comme quantité -> Set 3 as the quantity
            Coche l'option Urgent -> Tick the option Urgent
            Fais-en une commande annuelle -> Make it a yearly order
            Écris « Bonjour Paul » dans l'objet -> Write "Bonjour Paul" in the subject
            Vérifie que le panier est vide -> Check that the cart is empty
            """;

    private static final Pattern QUOTED = Pattern.compile("«\\s*(.+?)\\s*»|“\\s*(.+?)\\s*”|\"\\s*(.+?)\\s*\"");
    /** A word that names something, or says it exactly: with a capital — but the first word's —, a figure, an address's signs. */
    private static final Pattern EXACT = Pattern.compile("(?U)(?<=\\s)\\S*[\\p{Lu}\\d@/{]\\S*|^\\S*[\\d@/{]\\S*");
    /** What a word is written with and is no part of it: "l'" before it, a comma after. */
    private static final Pattern AROUND = Pattern.compile("^[(«“\"]*(?:\\p{L}{1,2}['’])?|[.,;:!?)»”\"]+$");

    /** The person's own words. */
    public static Wording of(String request) { return new Wording(request, request); }

    /** The person's own words told, what matches them found by the English too: for a model that reads French well. */
    public Wording inTheirWords(String request) { return new Wording(request, words); }

    /** Whether a request is one to put in English: a short one, in French. */
    public static boolean isToTranslate(String request) {
        return request.length() <= LONGEST && !request.strip().contains("\n") && QuestionPrompt.isFrench(request);
    }

    /** What the model is asked for the English of a request. */
    public static ModelRequest translationOf(String request) { return ModelRequest.text(SYSTEM, request.strip(), ANSWER_TOKENS); }

    /**
     * The request told in the English the model gave; empty when that lost what the person wrote exactly — a text
     * between quotes, a name, a figure, an address — or is no translation at all.
     */
    public static Optional<Wording> translated(String request, String answer) {
        String english = answer.strip();
        if (english.isEmpty() || english.contains("\n") || english.length() > 2 * LONGEST) return Optional.empty();
        for (Matcher quoted = QUOTED.matcher(request); quoted.find(); ) {
            String text = quoted.group(1) != null ? quoted.group(1) : quoted.group(2) != null ? quoted.group(2) : quoted.group(3);
            if (!english.contains(text)) return Optional.empty();
        }
        for (Matcher exact = EXACT.matcher(QUOTED.matcher(request).replaceAll(" ").strip()); exact.find(); ) {
            if (!english.contains(AROUND.matcher(exact.group()).replaceAll(""))) return Optional.empty();
        }
        return Optional.of(new Wording(english, english + " " + request));
    }
}
