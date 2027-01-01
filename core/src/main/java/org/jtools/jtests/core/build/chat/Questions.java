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

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a message asks a question — "is there a search box?", "comment exporter mes tests ?" — or asks for something
 * to be done, however politely: "can you click the basket?" is an order. Read with no model, in English and French.
 */
public final class Questions {

    /** Words a sentence starts with, saying nothing: "ok so what's on this page?", "bonjour, où est …". */
    private static final Pattern FILLER = Pattern.compile("(?U)^(?:(?:ok(?:ay)?|alright|so|well|actually|anyway|hi|hello|hey|bon|alors|"
            + "en\\s+fait|bref|ah|oh|euh|hmm|bonjour|bonsoir|salut|coucou|and|et|but|mais)(?![\\p{L}'’-])\\s*[,!.]?\\s*)+");
    /** A request asked politely, or an order: "can you …", "peux-tu …", "please …". */
    private static final Pattern REQUEST = Pattern.compile("(?U)^(?:please|pls|kindly|(?:would|do)\\s+you\\s+mind|could\\s+you|can\\s+you|"
            + "would\\s+you|will\\s+you|peux-tu|pouvez-vous|pourrais-tu|pourriez-vous|veux-tu|voulez-vous|tu\\s+peux|vous\\s+pouvez|"
            + "tu\\s+pourrais|vous\\s+pourriez|est-ce\\s+que\\s+(?:tu|vous)\\s+(?:peux|pouvez|pourrais|pourriez|veux|voulez)|veuillez|"
            + "merci\\s+de|s'il\\s+te\\s+pla[iî]t|s'il\\s+vous\\s+pla[iî]t)(?![\\p{L}])");
    /**
     * A question's first words, which no order starts with, whatever ends it: "what is Demo for", "pourquoi la connexion
     * échoue". Never "when", "where", "quand", "comment", which start orders too: "when the cart opens, check the total".
     */
    private static final Pattern ASKING = Pattern.compile("(?U)^(?:what(?:'s|’s)?|which|who(?:'s|’s)?|whose|why|how(?:'s|’s)?(?!\\s+about)|"
            + "(?:[àa]|de|pour)\\s+quoi|qu['’]est-ce|c['’]est\\s+quoi|quel(?:le)?s?|lequel|laquelle|lesquel(?:le)?s|pourquoi|combien|y\\s+a-t-il|y-a-t-il)(?![\\p{L}])");
    /** A question's first words when a question mark ends it: "where is the logout?", "comment exporter mes tests ?". */
    private static final Pattern ASKED = Pattern.compile("(?U)^(?:where(?:'s|’s)?|when|qu['’]|que|quoi|où|quand|qui|comment|est-ce|il\\s+y\\s+a|y\\s+a|"
            + "a-t-on|peut-on|dois-je|puis-je|tell\\s+me|describe|explain|dis-moi|dites-moi|d[ée]cris|d[ée]crivez|explique|expliquez|"
            + "parle-moi|parlez-moi)(?![\\p{L}])");
    /** A question's first word when a question mark ends it: "is there …?", "does the site …?", "can I …?". */
    private static final Pattern AUXILIARY = Pattern.compile("(?U)^(?:is|are|was|were|isn['’]t|aren['’]t|does|do|did|doesn['’]t|don['’]t|"
            + "has|have|had|can\\s+(?:i|we|one)|could\\s+(?:i|we)|may\\s+i|should\\s+(?:i|we)|shall\\s+(?:i|we)|will\\s+(?:it|the|this|my)|am\\s+i)(?![\\p{L}])");
    /** A question word last, as French speaks: "l'étape 10, elle vérifie quoi ?", "ça sert à quoi ?". */
    private static final Pattern ASKED_LAST = Pattern.compile("(?U)(?<!\\p{L})(?:quoi|o[ùu]|comment|combien|pourquoi)\\s*\\?$");
    /** A French question by inversion: "le site a-t-il …?", "la page est-elle …?", "puis-je …?". */
    private static final Pattern INVERSION = Pattern.compile("(?U)\\p{L}+-(?:t-)?(?:il|elle|ils|elles|on|je|nous|vous)(?![\\p{L}])");

    /** A step's verb, said as an order: "click the basket", "ouvre le panier". */
    private static final Pattern ORDER = Pattern.compile("(?U)^(?:click|tap|press|open|go|navigate|visit|type|enter|fill|write|select|choose|"
            + "pick|tick|untick|check|verify|make\\s+sure|ensure|expect|assert|add|insert|remove|delete|drop|move|swap|rename|replace|"
            + "search|log\\s*(?:in|out)|sign\\s*(?:in|out)|scroll|wait|submit|pay|buy|book|clique[sz]?|appuie[sz]?|ouvre[sz]?|va|allez|"
            + "tape[sz]?|saisi[sr]|remplis|[ée]cri[sr]|s[ée]lectionne[sz]?|choisi[sr]|coche[sz]?|d[ée]coche[sz]?|v[ée]rifie[sz]?|"
            + "ajoute[sz]?|ins[èe]re[sz]?|supprime[sz]?|enl[èe]ve[sz]?|retire[sz]?|d[ée]place[sz]?|[ée]change[sz]?|renomme[sz]?|"
            + "remplace[sz]?|cherche[sz]?|recherche[sz]?|connecte|d[ée]connecte|attends|valide[sz]?|paie|paye[sz]?|ach[èe]te[sz]?|"
            + "r[ée]serve[sz]?)(?![\\p{L}])");

    private Questions() {}

    /**
     * Whether the message asks for something to be done rather than a question: a request ("can you click …?"), or
     * a step's verb first ("click the basket"); never one {@link #isQuestion} reads as a question.
     */
    public static boolean isOrder(String message) {
        if (isQuestion(message)) return false;
        String said = FILLER.matcher(message.strip().toLowerCase(Locale.ROOT)).replaceFirst("");
        return REQUEST.matcher(said).lookingAt() || ORDER.matcher(said).lookingAt();
    }

    /**
     * Whether the message asks a question rather than for something to be done — strictly, as Build takes it: a
     * question would be made steps of, an order taken for a question would not be done. It starts with words no order
     * starts with ("what", "pourquoi"), or a question mark ends it after a question's first words ("where …?",
     * "comment …?", "tell me about …?", "il y a … ?") or a question word last ("… elle vérifie quoi ?"), an auxiliary ("is there …?") or a French inversion ("le site a-t-il …?");
     * never a request ("can you …?", "peux-tu …?"), nor an order said with a doubt ("add it?").
     */
    public static boolean isQuestion(String message) {
        String said = FILLER.matcher(message.strip().toLowerCase(Locale.ROOT)).replaceFirst("");
        if (said.isEmpty() || REQUEST.matcher(said).lookingAt()) return false;
        if (ASKING.matcher(said).lookingAt()) return true;
        return said.endsWith("?") && (ASKED.matcher(said).lookingAt() || AUXILIARY.matcher(said).lookingAt() || INVERSION.matcher(said).find()
                || ASKED_LAST.matcher(said).find());
    }
}
