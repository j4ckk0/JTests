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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.build.chat.ChatCommand.Build;
import org.jtools.jtests.core.build.chat.ChatCommand.Change;
import org.jtools.jtests.core.build.chat.ChatCommand.DoneShowing;
import org.jtools.jtests.core.build.chat.ChatCommand.DropCheck;
import org.jtools.jtests.core.build.chat.ChatCommand.Duplicate;
import org.jtools.jtests.core.build.chat.ChatCommand.Expect;
import org.jtools.jtests.core.build.chat.ChatCommand.Explain;
import org.jtools.jtests.core.build.chat.ChatCommand.Insert;
import org.jtools.jtests.core.build.chat.ChatCommand.LoginByHand;
import org.jtools.jtests.core.build.chat.ChatCommand.Move;
import org.jtools.jtests.core.build.chat.ChatCommand.MoveToEdge;
import org.jtools.jtests.core.build.chat.ChatCommand.No;
import org.jtools.jtests.core.build.chat.ChatCommand.Redo;
import org.jtools.jtests.core.build.chat.ChatCommand.Remove;
import org.jtools.jtests.core.build.chat.ChatCommand.RemoveAfter;
import org.jtools.jtests.core.build.chat.ChatCommand.RemoveLast;
import org.jtools.jtests.core.build.chat.ChatCommand.Rename;
import org.jtools.jtests.core.build.chat.ChatCommand.ReplaceValue;
import org.jtools.jtests.core.build.chat.ChatCommand.Several;
import org.jtools.jtests.core.build.chat.ChatCommand.ShowSteps;
import org.jtools.jtests.core.build.chat.ChatCommand.ShowYou;
import org.jtools.jtests.core.build.chat.ChatCommand.Swap;
import org.jtools.jtests.core.build.chat.ChatCommand.Talk;
import org.jtools.jtests.core.build.chat.ChatCommand.Unclear;
import org.jtools.jtests.core.build.chat.ChatCommand.Undo;
import org.jtools.jtests.core.build.chat.ChatCommand.Yes;

/**
 * Reads what a message of the chat asks, with no model, in English and French: the patterns of the forms users say a
 * change of the steps, small talk or a question in, and what the test should do otherwise. {@link ChatCommand} is
 * what it reads.
 */
public final class ChatReader {

    private ChatReader() {}

    /**
     * A French verb in -er as users say it: to "tu", to "vous", or the infinitive — "supprime", "supprimes",
     * "supprimez", "supprimer" —, its stem given: {@code fr("supprim")}.
     */
    private static String fr(String stem) {
        return stem + "(?:e|es|ez|er)";
    }

    private static final String STEP = "(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*(\\d+)";
    /** Steps by their numbers: "steps 5 to 8", "les étapes 5, 6 et 8". */
    private static final String STEPS = "(?:the\\s+|les\\s+)?(?:steps?|l'[ée]tape|[ée]tapes?)\\s*(?:from\\s+|de\\s+)?(\\d+(?:\\s*(?:,|and|et|&|to|through|thru|-|–|à|a)\\s*"
            + "(?:(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*)?\\d+)*)";
    /** The most steps a range names: a test has far fewer, and a range is expanded number by number. */
    private static final int MOST_STEPS = 500;
    /** Words that only ask nicely, around a change of the steps: "please", "s'il te plaît". */
    // (?U): \\b and \\w know the accented letters of French, which Java's ASCII-only ones do not
    static final Pattern POLITE_START = Pattern.compile("(?U)^(?:please|pls|kindly|(?:would|do)\\s+(?:you|u)\\s+mind|could\\s+(?:you|u)|can\\s+(?:you|u)|would\\s+(?:you|u)|will\\s+you|s'il\\s+te\\s+pla[iî]t"
            + "|s'il\\s+vous\\s+pla[iî]t|stp|svp|peux-tu|pouvez-vous|pourrais-tu|pourriez-vous|veux-tu|voulez-vous|tu\\s+peux|vous\\s+pouvez|tu\\s+pourrais|vous\\s+pourriez"
            + "|est-ce\\s+que\\s+(?:tu\\s+peux|vous\\s+pouvez)|veuillez|merci\\s+de|oops|oups|whoops|zut|mince|euh|hmm"
            // the words a sentence starts with, saying nothing: "ok so remove step 3", "bon alors", "actually, redo it"
            + "|ok(?:ay)?|alright|so|well|actually|anyway|bon|alors|finalement|en\\s+fait|bref|ah|oh|right(?=\\s*,)"
            // a pause or a "leave it" before a comma: "wait, let me show you", "attendez, …", "laisse, je me connecte"
            + "|(?:wait|hold\\s+on|one\\s+sec(?:ond)?|attends|attendez|une\\s+seconde|laisse|laissez)(?=\\s*,)"
            // a greeting first: "hi, can you remove step 3?", "bonjour, supprime l'étape 3"
            + "|hi|hello|hey|bonjour|bonsoir|salut|coucou)\\b\\s*[,!.]?\\s*");
    /** The verbs that edit the steps, as "would you mind …" asks them: "swapping", "removing". */
    private static final Map<String, String> GERUNDS = Map.ofEntries(Map.entry("swapping", "swap"), Map.entry("removing", "remove"),
            Map.entry("deleting", "delete"), Map.entry("dropping", "drop"), Map.entry("moving", "move"), Map.entry("putting", "put"),
            Map.entry("renaming", "rename"), Map.entry("duplicating", "duplicate"), Map.entry("repeating", "repeat"), Map.entry("copying", "copy"),
            Map.entry("inserting", "insert"), Map.entry("adding", "add"), Map.entry("changing", "change"), Map.entry("replacing", "replace"),
            Map.entry("showing", "show"), Map.entry("explaining", "explain"), Map.entry("undoing", "undo"), Map.entry("redoing", "redo"),
            Map.entry("exchanging", "exchange"), Map.entry("switching", "switch"), Map.entry("checking", "check"), Map.entry("using", "use"));
    private static final Pattern GERUND = Pattern.compile("(?U)(" + String.join("|", GERUNDS.keySet()) + ")(?!\\p{L})");
    private static final Pattern POLITE_END = Pattern.compile("(?U)\\s*[,;]?\\s*(?:\\b(?:please|pls|thanks|thank\\s+you|s'il\\s+te\\s+pla[iî]t|s'il\\s+vous\\s+pla[iî]t|stp|svp"
            + "|merci))?\\s*[.!?]*\\s*$");
    private static final Pattern UNDO = Pattern.compile("(?:(?:undo|" + fr("annul") + "|d[ée]faire|d[ée]fais|d[ée]faites)(?:-le|\\s+(?:that|it|this|(?:the|my)\\s+last\\s+(?:change|order|edit)"
            + "|[çc]a|cela|(?:la|ma)\\s+derni[eè]re\\s+(?:modification|modif|action)|(?:le|mon)\\s+dernier\\s+changement))?"
            + "|take\\s+(?:that|it|this)\\s+back|revert(?:\\s+(?:that|it|this|(?:the|my)\\s+last\\s+(?:change|edit)))?)\\s*[.!]?");
    private static final Pattern REDO = Pattern.compile("(?:redo|refaire|refais|refaites|r[ée]tablir|r[ée]tablis|r[ée]tablissez)(?:-le|\\s+(?:that|it|this|[çc]a|cela))?\\s*[.!]?");
    /** Small talk the chat answers itself: a greeting, thanks, what it can do. */
    private static final Pattern GREETING = Pattern.compile("(?U)(?:hi|hello|hey|hiya|good\\s+(?:morning|afternoon|evening)|bonjour|bonsoir|salut|coucou)"
            + "(?:\\s*,?\\s*(?:there|you|all|everyone|jtests|[àa]\\s+(?:toi|vous)|tout\\s+le\\s+monde|toi))?");
    /** A greeting before what is asked: "hello, …", "salut, …". */
    private static final Pattern GREETING_FIRST = Pattern.compile("(?U)(?:hi|hello|hey|bonjour|bonsoir|salut|coucou)(?:\\s+(?:there|jtests|toi))?\\s*[,!.]\\s*");
    private static final Pattern THANKS = Pattern.compile("(?U)(?:thanks|thank\\s+you|thx|cheers|merci)"
            + "(?:\\s*,?\\s*(?:a\\s+lot|so\\s+much|very\\s+much|beaucoup|bien|mille\\s+fois|again|encore|!))*"
            + "(?:\\s*[,!.]?\\s*(?:thanks|thank\\s+you|merci)(?:\\s+(?:a\\s+lot|so\\s+much|beaucoup))?)?"
            + "(?:\\s*[,!.]?\\s*(?:that's|that\\s+is|it's|c'est)\\s+(?:great|perfect|nice|super|parfait|g[ée]nial|top))?");
    private static final Pattern WHAT_I_DO = Pattern.compile("(?U)(?:what\\s+can\\s+you\\s+do(?:\\s+for\\s+me)?|what\\s+do\\s+you\\s+do|how\\s+does\\s+(?:this|it)\\s+work|how\\s+do\\s+i\\s+use\\s+(?:this|you|it)"
            + "|help|help\\s+me|aide|aide-moi|que\\s+(?:sais|peux)-tu\\s+faire(?:\\s+pour\\s+moi)?|que\\s+(?:savez|pouvez)-vous\\s+faire|qu'est-ce\\s+que\\s+tu\\s+(?:sais|peux)\\s+faire"
            + "|qu'est-ce\\s+que\\s+vous\\s+(?:savez|pouvez)\\s+faire|tu\\s+(?:sais|peux)\\s+faire\\s+quoi|comment\\s+[çc]a\\s+marche|comment\\s+[çc]a\\s+fonctionne)");
    /** "run the test", "lance le test": the test is run with Build's Test button, never with a step that says so. */
    private static final Pattern RUN_THE_TEST = Pattern.compile("(?U)(?:run|launch|execute|start)\\s+(?:the|my|this)\\s+(?:whole\\s+)?test(?:\\s+now)?"
            + "|(?:lance|lancer|lancez|ex[ée]cute|ex[ée]cuter|ex[ée]cutez|d[ée]marre|d[ée]marrer|d[ée]marrez)\\s+(?:le|mon|ce)\\s+test(?:\\s+maintenant)?");
    /** "let me show you", "je vais te montrer": the user's actions in the window become the test's steps. */
    private static final Pattern SHOW_YOU = Pattern.compile("(?U)(?:let\\s+me\\s+show\\s+you|i'?ll\\s+show\\s+you|i\\s+will\\s+show\\s+you|i'll\\s+do\\s+it|let\\s+me\\s+do\\s+it|watch\\s+me"
            + "|let\\s+me\\s+show\\s+(?:it|how)|show\\s+you\\s+how|je\\s+(?:vais\\s+)?(?:te|vous)\\s+(?:le\\s+)?montrer|je\\s+(?:te|vous)\\s+(?:le\\s+)?montre"
            + "|laisse-moi\\s+(?:te\\s+)?(?:le\\s+)?montrer|laissez-moi\\s+(?:vous\\s+)?(?:le\\s+)?montrer|regarde[sz]?(?:-moi)?\\s+faire|je\\s+le\\s+fais)"
            + "(?:\\s+(?:myself|moi-m[eê]me))?(?:\\s+(?:how(?:\\s+to\\s+do\\s+it|\\s+it's\\s+done|\\s+it\\s+works)?|what\\s+to\\s+do|comment(?:\\s+faire|\\s+on\\s+fait)?|quoi\\s+faire"
            + "|ce\\s+qu'il\\s+faut\\s+faire))?"
            // "I'll do it myself in the browser window", "je vais te montrer dans la fenêtre"
            + "(?:\\s+(?:in\\s+the\\s+(?:browser\\s+)?window|dans\\s+la\\s+fen[eê]tre(?:\\s+du\\s+navigateur)?))?"
            // why: "it's quicker", "c'est plus simple"
            + "(?:\\s*[,;:—–-]\\s*(?:it's|it\\s+is|it'll\\s+be|that's|that\\s+is|that'll\\s+be|quicker|faster|easier|simpler|c'est|ce\\s+sera|[çc]a\\s+(?:ira|sera)"
            + "|plus\\s+(?:simple|rapide|vite))(?!\\p{L})[^\\n]*)?\\s*[.!]?");
    /** "done", "c'est fini": the showing is over. */
    private static final Pattern DONE_SHOWING = Pattern.compile("(?U)(?:done|i'm\\s+done|i\\s+am\\s+done|that's\\s+it|that's\\s+all|finished|i've\\s+finished|i\\s+have\\s+finished"
            + "|stop\\s+(?:showing|recording)|c'est\\s+fini|fini|termin[ée]e?|j'ai\\s+fini|j'ai\\s+termin[ée]|c'est\\s+tout|voil[àa]"
            + "|arr[eê]te\\s+(?:d'enregistrer|l'enregistrement))");
    /** How a change of the steps starts: never asked of the model as steps to add. */
    private static final Pattern EDIT_VERB = Pattern.compile("(?U)^(?:remove|delete|drop|get\\s+rid\\s+of|take\\s+out|move|put|rename|call|describe|change|replace|modify|swap|exchange|reorder|undo|redo|insert|ins[eè]r\\w*"
            + "|duplicate|repeat|copy|dupliqu\\w*|r[ée]p[eèé]t\\w*|copi\\w*|supprim\\w*|enl[eè]v\\w*|d[ée]plac\\w*|mets|mettre|mettez|renomm\\w*|modifi\\w*|rempla\\w*|[ée]chang\\w*"
            + "|erase|effac\\w*|retir\\w*|vire[rsz]?|place|plac\\w*|switch|permut\\w*|intervert\\w*|invers\\w*|refai\\w*"
            + "|chop|cut|scrap|ditch|discard|throw\\s+away|amput\\w*|[ée]limin\\w*|jette[rsz]?|jeter)\\b");
    /** What says yes, alone or with others: "yes, do it", "oui vas-y". */
    private static final String YES_WORD = "(?:yes|y|yep|yeah|ok|okay|sure|do\\s+it|go|go\\s+ahead|go\\s+for\\s+it|please\\s+do|right|correct|perfect|oui|ouais"
            + "|d'accord|vas-y|allez-y|fais-le|faites-le|fais\\s+[çc]a|c'est\\s+[çc]a|c'est\\s+bon|exactement|parfait|please|thanks|merci)";
    private static final Pattern YES = Pattern.compile("(?U)(?!(?:please|thanks|merci)(?:\\s*[.!]*$))" + YES_WORD + "(?:\\s*[,;]?\\s*" + YES_WORD + ")*\\s*[.!]*");
    private static final String NO_WORD = "(?:no|n|nope|nah|nan|cancel|don't|do\\s+not|non|laisse\\s+tomber|ne\\s+le\\s+fais\\s+pas|pas\\s+[çc]a)";
    /** "leave it as it was", "laisse comme c'était": what a no may say it wants instead. */
    private static final String AS_IT_WAS = "(?:leave|keep)\\s+(?:it|them|that)(?:\\s+(?:as\\s+it\\s+(?:was|is)|the\\s+way\\s+it\\s+(?:was|is)|as\\s+before|alone|like\\s+that))?|(?:laisse|laissez|garde|gardez)(?:-le|-la|-les)?"
            + "(?:\\s+(?:comme\\s+(?:c'[ée]tait|[çc]a|avant)|tel\\s+quel))?";
    /** "not that one", "pas celle-là", "that's not what I meant": the change said back is not the one meant. */
    private static final String NOT_THAT_ONE = "not\\s+(?:that|this)(?:\\s+one)?|that's\\s+not\\s+it|pas\\s+(?:celle|celui|celles|ceux)-(?:l[àa]|ci)"
            + "|c'est\\s+pas\\s+[çc]a|ce\\s+n'est\\s+pas\\s+[çc]a"
            + "|that(?:'s|\\s+is|\\s+was|\\s+wasn't)\\s+(?:not\\s+)?what\\s+i\\s+(?:meant|wanted|asked(?:\\s+for)?|said)"
            + "|(?:ce\\s+n'est|c'est|ce\\s+n'[ée]tait|c'[ée]tait)\\s+pas\\s+ce\\s+que\\s+(?:je\\s+voulais(?:\\s+dire)?|j'ai\\s+(?:dit|demand[ée])|je\\s+(?:veux|demande))";
    private static final Pattern NO = Pattern.compile("(?U)" + NO_WORD + "(?:\\s*[,;]?\\s*(?:" + NO_WORD + "|thanks|merci|" + NOT_THAT_ONE + "|" + AS_IT_WAS + "))*\\s*[.!]*");
    /**
     * The steps as the object of the edit verb, on the first line: "remove the steps about the cart" — never a page's
     * own steps reached through a preposition or a second action: "move to the next step".
     */
    private static final Pattern STEP_OBJECT = Pattern.compile("(?U)^\\S+\\s+(?:(?!(?:to|on|onto|into|in|at|through|then|and|dans|vers|puis|et|sur|en|jusqu)\\b)"
            + "(?:[\\p{L}\\d'’-]+)\\s+){0,4}?(?:l')?(?:steps?|[ée]tapes?)(?!\\p{L})");
    /**
     * Steps named together as the object of the edit verb, joined by "and", which STEP_OBJECT stops at: "drop the cart
     * and the payment steps". After "and", names only: never a second action's verb and object, "change the quantity
     * and follow the steps".
     */
    private static final Pattern STEP_PAIR = Pattern.compile("(?U)^\\S+\\s+(?:(?!(?:to|on|onto|into|in|at|through|then|and|or)\\b)[\\p{L}\\d'’-]+\\s+){1,4}?"
            + "and\\s+(?:the\\s+)?(?:(?!(?:to|on|onto|into|in|at|through|then|and|or|the|a|an|next|following|remaining|other|these|those)\\b)"
            + "[\\p{L}\\d'’-]+\\s+){1,3}?steps(?!\\p{L})");
    /**
     * A change of the steps said without an edit verb first, on the first line: "the borrow step should press Reserve
     * instead", "no need to check the loan anymore" — never a step to add, "the next step should open the cart", nor the
     * page's own steps, "the shipping step should be shown".
     */
    private static final Pattern EDIT_PHRASE = Pattern.compile("(?U)^(?:(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*\\d+\\s+(?:should|must|has\\s+to|needs?\\s+to|ought\\s+to|doit|devrait)(?!\\p{L})"
            + "|(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*\\d+\\s+(?:can\\s+go|is\\s+(?:useless|not\\s+needed|unnecessary)|isn't\\s+needed|ne\\s+sert\\s+[àa]\\s+rien|est\\s+inutile)"
            + "|(?:make|have|let)\\s+(?:the\\s+)?step\\s*\\d+\\s+(?!(?:check|verify|expect|show)(?!\\p{L}))\\p{L}"
            + "|(?:(?:the\\s+)?step|l'[ée]tape|[ée]tape)\\s*\\d+\\s+(?:(?:to|at)\\s+the\\s+(?:end|start|beginning)|[àa]\\s+la\\s+fin|au\\s+d[ée]but|first|last|en\\s+premier|en\\s+dernier)\\s*[.!]?$"
            // "the reply should say Thanks Bob instead" — never the page's own: "the next step should …", "the page should …"
            + "|the\\s+(?!(?:next|following|new|page|site|website|app|screen|title|heading|language|whole|entire)(?!\\p{L}))(?:[\\p{L}\\d'-]+\\s+){1,5}?"
            + "(?:should|must)\\s+[^\\n]*(?<!\\p{L})instead\\s*[.!]?$"
            + "|(?:i\\s+)?(?:don't|do\\s+not|no\\s+longer)\\s+need\\s+(?:the\\s+)?step\\s*\\d|no\\s+need\\s+for\\s+(?:the\\s+)?step\\s*\\d"
            + "|(?:je\\s+)?n'ai\\s+(?:plus|pas)\\s+besoin\\s+de\\s+l'[ée]tape\\s*\\d|pas\\s+besoin\\s+de\\s+l'[ée]tape\\s*\\d"
            + "|the\\s+(?!(?:next|following|new)\\s)(?:[\\p{L}\\d'-]+\\s+){0,4}?steps?\\s+(?:should|must|has\\s+to|needs?\\s+to)(?!\\p{L})(?!\\s+(?:be|appear)(?!\\p{L}))"
            + "|the\\s+(?:[\\p{L}\\d'-]+\\s+){0,6}?steps?\\s+(?:should|must|need\\s+to|needs\\s+to)\\s+be\\s+"
            + "(?:swapped|moved|removed|deleted|renamed|duplicated|repeated|changed|dropped)(?!\\p{L})"
            + "|(?:swap|exchange|[ée]chang\\w*|invers\\w*)\\s(?:(?!(?<!\\p{L})(?:then|and\\s+go|puis)(?!\\p{L}))[^\\n])*?(?<!\\p{L})(?:steps?|[ée]tapes?)(?!\\p{L})"
            + "|l'[ée]tape\\s+(?!suivante)(?:[\\p{L}\\d'-]+\\s+){0,4}?(?:doit|devrait|pourrait)(?!\\p{L})"
            + "|(?:no\\s+need\\s+to\\s+check|stop\\s+checking|no\\s+longer\\s+check|(?:don't|dont|do\\s+not)\\s+check\\s+(?:that|whether)"
            + "|ne\\s+v[ée]rifie[sz]?\\s+(?:plus|pas)(?!\\s+(?:la|les|une|des|ma|mes)\\s+cases?(?!\\p{L}))|ne\\s+(?:plus|pas)\\s+v[ée]rifier|arr[eê]te[rsz]?\\s+de\\s+v[ée]rifier|(?:plus|pas)\\s+besoin\\s+de\\s+v[ée]rifier)(?!\\p{L})"
            + "|(?:add|ajoute|ajouter)\\s+(?:(?:a|an|another|one|two|\\d+|une|un|deux)\\s+)?(?:new\\s+|nouvelles?\\s+)?(?:steps?|[ée]tapes?)\\s+"
            + "(?:before|after|between|avant|apr[eè]s|entre)(?!\\p{L})"
            + "|do\\s+(?:[\\p{L}\\d'-]+\\s+){0,4}?steps?\\s+(?:twice|again|two\\s+times)(?!\\p{L})"
            + "|check\\s+what\\s+(?:[\\p{L}\\d'-]+\\s+){0,5}?steps?\\s+(?:did|does|do)(?!\\p{L})"
            + "|check\\s+after\\s+(?:[\\p{L}\\d'-]+\\s+){0,4}?steps?(?!\\p{L})"
            // a step made to do otherwise, named by its words: "make the category step pick Network"
            + "|(?:make|have|let)\\s+the\\s+(?!(?:next|following|new|previous)(?!\\p{L}))(?:[\\p{L}\\d'-]+\\s+){1,4}?step\\s+(?!(?:check|verify|expect|show)(?!\\p{L}))\\p{L}"
            // "fais choisir « Réseau » à l'étape de la catégorie"
            + "|(?:fais|faites|faire)\\s+\\p{L}+[^\\n]*?\\s(?:[àa]|dans|pour)\\s+l'[ée]tape\\s+(?:de|du|des|d'|o[ùu])"
            // a step slipped in among the others: "glisse une étape avant la déconnexion : …"
            + "|(?:glisse[rz]?|slip|squeeze)\\s+(?:in\\s+)?(?:une|a|an|another)\\s+(?:autre\\s+)?(?:[ée]tape|step)(?!\\p{L}))");
    /**
     * The test's steps spoken of anywhere on the first line, as no edit verb first says it: the rest thrown away ("keep
     * up to the Peugeot and throw away the rest"), where the test starts or ends, its first or last thing, a step
     * missing between two, a step changed in a later clause ("…, vire cette étape") — never steps to add.
     */
    private static final Pattern TEST_SPOKEN_OF = Pattern.compile("(?U)(?<!\\p{L})(?:"
            + "(?:throw\\s+away|discard|drop|remove|delete|cut|scrap|ditch|bin|lose|get\\s+rid\\s+of|chop\\s+off)\\s+(?:the\\s+rest|what(?:ever)?\\s+(?:follows|comes\\s+after)"
            + "|everything\\s+(?:else|after(?:wards)?|that\\s+follows))(?!\\s+of(?!\\p{L}))"
            + "|(?:jette[rsz]?|jeter|supprime[rsz]?|vire[rsz]?|coupe[rsz]?|enl[eè]ve[rsz]?|retire[rsz]?|efface[rsz]?)\\s+(?:le\\s+reste|tout\\s+ce\\s+qui\\s+(?:suit|vient\\s+apr[eè]s))"
            + "(?!\\s+d(?:u|e|es)?(?!\\p{L}))"
            + "|(?:the|this|my)\\s+test\\s+(?:should|must|has\\s+to|needs?\\s+to|ought\\s+to)\\s+(?:(?:start|begin|end|stop|finish)(?!\\p{L})"
            + "|[^\\n]*?(?<!\\p{L})(?:before|after|first|last)(?!\\p{L}))"
            + "|(?:le|ce|mon)\\s+test\\s+(?:doit|devrait|ne\\s+doit)\\s+(?:commencer|d[ée]buter|finir|se\\s+terminer|terminer|s'arr[eê]ter|[^\\n]*?(?<!\\p{L})"
            + "(?:avant|apr[eè]s|d'abord|en\\s+premier|en\\s+dernier)(?!\\p{L}))"
            + "|(?:the\\s+)?(?:very\\s+)?(?:first|last)\\s+(?:thing|step)\\s+(?:(?:the\\s+test\\s+does|of\\s+the\\s+test|in\\s+the\\s+test|after\\s+[^,\\n]+?)\\s+)?"
            + "(?:should|must)\\s+be(?!\\p{L})"
            + "|la\\s+(?:toute\\s+)?(?:premi[eè]re|derni[eè]re)\\s+(?:[ée]tape|chose)\\s+(?:du\\s+test\\s+|que\\s+fait\\s+le\\s+test\\s+)?(?:doit|devrait)(?!\\p{L})"
            + "|il\\s+manque\\s+une\\s+[ée]tape\\s+(?:entre|avant|apr[eè]s)|(?:there's|there\\s+is)\\s+a\\s+step\\s+missing|a\\s+step\\s+is\\s+missing"
            + "|missing\\s+(?:a\\s+)?step\\s+(?:between|before|after)"
            + ")(?!\\p{L})"
            + "|[,;:—–-]\\s*(?:remove|delete|drop|cut|scrap|ditch|fix|correct|update|change|rename|move|vire[rz]?|supprime[rz]?|enl[eè]ve[rz]?|retire[rz]?|corrige[rz]?"
            + "|modifie[rz]?|d[ée]place[rz]?|renomme[rz]?)\\s+(?:this|that|these|those|cette|ces)\\s+(?:steps?|[ée]tapes?)(?!\\p{L})");
    /** Every step at once, or a value replaced everywhere: no single edit, never steps to add. */
    private static final Pattern EVERY_STEP = Pattern.compile("(?U)(?<!\\p{L})(?:every|each|all(?:\\s+of)?(?:\\s+the)?|chaque|toutes\\s+les)\\s+(?:steps?|[ée]tapes?)(?!\\p{L})"
            + "|^(?:everywhere|partout)(?!\\p{L})"
            + "|(?:instead\\s+of|au\\s+lieu\\s+de|[àa]\\s+la\\s+place\\s+de)[^\\n]*(?<!\\p{L})(?:everywhere|partout)(?!\\p{L})"
            // "update it wherever 250 appears", "corrige-le partout": a value changed in every step that has it
            + "|(?:update|change|replace|fix|correct|corrige\\w*|chang\\w*|remplac\\w*|modifi\\w*|mets|mettez)(?!\\p{L})[^\\n]*(?<!\\p{L})(?:everywhere|wherever|partout)(?!\\p{L})"
            + "|^wherever(?!\\p{L})|^partout\\s+o[ùu](?!\\p{L})"
            // "the driver is Jean Dupont throughout the test", "à chaque fois que le test utilise le 14/04"
            + "|(?<!\\p{L})(?:(?:throughout|all\\s+through|across)\\s+the\\s+(?:whole\\s+|entire\\s+)?test|(?:in|for)\\s+the\\s+(?:whole|entire)\\s+test"
            + "|dans\\s+(?:tout\\s+le|l'ensemble\\s+du)\\s+test|(?:every|each)\\s+time\\s+the\\s+test|wherever\\s+the\\s+test"
            + "|(?:[àa]\\s+)?chaque\\s+fois\\s+que\\s+le\\s+test|partout\\s+o[ùu]\\s+le\\s+test)(?!\\p{L})");
    /** A line that asks to verify something: "check that the cart shows 1", "vérifie que…", "make sure…". */
    private static final Pattern VERIFY_ASKED = Pattern.compile("(?U)(?<!\\p{L})(?:check|checks|verify|verifies|make\\s+sure|ensure|assert"
            + "|v[ée]rifi\\w*|assure[sz]?[- ](?:toi|vous)|contr[ôo]le[rz]?)(?!\\p{L})");
    /**
     * A line whose first words ask for a check. "Check" alone also means a tick or "check out", so it needs what makes it
     * a statement to verify: "check that…", or a verb that says how things are.
     */
    private static final Pattern OPENS_WITH_CHECK = Pattern.compile("(?U)(?:(?:please|now|then|and|also|puis|ensuite|et|maintenant)[,\\s]+)*"
            + "(?:verify|make\\s+sure|ensure|assert|v[ée]rifi\\w*|assure[sz]?[- ](?:toi|vous)|contr[ôo]le[rz]?"
            + "|check\\s+(?:that|if|whether)|check\\s+(?!out(?!\\p{L})).*(?<!\\p{L})(?:is|are|isn't|aren't|has|have|shows?|says?|contains?|displays?|reads?|appears?))"
            + "(?!\\p{L}).*", Pattern.DOTALL);
    /** A box named: "check the box that is…" ticks it. */
    private static final Pattern BOX = Pattern.compile("(?U)(?<!\\p{L})(?:box|checkbox|tick\\s?box|radio)(?!\\p{L})");
    /** A step's check named: "the check of the last step", "le résultat attendu". */
    private static final Pattern CHECK_WORD = Pattern.compile("(?<!\\p{L})(?:(?:checks?|v[ée]rifications?)\\s+(?:of|on|for|after|de|des|du|apr[eè]s)|expected\\s+results?"
            + "|r[ée]sultats?\\s+attendus?|(?:all|every|each|the)\\s+(?:the\\s+)?checks|(?:toutes\\s+)?les\\s+v[ée]rifications|chaque\\s+v[ée]rification)(?!\\p{L})");
    /** A step named by its number, or the first or last ones: "step 5", "the first 2 steps". */
    private static final Pattern STEP_NAMED = Pattern.compile("(?:steps?|[ée]tapes?)\\s*\\d|\\d+\\s*(?:\\p{L}+\\s+)?(?:steps|[ée]tapes)|(?:first|premi[eè]re?s?)\\s+(?:\\d+\\s+)?(?:steps?|[ée]tapes?)|(?:last|derni[eè]re?s?)\\s+(?:\\d+\\s+)?(?:steps?|[ée]tapes?)"
            + "|the\\s+(?:one|step)\\s+before\\s+(?:the\\s+)?last|second[\\s-]+to[\\s-]+last|penultimate|avant-derni[eè]re");
    private static final String MOVE_VERB = "(?:move|put|place|" + fr("d[ée]plac") + "|" + fr("plac") + "|mettre|mets|mettez)\\s+";
    /** The step a move goes next to, named again or not: "after step 6", "après la 6". */
    private static final String TARGET = "(?:(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)|the|la|celle)\\s*(\\d+)";
    private static final Pattern MOVE = Pattern.compile(MOVE_VERB + STEPS + "\\s+(?:(?:right|just|juste|directement|tout\\s+de\\s+suite)\\s+)?(before|after|avant|apr[eè]s)\\s+" + TARGET + "\\s*[.!]?");
    private static final Pattern MOVE_TO_EDGE = Pattern.compile("(?:(?:send|bump|push|shift|envoie|envoies|envoyez|envoyer|repousse[rz]?|pousse[rz]?)\\s+|" + MOVE_VERB + ")" + STEPS + "\\s+(?:(?:right\\s+|all\\s+the\\s+way\\s+)?(?:to|at)\\s+the\\s+(?:very\\s+)?(start|beginning|top|end|bottom)"
            + "|(?:tout\\s+)?(au\\s+d[ée]but|en\\s+premier|[àa]\\s+la\\s+fin|en\\s+dernier"
            // "after everything else", "après tout le reste": the end
            + "|(?:after|apr[eè]s)\\s+(?:everything\\s+else|all\\s+the\\s+(?:rest|others|other\\s+steps)|the\\s+rest|tout\\s+le\\s+reste|toutes\\s+les\\s+autres(?:\\s+[ée]tapes)?))"
            + "|(first|last))\\s*[.!]?");
    private static final Pattern SWAP = Pattern.compile("(?:swap|exchange|switch|invert|" + fr("[ée]chang") + "|" + fr("invers") + "|" + fr("permut")
            + "|intervertir|intervertis|intervertissez)\\s+"
            + "(?:the\\s+|les\\s+)?(?:steps?|l'[ée]tape|[ée]tapes?)\\s*(\\d+)\\s*(?:and|with|&|et|avec)\\s*"
            + "(?:(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*)?(\\d+)(?:\\s+(?:around|round|over))?\\s*[.!]?");
    private static final String REMOVE_VERB = "(?:remove|delete|drop|erase|cut|lose|scrap|ditch|" + fr("coup") + "|get\\s+rid\\s+of|take\\s+out|" + fr("supprim") + "|" + fr("effac") + "|" + fr("retir") + "|" + fr("enl[eè]v")
            + "|" + fr("vir") + ")\\s+";
    private static final Pattern REMOVE = Pattern.compile(REMOVE_VERB + STEPS + "\\s*[.!]?");
    private static final Pattern REMOVE_LAST = Pattern.compile(REMOVE_VERB + "(?:the\\s+)?(?:(last\\s+step)|last\\s+(\\d+)\\s+steps|(\\d+)\\s+last\\s+steps"
            + "|(la\\s+derni[eè]re\\s+[ée]tape)|les\\s+(\\d+)\\s+derni[eè]res\\s+[ée]tapes)\\s*[.!]?");
    private static final Pattern REMOVE_AFTER = Pattern.compile(REMOVE_VERB + "(?:everything|all(?:\\s+the)?(?:\\s+steps)?|the\\s+steps|tout|toutes\\s+les\\s+[ée]tapes"
            + "|les\\s+[ée]tapes)\\s+(?:(?:that|which)\\s+(?:comes?|is|are)\\s+|ce\\s+qui\\s+(?:vient|est|suit)\\s+|qui\\s+(?:viennent|sont|suivent)\\s+)?"
            + "(?:after|apr[eè]s)\\s+" + STEP + "\\s*[.!]?"
            + "|" + REMOVE_VERB + "(?:everything|all(?:\\s+the\\s+steps)?|the\\s+steps|tout|toutes\\s+les\\s+[ée]tapes|les\\s+[ée]tapes)\\s+"
            + "(?:following|that\\s+follows?|ce\\s+qui\\s+suit|qui\\s+suivent)\\s+" + STEP + "\\s*[.!]?");
    /** "insert", "add a step", "ajoute une nouvelle étape": what may come before where it goes. */
    private static final String INSERT_SAID = "(?:insert|add|put|" + fr("ins[eè]r") + "|" + fr("ajout") + "|mets|mettez)\\s+"
            + "(?:(?:a|an|one|another|une?|une\\s+autre)\\s+(?:new\\s+|nouvelle\\s+)?(?:step|[ée]tape)\\s+)?";
    private static final String INSERT_VERB = "(?:" + INSERT_SAID + ")?";
    private static final Pattern INSERT = Pattern.compile(INSERT_VERB + "(before|after|avant|apr[eè]s)\\s+" + STEP + "\\s*[:,;—–-]?\\s*(.+)", Pattern.DOTALL);
    /** "between steps 3 and 4: open the help": next to each other, after the first. */
    private static final Pattern INSERT_BETWEEN = Pattern.compile(INSERT_VERB + "(?:between|entre)\\s+(?:the\\s+|les\\s+)?(?:steps|[ée]tapes)\\s*(\\d+)\\s*(?:and|et)\\s*"
            + "(?:(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*)?(\\d+)\\s*[:,;—–-]?\\s*(.+)", Pattern.DOTALL);
    /** The test's start: "at the start", "au tout début". */
    private static final String AT_START = "(?:at\\s+the\\s+(?:very\\s+)?(?:start|beginning)|(?:tout\\s+)?au\\s+(?:tout\\s+)?d[ée]but)";
    /**
     * "at the start: accept the cookies", "start with …": said alone, the start is followed by a colon or a comma —
     * "at the beginning of the page, click the logo" is the page's.
     */
    private static final Pattern INSERT_AT_START = Pattern.compile("(?:" + INSERT_SAID + AT_START + "\\s*[:,;—–-]?|" + AT_START + "\\s*[:,;—–-]"
            + "|start\\s+with|begin\\s+with|commencer?\\s+par|commencez\\s+par"
            // "start the test by accepting the cookies", "commence le test par accepter les cookies"
            + "|(?:start|begin)\\s+the\\s+test\\s+(?:by|with)|commencer?\\s+le\\s+test\\s+(?:par|en)|commencez\\s+le\\s+test\\s+(?:par|en))\\s*(.+)", Pattern.DOTALL);
    /** A thing named rather than an action said: "the date choice", "le choix de la date". */
    private static final Pattern A_THING_NAMED = Pattern.compile("(?U)(?:the|le|la|les|l')(?:\\s+|(?<='))");
    /** A value as a sentence quotes it: "Bob", 'Bob', “Bob”, « Bob ». */
    private static final String QUOTED = "[\"“”«»']\\s*(.+?)\\s*[\"“”«»']";
    private static final String EVERYWHERE = "(?:everywhere|in\\s+every\\s+step|in\\s+all\\s+(?:the\\s+)?steps|(?:in|all\\s+through|throughout)\\s+the\\s+(?:whole\\s+)?test"
            + "|partout(?:\\s+dans\\s+le\\s+test)?|dans\\s+tout\\s+le\\s+test|dans\\s+toutes\\s+les\\s+[ée]tapes"
            + "|dans\\s+chaque\\s+[ée]tape)";
    /** A value quoted, or a word alone: "Bob", Bob. Two groups: the quoted value's, the word's. */
    private static final String VALUE = "(?:" + QUOTED + "|([^\\s\"“”«»']+))";
    /** "use “Bob” instead of “Alice” everywhere": the new value first. */
    private static final Pattern USE_INSTEAD = Pattern.compile("(?U)(?:use|type|put|mets|mettre|mettez|" + fr("utilis") + "|" + fr("tap") + ")\\s+" + VALUE
            + "\\s+(?:instead\\s+of|rather\\s+than|au\\s+lieu\\s+de|[àa]\\s+la\\s+place\\s+de)\\s+" + VALUE + "\\s+" + EVERYWHERE + "\\s*[.!]?");
    /** "replace “Alice” with “Bob” everywhere": the value replaced first. */
    private static final Pattern REPLACE_WITH = Pattern.compile("(?U)(?:replace|change|swap|switch|" + fr("remplac") + "|" + fr("chang") + ")\\s+" + VALUE
            + "\\s+(?:with|by|to|for|par|en|contre)\\s+" + VALUE + "\\s+" + EVERYWHERE + "\\s*[.!]?");
    /** Once more: "again", "twice", "une deuxième fois". */
    private static final String AGAIN = "(?:again|once\\s+more|twice|two\\s+times|a\\s+second\\s+time|encore(?:\\s+une\\s+fois)?|deux\\s+fois"
            + "|une\\s+(?:deuxi[eè]me|seconde|autre|nouvelle)\\s+fois)";
    private static final Pattern DUPLICATE = Pattern.compile("(?:duplicate|repeat|copy|" + fr("dupliqu") + "|" + fr("r[ée]p[eèé]t") + "|" + fr("copi") + ")\\s+"
            + STEPS + "(?:\\s+" + AGAIN + ")?\\s*[.!]?");
    /** "do step 3 twice", "refais l'étape 3 une deuxième fois": the step done again. */
    private static final Pattern DO_AGAIN = Pattern.compile("(?:(?:do|redo|run|play|fais|faites|faire|refais|refaites|refaire)\\s+" + STEPS + "\\s+" + AGAIN
            + "|(?:replay|rejoue[sz]?|rejouer)\\s+" + STEPS + "(?:\\s+" + AGAIN + ")?)"
            + "(?:\\s+(?:(?:right|just)\\s+after(?:wards)?|afterwards|juste\\s+apr[eè]s|tout\\s+de\\s+suite\\s+apr[eè]s|ensuite))?\\s*[.!]?");
    private static final Pattern SHOW_STEPS = Pattern.compile("(?:(?:where\\s+are\\s+we(?:\\s+at)?|on\\s+en\\s+est\\s+o[ùu])\\s*[,?]?\\s*)?(?:(?:show|list|display|give|" + fr("montr") + "|" + fr("affich") + "|" + fr("list") + "|" + fr("donn")
            + ")(?:\\s*-?\\s*(?:me|moi|nous))?\\s+(?:all\\s+)?"
            + "(?:the\\s+|les\\s+|toutes\\s+les\\s+)?(?:steps|[ée]tapes)(?:\\s+(?:of\\s+the\\s+test|du\\s+test))?"
            + "|what\\s+are\\s+the\\s+steps|quelles\\s+sont\\s+les\\s+[ée]tapes|c'est\\s+quoi\\s+les\\s+[ée]tapes|what's\\s+in\\s+the\\s+test|what\\s+is\\s+in\\s+the\\s+test"
            + "|qu'y\\s+a-t-il\\s+dans\\s+le\\s+test|qu'est-ce\\s+qu'il\\s+y\\s+a\\s+dans\\s+le\\s+test)"
            + "(?:\\s+(?:so\\s+far|for\\s+now|now|jusqu'ici|pour\\s+l'instant|pour\\s+le\\s+moment|maintenant))?\\s*[.!]?");
    private static final Pattern EXPLAIN = Pattern.compile("(?:(?:what\\s+does|what\\s+is|what's|explain|describe|que\\s+(?:fait|tape|saisit|choisit|coche|ouvre|clique)|qu'est-ce\\s+que\\s+fait|" + fr("expliqu") + "(?:-moi|-nous)?"
            + "|why\\s+(?:is\\s+there|do\\s+we\\s+have|do\\s+you\\s+have|have\\s+you\\s+put)(?:\\s+a)?|pourquoi\\s+(?:il\\s+y\\s+a|y\\s+a-t-il)(?:\\s+une)?"
            + "|d[ée]cris|c'est\\s+quoi|[àa]\\s+quoi\\s+sert|(?:elle|il)\\s+sert\\s+[àa]\\s+quoi|(?:elle|il)\\s+fait\\s+quoi"
            // "what's the check on step 6?", "quelle est la vérification de l'étape 6 ?"
            + "|(?:what's|what\\s+is|what\\s+are)\\s+(?:the\\s+)?(?:checks?|expected\\s+results?)\\s+(?:on|of|for|at|in)"
            + "|quelle\\s+est\\s+la\\s+v[ée]rification\\s+(?:de|[àa])|que\\s+v[ée]rifie|qu'est-ce\\s+que\\s+v[ée]rifie)\\s+" + STEP
            + "(?:\\s+(?:do|for|check|verify|v[ée]rifie))?"
            // "l'étape 1 sert à quoi ?", "step 5 is for what?"
            // "l'étape 10, elle vérifie quoi ?": the step first, then what it is asked about
            + "|" + STEP + "\\s*(?:,\\s*(?:elle|il|it)\\s+)?(?:sert\\s+[àa]\\s+quoi|fait\\s+quoi|v[ée]rifie\\s+quoi|is\\s+for\\s+what|does\\s+what|checks\\s+what))\\s*[.!]?");
    /**
     * A question about a step named by its words, not its number: "what does the borrow step check?", "à quoi sert
     * l'étape de l'emprunt ?" — answered once the words name one step (StepNumbering.question), else with the list.
     */
    static final Pattern ABOUT_A_STEP = Pattern.compile("(?U)(?:what\\s+does|what\\s+is|what's|explain|describe|que\\s+(?:fait|tape|saisit|choisit|coche|ouvre|clique)|qu'est-ce\\s+que\\s+fait|" + fr("expliqu") + "(?:-moi|-nous)?"
            + "|d[ée]cris|c'est\\s+quoi|[àa]\\s+quoi\\s+sert|que\\s+v[ée]rifie|qu'est-ce\\s+que\\s+v[ée]rifie)\\s+(?:[^\\d\\n:]{0,60}?(?<!\\p{L}))?(?:step|l'[ée]tape|[ée]tape)(?!s|\\p{L})"
            + "[^\\d\\n:]{0,40}"
            // "l'étape des transactions récentes, elle vérifie quoi ?": the step named first, then the question
            + "|(?:(?:the\\s+)?(?:l')?(?:step|[ée]tape)(?!s|\\p{L})[^\\d\\n:]{1,60}?|the\\s+(?:[\\p{L}'-]+\\s+){1,3}?step)\\s*,\\s*(?:elle|il|it)\\s+(?:sert\\s+[àa]\\s+quoi|fait\\s+quoi|v[ée]rifie\\s+quoi"
            + "|is\\s+for\\s+what|does\\s+what|checks\\s+what)\\s*[.!]?");
    /** What a step's expected result is called: "the check of step 4", "la vérification de l'étape 4". */
    private static final String CHECK_NOUN = "(?:the\\s+|a\\s+|la\\s+|les\\s+|une\\s+|le\\s+|l'|un\\s+)?(?:checks?|expected\\s+results?|expectations?|v[ée]rifications?|v[ée]rifs?"
            + "|r[ée]sultats?\\s+attendus?)\\s+(?:of|for|on|from|at|to|de|des|du|[àa]|pour|sur)\\s+";
    private static final Pattern DROP_CHECK = Pattern.compile(REMOVE_VERB + CHECK_NOUN + STEPS + "\\s*[.!]?");
    /** "don't check step 7 anymore", "ne vérifie plus l'étape 7": a step's check no longer wanted, by its number. */
    private static final Pattern NO_LONGER_CHECK = Pattern.compile("(?:(?:don't|dont|do\\s+not|no\\s+need\\s+to|no\\s+longer|stop)\\s+check(?:ing)?"
            + "|ne\\s+v[ée]rifie[sz]?\\s+(?:plus|pas)|ne\\s+(?:plus|pas)\\s+v[ée]rifier|arr[eê]te[sz]?\\s+de\\s+v[ée]rifier)\\s+"
            + STEPS + "(?:\\s+any\\s?more)?\\s*[.!]?");
    /** "step 4 should check: …", "l'étape 4 doit vérifier que …". */
    private static final Pattern EXPECT_SHOULD = Pattern.compile(STEP + "\\s+(?:should|must|doit|devrait)\\s+(?:(?:also|aussi)\\s+)?(?:check|verify|expect|show|display|make\\s+sure|ensure|v[ée]rifier"
            + "|attendre|montrer|afficher)(?:\\s+(?:that|que|qu'))?\\s*[:,;—–-]?\\s*(.+)", Pattern.DOTALL);
    /**
     * "steps 4 and 5 should each check: …", "make steps 6 and 7 each check that …", "les étapes 4 et 6 doivent vérifier : …":
     * the same check for each step named, as the chat says such checks back.
     */
    private static final Pattern EXPECT_EACH = Pattern.compile("(?:(?:make|have)\\s+)?" + STEPS + "\\s+(?:(?:should|must|doivent|devraient)\\s+)?"
            + "(?:(?:each|all|both|also|chacune|toutes|aussi)\\s+)?(?:check|verify|expect|v[ée]rifier)(?:\\s+(?:that|que|qu'))?\\s*[:,;—–-]?\\s*(.+)", Pattern.DOTALL);
    /** "check at step 4: …", "set the check of step 4: …". */
    private static final Pattern EXPECT_AT = Pattern.compile("(?:(?:check|verify|expect|v[ée]rifier?|v[ée]rifiez)\\s+(?:at|on|in|for|after|[àa]|pour|sur)\\s+"
            + "|(?:(?:add|set|change|replace|ajouter?|ajoutez|mets|mettre|changer?|changez|remplacer?|remplacez)\\s+)?" + CHECK_NOUN + ")"
            + STEP + "\\s*[:,;—–-]\\s*(.+)", Pattern.DOTALL);
    /** "make step 6 verify that …", "at step 6, check that …". */
    private static final Pattern EXPECT_MADE = Pattern.compile("(?:(?:make|have|let|(?:i'd|i\\s+would)\\s+like|i\\s+want|(?:je\\s+veux|je\\s+voudrais|j'aimerais)\\s+que)\\s+"
            + STEP + "\\s+(?:also\\s+|aussi\\s+)?(?:to\\s+)?|(?:at|on|for|[àa]|pour|sur)\\s+" + STEP + "\\s*[:,;—–-]?\\s*)"
            + "(?:check|verify|expect|show|make\\s+sure|ensure|confirm|assure-toi|assurez-vous|s'assure|s'assurer|contr[ôo]le[rz]?|" + fr("v[ée]rifi") + ")"
            + "(?:\\s+(?:that|que|qu'))?\\s*[:,;—–-]?\\s*(.+)",
            Pattern.DOTALL);
    /**
     * "also verify the total at step 8", "vérifie aussi le total à l'étape 8": what to check, then the step; "fais vérifier
     * à l'étape 5 que le prix a changé": the step, then what.
     */
    private static final Pattern EXPECT_THERE = Pattern.compile("(?:(?:also|then)\\s+)?(?:check|verify|v[ée]rifie[sz]?|v[ée]rifier)(?:\\s+(?:also|aussi|too))?\\s+"
            + "(?!(?:at|on|in|for|after|[àa]|pour|sur)\\s)(.+?)\\s+(?:at|on|in|[àa]|sur|dans|pour)\\s+" + STEP + "(?:\\s+(?:too|as\\s+well|aussi))?\\s*[.!]?"
            + "|(?:fais|faites|faire|make\\s+it)\\s+(?:check|verify|v[ée]rifier)\\s+(?:at|on|[àa]|sur)\\s+" + STEP + "\\s*[:,;—–-]?\\s*(?:that\\s+|que\\s+|qu')?(.+)",
            Pattern.DOTALL);
    private static final Pattern LOGIN_BY_HAND = Pattern.compile("(?:(?:there's|there\\s+is|it\\s+has|it\\s+asks\\s+for|the\\s+(?:site|page)\\s+(?:has|asks\\s+for)|il\\s+y\\s+a"
            + "|le\\s+site\\s+(?:a|demande)|la\\s+page\\s+(?:a|demande))\\s[^,;:\\n]*[,;:—–-]\\s*)?"
            + "(?:(?:(?:i'll|i\\s+will|let\\s+me|i\\s+want\\s+to|i'd\\s+rather)\\s+)?(?:log\\s*in|login|sign\\s*in)|connexion|se\\s+connecter"
            + "|connecte-toi|connectez-vous|je\\s+(?:vais\\s+)?me\\s+connecter(?:ai|ais)?|je\\s+(?:vais\\s+)?(?:fais|faire)\\s+la\\s+connexion|i'll\\s+do\\s+the\\s+login|je\\s+me\\s+connecte|laisse[sz]?-moi\\s+me\\s+connecter)\\s+(?:by\\s+hand|manually|[àa]\\s+la\\s+main|manuellement|manuelle"
            + "|(?:by\\s+)?myself|on\\s+my\\s+own|(?:par\\s+)?moi[-\\s]m[eê]me|tout\\s+seul|toute\\s+seule)\\s*(?:instead)?"
            // why: "there's a captcha", "il y a un captcha"
            + "(?:\\s*[,;:—–-]\\s*(?:there's|there\\s+is|it\\s+has|it's|it\\s+asks|because|as|since|the\\s+(?:site|page)|il\\s+y\\s+a|parce\\s+qu|car|c'est|le\\s+site|la\\s+page|[çc]a\\s+demande|il\\s+demande)(?!\\p{L})[^\\n]*)?\\s*[.!]?");
    /** "the title of step 5 should be: Add to the list", "le titre de l'étape 5 doit être : Ajouter à la liste". */
    private static final Pattern RENAME_TITLE = Pattern.compile("(?:(?:the\\s+)?(?:title|name|caption|label)\\s+of\\s+" + STEP
            + "\\s+(?:should\\s+be|must\\s+be|becomes?|is\\s+now|will\\s+be)|(?:le\\s+)?(?:titre|nom|libell[ée]|intitul[ée])\\s+de\\s+" + STEP
            + "\\s+(?:doit\\s+[êe]tre|devrait\\s+[êe]tre|devient|sera|est\\s+maintenant))\\s*[:,;—–-]?\\s*(.+)", Pattern.DOTALL);
    private static final Pattern RENAME = Pattern.compile("(?:rename|describe|" + fr("renomm") + "|d[ée]crire|d[ée]cris)\\s+" + STEP + "\\s*(?:as\\s+|to\\s+|comme\\s+|en\\s+)?[:,;-]?\\s*(.+)",
            Pattern.DOTALL);
    private static final Pattern CHANGE = Pattern.compile("(?:change|replace|modify|modifier?|modifiez|remplacer?|remplacez)\\s+" + STEP + "\\s*[:,;-]?\\s*(.+)",
            Pattern.DOTALL);
    /** "at step 7, open All tickets instead", "à l'étape 7, ouvre plutôt « Tous les tickets »": the step does another thing. */
    private static final Pattern CHANGE_AT = Pattern.compile("(?:at|in|on|for|[àa]|dans|pour)\\s+" + STEP + "\\s*[:,;—–-]\\s*"
            + "((?:(?!(?:check|verify|expect|v[ée]rifi)\\w*(?!\\p{L}))[^\\n])*(?<!\\p{L})(?:instead|rather|plut[ôo]t|[àa]\\s+la\\s+place)(?!\\p{L})[^\\n]*)",
            Pattern.DOTALL);

    /** A step reference in figures: "step 3", "l'étape 3", "steps 3 to 5". */
    private static final Pattern STEP_FIGURES = Pattern.compile("(?U)(?<![\\p{L}\\d])(?:steps?|[ée]tapes?)\\s+(\\d+(?:\\s*(?:,|and|et|&|to|through|thru|-|–|à)\\s*\\d+)*)");

    /** A numbered item's mark at the start of a line: "1. ", "2) ". */
    private static final Pattern NUMBERED = Pattern.compile("\\d{1,2}[.)]\\s+");
    /** A numbered item's mark anywhere in a numbered line: "1. log in 2. add the backpack". */
    private static final Pattern NUMBER_MARK = Pattern.compile("(?:^|\\s)\\d{1,2}[.)]\\s+");
    private static final Pattern BULLET = Pattern.compile("[-*•]\\s+");

    /**
     * The steps a message asks for, in order: one per line, or per numbered item — "1. log in 2. add the backpack"
     * asks for two —, their numbers and bullets taken off.
     */
    public static List<String> stepsAsked(String message) {
        List<String> steps = new ArrayList<>();
        for (String line : message.strip().split("\\R")) {
            String item = line.strip();
            if (NUMBERED.matcher(item).lookingAt()) {
                for (String part : NUMBER_MARK.split(item)) {
                    String step = part.strip().replaceAll("[;,]+$", "").strip();
                    if (!step.isEmpty()) steps.add(step);
                }
            } else {
                Matcher bullet = BULLET.matcher(item);
                if (bullet.lookingAt()) item = item.substring(bullet.end());
                if (!item.isBlank()) steps.add(item.strip());
            }
        }
        return steps.isEmpty() ? List.of(message.strip()) : List.copyOf(steps);
    }

    /**
     * What the message asks. A step named by its place — "the second step", "la troisième étape" — is the list's: a
     * question about it is answered, a change of it is {@link Unclear}, numbered then said back for a yes
     * (StepNumbering), as the user may count their own steps only. A step's edit that names a second step after "and"
     * is {@link Unclear} too: two edits, the model's to read.
     */
    static ChatCommand read(String message) {
        ChatCommand asSaid = readAsSaid(message);
        if (namesAnotherStep(asSaid)) return new Unclear(message.strip());
        if (!(asSaid instanceof Build || asSaid instanceof Unclear)) return asSaid;
        String placed = SpokenNumbers.ordinalsInFigures(message);
        if (placed.equals(message)) return asSaid;
        ChatCommand byPlace = readAsSaid(placed);
        if (byPlace instanceof Explain || byPlace instanceof ShowSteps) return byPlace;
        return byPlace instanceof Build ? asSaid : new Unclear(message.strip());
    }

    /** "…, and step 7 …", "…, et supprime l'étape 7", "… et à l'étape 7 que …": a second step named in a text read as one step's. */
    private static final Pattern AND_ANOTHER_STEP = Pattern.compile("(?U)(?<!\\p{L})(?:and|et)\\s+(?:(?:[\\p{L}'’-]+\\s+){0,2}?(?:(?:the\\s+)?step|l'[ée]tape|[ée]tape)|la)\\s*\\d+(?![\\d\\p{L}])");

    /**
     * Whether a step's new check, caption or way, read as one step's, names a second step after "and": "step 6 should
     * check the amount and step 7 the reference" is two edits, the model's to read — never step 6 checking the words
     * "and step 7 the reference".
     */
    private static boolean namesAnotherStep(ChatCommand command) {
        String text = switch (command) {
            case Expect expect -> expect.request();
            case Rename rename -> rename.caption();
            case Change change -> change.instruction();
            default -> null;
        };
        return text != null && AND_ANOTHER_STEP.matcher(lowered(text)).find();
    }

    /** What the message asks, its words read as they are. */
    private static ChatCommand readAsSaid(String message) {
        String said = message.strip();
        String talk = lowered(said).replaceAll("[\\s.!?,;:)(]+$", "").replaceAll("^[\\s(]+", "");
        if (GREETING.matcher(talk).matches()) return new Talk(said, Said.of("chat.hello"));
        if (THANKS.matcher(talk).matches()) return new Talk(said, Said.of("chat.welcome"));
        // "hello, what can you do?": the question answered, the greeting with it
        Matcher greeted = GREETING_FIRST.matcher(talk);
        String asking = greeted.lookingAt() ? talk.substring(greeted.end()) : talk;
        if (WHAT_I_DO.matcher(asking).matches()) return new Talk(said, Said.of("chat.whatIDo"));
        if (RUN_THE_TEST.matcher(polite(talk)).matches()) return new Talk(said, Said.of("chat.howToRun"));
        String asked = SpokenNumbers.inFigures(polite(said));
        String lower = lowered(asked);
        if (SHOW_YOU.matcher(lower).matches()) return new ShowYou();
        if (DONE_SHOWING.matcher(lower).matches()) return new DoneShowing();
        if (YES.matcher(lower).matches()) return new Yes();
        if (NO.matcher(lower).matches()) return new No();
        if (LOGIN_BY_HAND.matcher(lower).matches()) return new LoginByHand();
        if (UNDO.matcher(lower).matches()) return new Undo();
        if (REDO.matcher(lower).matches()) return new Redo();
        Matcher use = USE_INSTEAD.matcher(lower);
        if (use.matches()) return replaced(asked, use, 2, 1);
        Matcher replace = REPLACE_WITH.matcher(lower);
        if (replace.matches()) return replaced(asked, replace, 1, 2);
        if (SHOW_STEPS.matcher(lower).matches()) return new ShowSteps();
        Matcher explain = EXPLAIN.matcher(lower);
        if (explain.matches()) return new Explain(Integer.parseInt(explain.group(1) != null ? explain.group(1) : explain.group(2)));
        if (ABOUT_A_STEP.matcher(lower).matches()) return new Unclear(said);
        Matcher duplicate = DUPLICATE.matcher(lower);
        if (duplicate.matches()) {
            List<Integer> numbers = numbers(duplicate.group(1));
            return numbers.isEmpty() ? new Unclear(said) : new Duplicate(numbers);
        }
        Matcher again = DO_AGAIN.matcher(lower);
        if (again.matches()) {
            List<Integer> numbers = numbers(again.group(1) != null ? again.group(1) : again.group(2));
            return numbers.isEmpty() ? new Unclear(said) : new Duplicate(numbers);
        }
        Matcher drop = DROP_CHECK.matcher(lower);
        if (drop.matches()) {
            List<Integer> numbers = numbers(drop.group(1));
            return numbers.isEmpty() ? new Unclear(said) : new DropCheck(numbers);
        }
        Matcher noLonger = NO_LONGER_CHECK.matcher(lower);
        if (noLonger.matches()) {
            List<Integer> numbers = numbers(noLonger.group(1));
            return numbers.isEmpty() ? new Unclear(said) : new DropCheck(numbers);
        }
        Matcher each = EXPECT_EACH.matcher(lower);
        if (each.matches()) {
            List<Integer> numbers = numbers(each.group(1));
            String request = asked.substring(each.start(2)).strip();
            if (numbers.size() == 1) return new Expect(numbers.getFirst(), request);
            return numbers.isEmpty() ? new Unclear(said) : new Several(numbers.stream().map(number -> (ChatCommand) new Expect(number, request)).toList());
        }
        for (Pattern expect : List.of(EXPECT_SHOULD, EXPECT_AT)) {
            Matcher check = expect.matcher(lower);
            if (check.matches()) return new Expect(Integer.parseInt(check.group(1)), asked.substring(check.start(2)).strip());
        }
        Matcher changeAt = CHANGE_AT.matcher(lower);
        if (changeAt.matches()) return new Change(Integer.parseInt(changeAt.group(1)), asked.substring(changeAt.start(2)).strip());
        Matcher made = EXPECT_MADE.matcher(lower);
        if (made.matches()) {
            return new Expect(Integer.parseInt(made.group(1) != null ? made.group(1) : made.group(2)), asked.substring(made.start(3)).strip());
        }
        Matcher checkThere = EXPECT_THERE.matcher(lower);
        if (checkThere.matches()) {
            return checkThere.group(1) != null
                    ? new Expect(Integer.parseInt(checkThere.group(2)), asked.substring(checkThere.start(1), checkThere.end(1)).strip())
                    : new Expect(Integer.parseInt(checkThere.group(3)), asked.substring(checkThere.start(4)).strip());
        }
        Matcher last = REMOVE_LAST.matcher(lower);
        if (last.matches()) {
            String count = last.group(2) != null ? last.group(2) : last.group(3) != null ? last.group(3) : last.group(5);
            return new RemoveLast(count == null ? 1 : Integer.parseInt(count));
        }
        Matcher after = REMOVE_AFTER.matcher(lower);
        if (after.matches()) return new RemoveAfter(Integer.parseInt(after.group(1) != null ? after.group(1) : after.group(2)));
        Matcher remove = REMOVE.matcher(lower);
        if (remove.matches()) {
            List<Integer> numbers = numbers(remove.group(1));
            return numbers.isEmpty() ? new Unclear(said) : new Remove(numbers);
        }
        Matcher edge = MOVE_TO_EDGE.matcher(lower);
        if (edge.matches()) {
            List<Integer> numbers = numbers(edge.group(1));
            String where = edge.group(2) != null ? edge.group(2) : edge.group(3) != null ? edge.group(3) : edge.group(4);
            boolean start = where.matches("start|beginning|top|first|au\\s+d[ée]but|en\\s+premier");
            return numbers.isEmpty() ? new Unclear(said) : new MoveToEdge(numbers, start);
        }
        Matcher move = MOVE.matcher(lower);
        if (move.matches()) {
            List<Integer> numbers = numbers(move.group(1));
            boolean before = move.group(2).equals("before") || move.group(2).equals("avant");
            return numbers.isEmpty() ? new Unclear(said) : new Move(numbers, Integer.parseInt(move.group(3)), before);
        }
        Matcher swap = SWAP.matcher(lower);
        if (swap.matches()) return new Swap(Integer.parseInt(swap.group(1)), Integer.parseInt(swap.group(2)));
        Matcher atStart = INSERT_AT_START.matcher(lower);
        if (atStart.matches()) {
            String request = request(asked.substring(atStart.start(1)));
            // "commence le test par le choix de la date": a step of the test named, moved there or a new one — the model's
            return A_THING_NAMED.matcher(lowered(request)).lookingAt() ? new Unclear(said) : new Insert(Insert.START, true, request);
        }
        Matcher between = INSERT_BETWEEN.matcher(lower);
        if (between.matches()) {
            int first = Integer.parseInt(between.group(1)), second = Integer.parseInt(between.group(2));
            return Math.abs(second - first) == 1 ? new Insert(Math.min(first, second), false, request(asked.substring(between.start(3)))) : new Unclear(said);
        }
        Matcher insert = INSERT.matcher(lower);
        if (insert.matches()) {
            boolean before = insert.group(1).equals("before") || insert.group(1).equals("avant");
            return new Insert(Integer.parseInt(insert.group(2)), before, request(asked.substring(insert.start(3))));
        }
        Matcher titled = RENAME_TITLE.matcher(lower);
        if (titled.matches()) {
            int number = Integer.parseInt(titled.group(1) != null ? titled.group(1) : titled.group(2));
            return new Rename(number, unquoted(asked.substring(titled.start(3)).strip()));
        }
        Matcher rename = RENAME.matcher(lower);
        if (rename.matches()) return new Rename(Integer.parseInt(rename.group(1)), unquoted(asked.substring(rename.start(2)).strip()));
        Matcher change = CHANGE.matcher(lower);
        if (change.matches()) return new Change(Integer.parseInt(change.group(1)), asked.substring(change.start(2)).strip());
        // an edit verb, then the steps or a check named — or every step at once: a change of the steps, never steps to add
        String firstLine = lower.lines().findFirst().orElse("");
        if ((EDIT_VERB.matcher(lower).find() || misspeltVerb(lower)) && (STEP_NAMED.matcher(lower).find() || STEP_OBJECT.matcher(firstLine).find()
                || STEP_PAIR.matcher(firstLine).find() || CHECK_WORD.matcher(firstLine).find())) {
            return new Unclear(said);
        }
        if (EVERY_STEP.matcher(firstLine).find() || EDIT_PHRASE.matcher(firstLine).find() || TEST_SPOKEN_OF.matcher(firstLine).find()) return new Unclear(said);
        if (namesATestStep(firstLine)) return new Unclear(said);
        return new Build(said);
    }

    /** A page's own step reached: "go back to step 2", "passe à l'étape 2", "fais défiler jusqu'à l'étape …" — what comes before it. */
    static final Pattern TO_A_PAGE_STEP = Pattern.compile("(?U)(?<!\\p{L})(?:(?:move|go|get|skip|jump|proceed|continue|advance|navigate|return|head|come|scroll(?:\\s+(?:down|up))?)"
            + "(?:\\s+(?:back|on|forward|ahead|straight))?\\s+(?:on\\s+)?to|(?:pass\\w*|va|vas|allez|aller|retourn\\w*|reviens|revenez|revenir|avanc\\w*|saute[rz]?|(?:fais\\s+|faites\\s+)?d[ée]fil\\w*)"
            + "\\s+(?:directement\\s+)?(?:[àa]|au|jusqu'[àa]))\\s+(?:the\\s+|la\\s+|l')?$");
    /** A page's own step, said by what it belongs to: "step 3 of the form", "l'étape 2 du formulaire". */
    private static final Pattern OF_A_PAGE = Pattern.compile("(?U)^\\s*(?:of|du|de\\s+la|de\\s+l'|des|d')(?!\\p{L})");
    /** A step the user lists to add, its number first: "step 1: open the menu", "étape 2 - se connecter". */
    private static final Pattern LISTED_STEP = Pattern.compile("(?U)^\\s*(?:steps?|[ée]tapes?)\\s*\\d+\\s*[:.)—–-]");

    /**
     * Whether the first line names a step of the test by its number with a verb none of the readings above knows —
     * "shift step 10 up to the beginning", "clonez les étapes 4 à 6": a change, the model's to read, never steps to add.
     * Not a page's own step: one gone to ("go back to step 2") or a form's ("step 3 of the form"); nor the user's own
     * list of steps to add, "step 1: open the menu".
     */
    private static boolean namesATestStep(String firstLine) {
        if (LISTED_STEP.matcher(firstLine).lookingAt()) return false;
        Matcher named = STEP_FIGURES.matcher(firstLine);
        while (named.find()) {
            String before = firstLine.substring(0, named.start()).replaceAll("(?:the\\s+|la\\s+|l'|les\\s+)$", "");
            if (TO_A_PAGE_STEP.matcher(before).find() || OF_A_PAGE.matcher(firstLine.substring(named.end())).lookingAt()) continue;
            return true;
        }
        return false;
    }


    /**
     * The steps a sentence names by their numbers — in figures, in words, or by their place, "the second step" —, before
     * any colon: what follows one is new words.
     */
    static List<Integer> stepsNamed(String sentence) {
        String figures = SpokenNumbers.ordinalsInFigures(SpokenNumbers.inFigures(sentence));
        int colon = figures.indexOf(':');
        Matcher named = STEP_FIGURES.matcher(lowered(colon < 0 ? figures : figures.substring(0, colon)));
        TreeSet<Integer> numbers = new TreeSet<>();
        while (named.find()) numbers.addAll(numbers(named.group(1)));
        return List.copyOf(numbers);
    }

    /**
     * What a step inserted should do, without the words that join it to the sentence: "that accepts the banner" is
     * "accepts the banner".
     */
    private static String request(String text) {
        return text.strip().replaceFirst("(?iU)^(?:that|which|to|so\\s+that|qui|pour|afin\\s+de)\\s+", "");
    }

    /** A caption without the quotes around it: “Open the cart”, « Voir le panier ». */
    private static String unquoted(String text) {
        return text.matches("(?s)[\"“”«»']\\s*.+?\\s*[\"“”«»']") ? text.substring(1, text.length() - 1).strip() : text;
    }

    /** The text in lower case, its apostrophes straight: what the patterns read. */
    static String lowered(String text) {
        // "l etape 3", typed with no apostrophe: one character for one, the offsets stay true
        return text.toLowerCase(Locale.ROOT).transform(ChatReader::straightApostrophes).replaceAll("(?U)(?<!\\p{L})l (?=[ée]tapes?(?!\\p{L}))", "l'");
    }

    /**
     * The message as the patterns read it: the typographic apostrophes a phone or a French keyboard types — "l’étape"
     * — made straight, one character for one, so that the offsets in the message stay true.
     */
    public static String straightApostrophes(String text) {
        return text.replace('’', '\'').replace('‘', '\'').replace('ʼ', '\'');
    }

    /** The edit verbs a misspelt first word may be: never a word of the page's, whose actions have their own. */
    private static final List<String> EDIT_VERBS = List.of("remove", "delete", "move", "swap", "rename", "change", "replace", "modify", "duplicate", "repeat",
            "insert", "supprime", "supprimer", "supprimez", "enleve", "enlever", "deplace", "deplacer", "echange", "echanger", "renomme",
            "renommer", "modifie", "modifier", "remplace", "remplacer", "duplique", "dupliquer", "repete", "repeter", "insere", "inserer");

    /**
     * Whether the first word is an edit verb misspelt ("remvoe", "supprmie"): one letter added, missing, changed, or two
     * swapped, in a word of five letters or more that is no edit verb itself. Such a sentence that names a step is a
     * change of the steps, never steps to add.
     */
    private static boolean misspeltVerb(String lower) {
        Matcher first = Pattern.compile("^\\p{L}+").matcher(Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}+", ""));
        if (!first.lookingAt() || first.group().length() < 5 || EDIT_VERBS.contains(first.group())) return false;
        return EDIT_VERBS.stream().anyMatch(verb -> oneEditApart(first.group(), verb));
    }

    /** Whether two words differ by one letter added, missing or changed, or by two letters side by side swapped. */
    private static boolean oneEditApart(String one, String other) {
        if (Math.abs(one.length() - other.length()) > 1) return false;
        int start = 0;
        while (start < Math.min(one.length(), other.length()) && one.charAt(start) == other.charAt(start)) start++;
        if (one.length() == other.length()) {
            if (one.substring(start + 1).equals(other.substring(start + 1))) return true;
            return start + 1 < one.length() && one.charAt(start) == other.charAt(start + 1) && one.charAt(start + 1) == other.charAt(start)
                    && one.substring(start + 2).equals(other.substring(start + 2));
        }
        String longer = one.length() > other.length() ? one : other, shorter = longer == one ? other : one;
        return longer.substring(start + 1).equals(shorter.substring(start));
    }

    /**
     * The value replaced, and its new one, as the user wrote them — each a {@link #VALUE}: quoted, or a word alone —;
     * unclear when they are the same. {@code fromValue} and {@code toValue} count the values in the sentence, from 1.
     */
    private static ChatCommand replaced(String asked, Matcher found, int fromValue, int toValue) {
        int from = found.group(2 * fromValue - 1) != null ? 2 * fromValue - 1 : 2 * fromValue;
        int to = found.group(2 * toValue - 1) != null ? 2 * toValue - 1 : 2 * toValue;
        String was = asked.substring(found.start(from), found.end(from)), now = asked.substring(found.start(to), found.end(to));
        return was.equals(now) ? new Unclear(asked) : new ReplaceValue(was, now);
    }

    /**
     * The message without the words that only ask nicely around it: "please remove step 5, thanks" is "remove step 5",
     * "s'il te plaît, supprime l'étape 5" is "supprime l'étape 5".
     */
    public static String polite(String said) {
        String asked = said;
        boolean mind = false;
        for (Matcher start = POLITE_START.matcher(lowered(asked)); start.lookingAt(); start = POLITE_START.matcher(lowered(asked))) {
            mind |= start.group().contains("mind");
            asked = asked.substring(start.end());
        }
        // "would you mind swapping steps 6 and 7?": the verb the gerund says
        Matcher gerund = GERUND.matcher(lowered(asked));
        if (mind && gerund.lookingAt()) asked = GERUNDS.get(gerund.group(1)) + asked.substring(gerund.end(1));
        Matcher end = POLITE_END.matcher(lowered(asked));
        String bare = end.find() ? asked.substring(0, end.start()).strip() : asked.strip();
        // nothing left: the words were the message — "ok", "ok merci", "please" —, read as they are
        return bare.isEmpty() ? said.strip() : bare;
    }

    /**
     * The step numbers a list says, in order, each once: "5 to 8", "5-8", "5, 6 and 8", "5 à 8"; empty when it cannot
     * be read — a range of more than {@value #MOST_STEPS} steps, or two separators in a row.
     */
    private static List<Integer> numbers(String list) {
        TreeSet<Integer> numbers = new TreeSet<>();
        // "step 3 and step 5": the steps named again between the numbers taken off
        String plain = list.replaceAll("(?U)(?:the\\s+)?(?:steps?|l'[ée]tapes?|[ée]tapes?)\\s*", " ");
        String ranges = plain.replaceAll("(?U)\\s*(?:to|through|thru|–|à|\\ba\\b)\\s*", "-");
        for (String part : ranges.split("(?U)\\s*(?:,|\\band\\b|\\bet\\b|&)\\s*")) {
            String[] bounds = part.strip().split("\\s*-\\s*");
            if (bounds.length < 1 || bounds.length > 2 || bounds[0].isEmpty()) return List.of();
            try {
                int from = Integer.parseInt(bounds[0]), to = bounds.length == 2 ? Integer.parseInt(bounds[1]) : from;
                if (Math.abs(to - from) >= MOST_STEPS) return List.of();
                for (int number = Math.min(from, to); number <= Math.max(from, to); number++) numbers.add(number);
            } catch (NumberFormatException unreadable) {
                return List.of();
            }
        }
        return List.copyOf(numbers);
    }

    /**
     * Whether the line asks to verify something — "check that the cart shows 1", "après l'étape 4 : vérifie que…" —:
     * the check it asks for says what the site should do, kept even when the site does not do it now.
     */
    public static boolean asksToVerify(String line) {
        return VERIFY_ASKED.matcher(line.toLowerCase(Locale.ROOT)).find();
    }

    /**
     * Whether the line is a check from its first words — "check that 4 issues are open", "vérifie que…" —, not an action
     * followed by one ("add the tea and check the badge") nor a box to tick ("check the Urgent box").
     */
    public static boolean opensWithACheck(String line) {
        String said = line.strip().toLowerCase(Locale.ROOT).replace('’', '\'');
        return OPENS_WITH_CHECK.matcher(said).matches() && !BOX.matcher(said).find();
    }
}
