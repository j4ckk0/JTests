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

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.plan.PlanStep;

/**
 * Whether a sentence read as steps to add may be a change of the test's steps instead ("look for Foundation instead of
 * Dune"), and the user's answer when the chat asks which.
 */
public final class ChangeOrAdd {

    /** A verb that moves something — not "move to the top of the page" —, then where to: the start, the end. */
    private static final Pattern TO_AN_EDGE = Pattern.compile("(?U)^(?:move|put|mets|mettre|d[ée]plac\\w*)\\s+"
            + "(?!(?:to|on|onto|into|in|at|through|down|up|back|vers|dans|sur|en)(?!\\p{L}))[^\\n]*?(?<!\\p{L})(?:(?:to|at)\\s+the\\s+(?:end|start|beginning|top|bottom)"
            + "|[àa]\\s+la\\s+fin|au\\s+d[ée]but|en\\s+premier|en\\s+dernier)(?!\\p{L})");
    /** What a sentence would replace: the words after "instead of", to the end of the clause. */
    private static final Pattern INSTEAD = Pattern.compile("(?U)(?<!\\p{L})(?:instead\\s+of|rather\\s+than|au\\s+lieu\\s+(?:de|du|des|d')"
            + "|[àa]\\s+la\\s+place\\s+de|plut[ôo]t\\s+[^,.;:\\n]+?\\s+que)\\s+((?:[^,.;:\\n]|(?<=\\d):(?=\\d))+)");
    /** "don't check the sent folder": a check dropped, or a box left unticked — what it names, to the clause's end. */
    private static final Pattern DONT_CHECK = Pattern.compile("(?U)^(?:don't|dont|do\\s+not)\\s+check\\s+"
            + "(?!that(?!\\p{L})|whether(?!\\p{L}))([^,.;:\\n]+)");
    /** "first of all, …", "tout d'abord, …": the test's start, or a way of speaking — never a bare "first", "d'abord", too common. */
    private static final Pattern FIRST_OF_ALL = Pattern.compile("(?U)^(?:first\\s+of\\s+all|first\\s+thing|before\\s+anything(?:\\s+else)?"
            + "|tout\\s+d'abord|avant\\s+tout|d[eè]s\\s+le\\s+(?:tout\\s+)?d[ée]but|(?:at|from)\\s+the\\s+(?:very\\s+)?(?:start|beginning)\\s+of\\s+the\\s+test"
            + "|au\\s+(?:tout\\s+)?d[ée]but\\s+du\\s+test)(?!\\p{L})");
    /** Something put before or after something else — "put the search before the login" —: what, and next to what. */
    private static final Pattern NEXT_TO = Pattern.compile("(?U)^(?:move|put|place|mets|mettre|mettez|d[ée]plac\\w*|plac\\w*)\\s+"
            + "(?!(?:to|on|onto|into|in|at|through|down|up|back|vers|dans|sur|en)(?!\\p{L}))((?:(?!(?<!\\p{L})(?:in|into|on|onto|to|dans|sur|au|aux|[àa])(?!\\p{L}))[^\\n,;:])+?)\\s+(?:right\\s+|just\\s+|juste\\s+)?"
            + "(?:before|after|avant|apr[eè]s)\\s+([^,.;:!?\\n]+)");
    /** Something done again — "do the search twice", "fais la recherche deux fois" —: what. */
    private static final Pattern AGAIN = Pattern.compile("(?U)^(?:do|redo|fais|faites|faire|refais|refaites|refaire)\\s+"
            + "([^\\n,;:]+?)\\s+(?:again|twice|two\\s+times|once\\s+more|deux\\s+fois|encore(?:\\s+une\\s+fois)?|une\\s+(?:deuxi[eè]me|seconde|autre)\\s+fois)[.!?]*$");
    /** What a sentence would be done after: "after opening my loans, …", to the comma — never the login, step 2. */
    private static final Pattern AFTER_DOING = Pattern.compile("(?U)^(?:after|before|apr[eè]s|avant)\\s+"
            + "(?!(?:logging|signing)\\s+(?:in|on)(?!\\p{L})|s'[eê]tre\\s+connect|(?:d')?avoir\\s+connect)(\\p{L}+ing(?!\\p{L})[^,.;:\\n]*"
            + "|(?:avoir|d'avoir)\\s+[^,.;:\\n]+)");
    /** Words a user starts with, saying nothing: "uh,", "ok so", "euh…", "alors". */
    private static final Pattern FILLER = Pattern.compile("(?U)^[\\s,.…!]*(?:(?:uh|um|er|euh|ok|okay|so|alors|bon|like|hmm|actually|in\\s+fact|en\\s+fait)(?!\\p{L})[\\s,.…!]*)*");
    /** A step by its place, without its number: "the one before last", "l'avant-dernière", "the last two", "la dernière étape". */
    private static final Pattern PLACE = Pattern.compile("(?U)(?<!\\p{L})(?:(?:the\\s+)?one\\s+before\\s+(?:the\\s+)?last|second\\s+to\\s+last|penultimate"
            + "|(?:the\\s+)?last\\s+(?:one|two|three|step)|(?:the\\s+)?first\\s+one|l'avant-derni[eè]re|(?:les\\s+)?(?:deux|trois)\\s+derni[eè]res"
            + "|la\\s+derni[eè]re(?:\\s+[ée]tape)?)(?!\\p{L})");
    /** Where a thing is put on a page: "in the cart", "into the Trash", "dans ma liste". */
    private static final Pattern A_PLACE_TO_GO = Pattern.compile("(?U)(?<!\\p{L})(?:into|onto|in|on|dans|sur|vers)(?!\\p{L})");
    /** Where a thing is taken from or put in on a page: "from the cart", "du panier", "into the Trash", "dans ma liste". */
    private static final Pattern A_PLACE_ON_THE_PAGE = Pattern.compile("(?U)(?<!\\p{L})(?:from|into|onto|out\\s+of|off|in|on|dans|du|des|sur|vers"
            + "|de\\s+(?:la|l'|ma|mon|mes|ses|son|sa|ta|ton|tes))(?!\\p{L})");
    /** The word "step" itself: a step, whatever else the words say. */
    private static final Pattern STEP_WORD = Pattern.compile("(?U)(?<!\\p{L})(?:steps?|[ée]tapes?|v[ée]rif\\w*|checks?)(?!\\p{L})");
    /** A step named by its words, as a step: "the payee step", "l'étape du montant", "l'étape qui ouvre le compte". */
    private static final Pattern A_STEP_BY_ITS_WORDS = Pattern.compile("(?U)(?<!\\p{L})the\\s+((?:(?!(?:next|following|new|previous|other|same)(?!\\p{L}))[\\p{L}\\d'-]+\\s+){1,3}?)step(?!s|\\p{L})"
            + "|(?<!\\p{L})l'[ée]tape\\s+(?!suivante|pr[ée]c[ée]dente)((?:du|de\\s+la|de\\s+l'|des|de|d'|qui|o[ùu])\\s*[^,.;:!?\\n]+)");
    /** A text in quotes: a new value, never a step's words. */
    private static final Pattern QUOTED = Pattern.compile("\"[^\"]*\"|“[^”]*”|«[^»]*»");
    /** Steps taken out: "take out the dates", "vire la réservation", "dégage l'avant-dernière". */
    private static final Pattern REMOVING = Pattern.compile("(?U)^(?:remove|delete|drop|take\\s+out|scrap|lose|ditch|get\\s+rid\\s+of|cut|forget(?:\\s+about)?|oublie[rz]?|coupe[rz]?|enl[eè]ve[rz]?|enlevez"
            + "|supprime[rz]?|vire[rz]?|d[ée]gage[rz]?|retire[rz]?)\\s+(.+)$");
    /** Steps no longer wanted: "the dates can go", "on n'a plus besoin de la recherche". */
    private static final Pattern NOT_WANTED = Pattern.compile("(?U)^(.+?)\\s+(?:can|could|may)\\s+go$|(?:plus|pas)\\s+besoin\\s+(?:de\\s+|d'|du\\s+|des\\s+)(.+)$"
            + "|^(?:i|we)\\s+(?:don't|do\\s+not|no\\s+longer)\\s+(?:want|need)\\s+(.+?)(?:\\s+any\\s?more)?$");
    /**
     * A check no longer wanted, said by what it checks: "we don't need to verify that 9 items were added", "pas la
     * peine de vérifier que …".
     */
    private static final Pattern NO_NEED_TO_CHECK = Pattern.compile("(?U)^(?:(?:we|you|i)\\s+)?(?:don't|do\\s+not|no|needn't)\\s+(?:need\\s+)?(?:to\\s+)?"
            + "(?:check|verify)\\s+(?:that|whether|if)(?!\\p{L})|^(?:(?:ce\\s+n'est\\s+)?pas\\s+(?:la\\s+peine|besoin)|inutile|plus\\s+besoin)\\s+de\\s+v[ée]rifier"
            + "\\s+(?:que|qu'|si)");
    /**
     * Two steps in the wrong order: "the servings and the ingredients steps are the wrong way round", "les étapes 4 et
     * 5 sont dans le mauvais ordre".
     */
    private static final Pattern WRONG_ORDER = Pattern.compile("(?U)^(.+?)\\s+(?:are|is)\\s+(?:the\\s+wrong\\s+way\\s+(?:round|around)|in\\s+the\\s+wrong\\s+order|backwards"
            + "|swapped)|^(.+?)\\s+(?:sont|est)\\s+(?:dans\\s+le\\s+mauvais\\s+ordre|[àa]\\s+l'envers|invers[ée]e?s)");
    /**
     * An order said as what should be done: "we should choose the seats before the tickets", "il faut choisir les
     * places avant le nombre de billets".
     */
    private static final Pattern ORDER_SAID = Pattern.compile("(?U)^(?:(?:we|you|it|one)\\s+(?:should|must|need\\s+to|have\\s+to|ought\\s+to)|(?:il\\s+)?faut|on\\s+doit|il\\s+faudrait)\\s+"
            + "(.+?)\\s+(?:before|after|avant|apr[eè]s)\\s+([^,.;:!?\\n]+)[.!]*$");
    /** The test cut short after a step: "stop the test after the ingredients", "arrête le test après l'ajout des ingrédients". */
    private static final Pattern STOP_AFTER = Pattern.compile("(?U)^(?:stop|end|finish|cut)\\s+the\\s+test(?:\\s+off)?\\s+(?:right\\s+)?(?:after|once|when)\\s+(.+)$"
            + "|^(?:arr[eê]te|termine|finis|coupe)[rsz]?\\s+le\\s+test\\s+(?:juste\\s+)?(?:apr[eè]s|une\\s+fois\\s+que|d[eè]s\\s+que|quand)\\s+(.+)$");
    /** A step made to check something: "fais vérifier à l'ouverture de la liste qu'il y a 9 articles". */
    private static final Pattern MADE_TO_CHECK_AT = Pattern.compile("(?U)^(?:fais|faites|faire)\\s+v[ée]rifier\\s+(?:[àa]|par|dans|pendant|lors\\s+de)\\s+(.+?)\\s+(?:que|qu')");
    /** A step done again, named: "repeat the opening of the list and the tomatoes step", "répète l'étape des tomates". */
    private static final Pattern REPEATING = Pattern.compile("(?U)^(?:repeat|r[ée]p[eè]te[rsz]?|r[ée]p[ée]tez|refais|refaites)\\s+(.+)$");
    /** A step made the first or the last: "make clearing the list the very first thing the test does". */
    private static final Pattern MADE_FIRST = Pattern.compile("(?U)^make\\s+(.+?)\\s+the\\s+(?:very\\s+)?(?:first|last)\\s+(?:thing|step|one)(?!\\p{L})"
            + "|^(?:fais\\s+de|mets)\\s+(.+?)\\s+(?:la\\s+(?:toute\\s+)?(?:premi[eè]re|derni[eè]re)\\s+(?:chose|[ée]tape))(?!\\p{L})");
    /** Said before "before" or "after": "right after the search, …", "juste avant de vider la liste, …". */
    private static final Pattern JUST = Pattern.compile("(?U)^(?:right|just|juste|immediately|directly|tout\\s+de\\s+suite|imm[ée]diatement)\\s+(?=(?:before|after|avant|apr[eè]s)(?!\\p{L}))");
    /** A step moved to an edge, or before or after another: "send the search to the end", "remonte « mes réservations » tout en haut". */
    private static final Pattern MOVING = Pattern.compile("(?U)^(?:move|put|send|bump|place|bring|push|pull|shift|d[ée]place[rz]?|mets|mettez|mettre|remets|remettez|remettre"
            + "|(?:fais|faites|faire)\\s+passer|passe[rz]?|remonte[rz]?|descend(?:s|ez|re)?)\\s+"
            + "(.+?)\\s+(?:(?:up\\s+|down\\s+)?(?:to\\s+)?(?:the\\s+)?(?:very\\s+)?(?:top|end|start|beginning|bottom|first|last)(?:\\s+(?:of|in)\\s+the\\s+test)?"
            + "|tout\\s+en\\s+haut|tout\\s+en\\s+bas|tout\\s+[àa]\\s+la\\s+fin"
            + "|[àa]\\s+la\\s+fin|au\\s+d[ée]but|en\\s+premier|en\\s+dernier"
            // "bring the name up so it comes right after the Peugeot"
            + "|(?:(?:up|down|forward|back|earlier|later)\\s+)?(?:so\\s+(?:that\\s+)?(?:it|they)\\s+(?:comes?|goes?|is|are)\\s+)?"
            + "(?:to\\s+)?(?:right\\s+|just\\s+|juste\\s+)?(?:before|after|avant|apr[eè]s)\\s+(.+))[\\s.!?]*$");
    /** A step named, then where it goes: "le siège enfant, plutôt en dernier", "the search, first instead". */
    private static final Pattern NAMED_THEN_EDGE = Pattern.compile("(?U)^(.+?),\\s*(?:(?:plut[ôo]t|rather|instead)\\s+)?(?:en\\s+dernier|en\\s+premier|[àa]\\s+la\\s+fin"
            + "|au\\s+d[ée]but|last|first|at\\s+the\\s+(?:end|start|beginning))(?:\\s+(?:plut[ôo]t|rather|instead))?[\\s.!?]*$");
    /** Two steps swapped: "swap the dates and the search", "inverse la recherche et les dates". */
    private static final Pattern SWAPPING = Pattern.compile("(?U)^(?:swap|switch|flip|exchange|invert|inverse[rz]?|permute[rz]?|[ée]change[rz]?"
            + "|intervertis|intervertissez|intervertir)\\s+(.+)$");
    /**
     * Every step from one on: "everything from the train choice onwards", "tout à partir du choix du train"; never
     * "everything from the cart".
     */
    private static final Pattern FROM_ON = Pattern.compile("(?U)^(?:everything|all(?:\\s+the\\s+steps)?|tout|toutes\\s+les\\s+[ée]tapes)\\s+"
            + "(?:from\\s+(?=.+\\s(?:on|onwards?)$)|after|starting\\s+(?:at|from|with)|[àa]\\s+partir\\s+(?:du|de\\s+la|de\\s+l'|des|de|d')|(?:ce\\s+qui\\s+(?:vient|suit|est)\\s+)?apr[eè]s)\\s*(.+?)(?:\\s+(?:on|onwards?))?$");
    /** A step not needed: "the date step isn't needed", "l'avant-dernière ne sert à rien". */
    private static final Pattern USELESS = Pattern.compile("(?U)^(.+?)\\s+(?:(?:isn't|is\\s+not|aren't|are\\s+not)\\s+(?:needed|necessary|useful)"
            + "|(?:is|are)\\s+(?:useless|unnecessary|not\\s+needed)|ne\\s+sert(?:\\s+plus)?\\s+(?:[àa]\\s+)?rien|ne\\s+servent(?:\\s+plus)?\\s+[àa]\\s+rien"
            + "|n'est\\s+(?:pas|plus)\\s+(?:utile|n[ée]cessaire))(?!\\p{L})");
    /** A step with nothing to check: "the search doesn't have to verify anything", "la recherche n'a rien à vérifier". */
    private static final Pattern NOTHING_TO_CHECK = Pattern.compile("(?U)^(.+?)\\s+(?:(?:doesn't|does\\s+not|don't|do\\s+not|needn't|need\\s+not)\\s+(?:have|need)\\s+to"
            + "\\s+(?:check|verify)|(?:shouldn't|should\\s+not|mustn't|must\\s+not|doesn't|does\\s+not)\\s+(?:check|verify)\\s+(?:anything|a\\s+thing)"
            + "|ne\\s+(?:doit|devrait)\\s+(?:plus\\s+)?rien\\s+v[ée]rifier|ne\\s+v[ée]rifie\\s+(?:plus\\s+)?rien"
            + "|n'a\\s+(?:plus\\s+)?(?:rien|pas)\\s+[àa]\\s+v[ée]rifier|n'ont\\s+(?:plus\\s+)?(?:rien|pas)\\s+[àa]\\s+v[ée]rifier)(?!\\p{L})");
    /** A step asked to check: "make sure the train choice checks …", "j'aimerais que l'étape d'arrivée confirme …". */
    private static final Pattern MADE_TO_CHECK = Pattern.compile("(?U)^(?:make\\s+sure|ensure|i'd\\s+like|i\\s+would\\s+like|i\\s+want|assure[sz]?-(?:toi|vous)"
            + "|j'aimerais|je\\s+voudrais|je\\s+veux)\\s+(?:that\\s+|que\\s+|qu')?(.+?)\\s+(?:to\\s+)?(?:checks?|verif(?:y|ies)|confirms?|v[ée]rifie\\w*|confirme\\w*)(?!\\p{L})");
    /** A step named, then what to do with it: "the date step, can you remove it", "l'étape de la date, tu peux l'enlever". */
    private static final Pattern NAMED_FIRST = Pattern.compile("(?U)^(.+?),\\s*(?:(?:can|could|would)\\s+(?:you|u)\\s+|please\\s+|tu\\s+peux\\s+|vous\\s+pouvez\\s+"
            + "|peux-tu\\s+|pouvez-vous\\s+|tu\\s+pourrais\\s+)?(?:(?:remove|delete|drop|scrap|move|put|rename|duplicate)\\s+(?:it|that|them)"
            + "|(?:l'|la\\s+|le\\s+|les\\s+)(?:enlever|supprimer|retirer|virer|d[ée]placer|renommer|dupliquer)"
            + "|(?:enl[eè]ve|supprime|retire|vire|d[ée]place|mets|remets)[sz]?-(?:la|le|les))(?!\\p{L})");
    /** A value said again at the end, the step's own replaced: "…, not Lyon Part-Dieu", "…, plus de Lyon Part-Dieu". */
    private static final Pattern NOT_THAT_VALUE = Pattern.compile("(?U),\\s*(?:not|no\\s+longer|pas|plus\\s+de|plus\\s+d')\\s+([^,;:]+?)[.!]*$");
    /** "… instead", "… à la place": something else than a step does. */
    private static final Pattern INSTEAD_END = Pattern.compile("(?U)(?<!\\p{L})(?:instead|[àa]\\s+la\\s+place|plut[ôo]t)\\s*[.!]*$");
    /** A "no" first: what follows corrects what was said, never a step. */
    private static final Pattern CORRECTION = Pattern.compile("(?U)(?:no|nope|non|nan)(?!\\p{L})");
    /** What is said to happen on the page itself, never to the test's steps: "swap departure and arrival on the page". */
    private static final Pattern ON_THE_PAGE = Pattern.compile("(?U)(?<!\\p{L})(?:(?:on|in)\\s+the\\s+(?:page|form|screen|site|website)|sur\\s+la\\s+page|sur\\s+le\\s+site"
            + "|dans\\s+(?:la\\s+page|le\\s+formulaire))(?!\\p{L})");
    /** Two things named together: what a swap needs. */
    private static final Pattern TWO_THINGS = Pattern.compile("(?U)(?<!\\p{L})(?:and|with|et|avec)(?!\\p{L})");
    /** A step given another name: "relabel the dates step as …", "appelle l'étape de réservation …". */
    private static final Pattern RENAMING = Pattern.compile("(?U)^(?:rename|relabel|retitle|call|renomme[rz]?|appelle[rz]?|change\\s+le\\s+libell[ée]\\s+de)\\s+(.+)$");
    /** What a step should do: "the search should be for Marseille", "l'étape où on clique sur Book doit cliquer …". */
    private static final Pattern SHOULD = Pattern.compile("(?U)^(.+?)\\s+(?:should|must|has\\s+to|doit|devrait|doivent)\\s+");
    /**
     * What the site should show, said after "should": "be shown on every page", "être affichée" — a thing on a page,
     * where a step shows, opens or clicks.
     */
    private static final Pattern SHOWN_ON_THE_SITE = Pattern.compile("(?U)^(?:(?:always|also|still|now)\\s+)?(?:be|[êe]tre)\\s+(?:(?:always|also|still|now|toujours|aussi|bien)\\s+)?"
            + "(?:shown|displayed|visible|listed|hidden|affich[ée]e?s?|visibles?|list[ée]e?s?|masqu[ée]e?s?|cach[ée]e?s?)(?!\\p{L})");
    /** A thing the test makes, named as new: "call the new page …", "appelle la nouvelle page …" — no step does it yet. */
    private static final Pattern A_NEW_THING = Pattern.compile("(?U)^(?:(?:the|this|my|our|la|le|les|cette|ce|cet|ma|mon|notre)\\s+)?(?:brand\\s+)?(?:new|nouvel(?:le)?s?|nouveaux?)(?!\\p{L})");
    private static final Pattern NEW = Pattern.compile("(?iU)(?<!\\p{L})(?:new|nouvel(?:le)?s?|nouveaux?)(?!\\p{L})");
    /** The next step, to add: never one of the test's. */
    private static final Pattern NEXT = Pattern.compile("(?U)(?<!\\p{L})(?:next|then|suivante?|prochaine?|ensuite)(?!\\p{L})");
    /** A step changed: "change the dates to 20 to 22 April", "change les dates : du 5 au 7 avril". */
    private static final Pattern CHANGING = Pattern.compile("(?U)^(?:change|modify|edit|change[rz]?|modifie[rz]?)\\s+(.+?)(?:\\s+(?:to|into|so\\s+that|en|pour)\\s+.+|\\s*:.*)?$");
    /** A step added among the test's: "before the booking, add a step …", "insert … between the dates and the hotel". */
    private static final Pattern INSERTING = Pattern.compile("(?U)(?:^|,\\s*)(?:add|insert|put\\s+in|r?ajoute[rz]?|ins[eè]re[rz]?)(?!\\p{L})");
    private static final Pattern NEXT_TO_A_STEP = Pattern.compile("(?U)(?<!\\p{L})(?:before|after|between|avant|apr[eè]s|entre|once|une\\s+fois(?:\\s+que)?|d[eè]s\\s+que)\\s+([^,.;:\\n]+?)(?=\\s+(?:that|which|to|qui|pour|une\\s+[ée]tape)(?!\\p{L})|[,.;:\\n]|$)");
    /** "after", "après", "once", "une fois": what follows is put after a step. */
    private static final Pattern AFTER = Pattern.compile("(?U)(?:after|apr[eè]s|once|une\\s+fois(?:\\s+que)?|d[eè]s\\s+que)(?!\\p{L})");
    /** The login named: step 2, never one of the test's own. */
    private static final Pattern LOGIN = Pattern.compile("(?U)(?<!\\p{L})(?:log(?:ging)?\\s+in|sign(?:ing)?\\s+in|login|connexion|connect\\w*)(?!\\p{L})");
    private static final Pattern CHANGE = Pattern.compile("(?U)(?:change|a\\s+change|change\\s+(?:it|them|the\\s+steps)"
            + "|edit|modify|changer|modifier|modifie|une\\s+modification)\\s*[.!]*");
    private static final Pattern ADD = Pattern.compile("(?U)(?:add|add\\s+(?:it|them|steps|new\\s+steps)|new\\s+steps?"
            + "|ajouter|ajoute|ajoute-les|de\\s+nouvelles\\s+[ée]tapes|nouvelles?\\s+[ée]tapes?)\\s*[.!]*");

    /**
     * Whether a sentence read as steps to add may be a change of the steps it has: something moved to the start or
     * the end; or, naming a step of the test by its words, something put before or after it, done again, put
     * "instead of" it, its check not wanted, or done after it ("put the search before the login"); or naming one as a
     * step, whatever it asks of it ("the payee step"). Never on a test with no step of its own yet, nor for several
     * steps asked at once.
     */
    public static boolean mayBeAChange(String sentence, List<PlanStep> steps) {
        if (steps.isEmpty() || ChatReader.stepsAsked(sentence).size() > 1) return false;
        String lower = ChatReader.polite(sentence).toLowerCase(Locale.ROOT).replace('’', '\'');
        if (ON_THE_PAGE.matcher(lower).find()) return false;
        if (TO_AN_EDGE.matcher(lower).find() || FIRST_OF_ALL.matcher(lower).find()) return true;
        Matcher nextTo = NEXT_TO.matcher(lower);
        if (nextTo.find() && (StepWords.namesAStep(nextTo.group(1), steps, 1) || StepWords.namesAStep(nextTo.group(2), steps, 1))) return true;
        Matcher again = AGAIN.matcher(lower);
        if (again.find() && (STEP_WORD.matcher(again.group(1)).find() || StepWords.namesAStep(again.group(1), steps, 1))) return true;
        Matcher instead = INSTEAD.matcher(lower);
        if (instead.find() && StepWords.namesAStep(instead.group(1), steps, 1)) return true;
        Matcher noCheck = DONT_CHECK.matcher(lower);
        if (noCheck.find() && StepWords.namesAStep(noCheck.group(1), steps, 2)) return true;
        Matcher after = AFTER_DOING.matcher(lower);
        // after the last step: where adding steps puts them already
        if (after.find() && StepWords.namesAStep(after.group(1), steps, 2)
                && !(AFTER.matcher(after.group()).lookingAt() && StepWords.namedBest(after.group(1), steps) == steps.size() - 1)) return true;
        return editsAStep(lower, steps) || namesAStepByItsWords(lower, steps);
    }

    /** True for a change, false for steps to add, null for any other answer. */
    public static Boolean answer(String message) {
        String lower = message.strip().toLowerCase(Locale.ROOT);
        if (CHANGE.matcher(lower).matches()) return true;
        if (ADD.matcher(lower).matches()) return false;
        return null;
    }

    /**
     * Whether a sentence edits a step it names by its words or its place, as each kind of edit says it: taken out, moved
     * to an edge or next to another, swapped, renamed, changed, said what it should do, or a step put before, after or
     * between steps — never a thing taken from a place on the page ("remove the backpack from the cart"), the next step,
     * nor a step put after the last, which adding steps does already.
     */
    private static boolean editsAStep(String said, List<PlanStep> steps) {
        String lower = FILLER.matcher(ChatReader.polite(FILLER.matcher(said).replaceFirst(""))).replaceFirst("").strip();
        lower = JUST.matcher(lower).replaceFirst("");
        if (NO_NEED_TO_CHECK.matcher(lower).find()) return true;
        for (Pattern named : List.of(WRONG_ORDER, STOP_AFTER, MADE_FIRST)) {
            Matcher one = named.matcher(lower);
            if (!one.find()) continue;
            String words = one.group(1) != null ? one.group(1) : one.group(2);
            if (named == STOP_AFTER ? names(words, steps) : STEP_WORD.matcher(words).find() || names(words, steps)) return true;
        }
        // two steps named, one put before the other: never a step to add, which names one thing to do
        Matcher order = ORDER_SAID.matcher(lower);
        if (order.matches() && names(order.group(1), steps) && names(order.group(2), steps)
                && StepWords.namedBest(order.group(1), steps) != StepWords.namedBest(order.group(2), steps)) return true;
        // "make the search press Enter instead of clicking": the step's way changed, named before "instead of"
        Matcher insteadOf = INSTEAD.matcher(lower);
        if (insteadOf.find() && !CORRECTION.matcher(lower).lookingAt() && !NEXT.matcher(lower).find()
                && names(QUOTED.matcher(lower.substring(0, insteadOf.start())).replaceAll(" "), steps)) return true;
        Matcher checkAt = MADE_TO_CHECK_AT.matcher(lower);
        if (checkAt.find() && names(checkAt.group(1), steps)) return true;
        Matcher repeating = REPEATING.matcher(lower);
        if (repeating.matches() && (STEP_WORD.matcher(repeating.group(1)).find() || names(repeating.group(1), steps))) return true;
        Matcher removing = REMOVING.matcher(lower);
        Matcher fromOn = removing.matches() ? FROM_ON.matcher(removing.group(1)) : null;
        if (fromOn != null && fromOn.matches() && names(fromOn.group(1), steps)) return true;
        for (Pattern named : List.of(USELESS, NOTHING_TO_CHECK, MADE_TO_CHECK, NAMED_FIRST)) {
            Matcher one = named.matcher(lower);
            if (one.find() && (STEP_WORD.matcher(one.group(1)).find() || names(one.group(1), steps))) return true;
        }
        Matcher notThat = NOT_THAT_VALUE.matcher(lower);
        if (notThat.find() && names(notThat.group(1), steps)) return true;
        // "type Marseille Saint-Charles as the departure instead": two of a step's words
        Matcher instead = INSTEAD_END.matcher(lower);
        // never a "no" that says what to do next instead, nor the next step: "no, open the cart instead"
        if (instead.find() && !CORRECTION.matcher(lower).lookingAt() && !NEXT.matcher(lower).find()
                && StepWords.namesAStep(QUOTED.matcher(lower.substring(0, instead.start())).replaceAll(" "), steps, 2)) return true;
        if (removing.matches() && (STEP_WORD.matcher(removing.group(1)).find()
                || !A_PLACE_ON_THE_PAGE.matcher(removing.group(1)).find() && names(removing.group(1), steps))) return true;
        Matcher notWanted = NOT_WANTED.matcher(lower);
        if (notWanted.find()) {
            String words = notWanted.group(1) != null ? notWanted.group(1).replaceAll("[\"“”«»]", " ") : notWanted.group(2) != null ? notWanted.group(2) : notWanted.group(3);
            if (STEP_WORD.matcher(words).find() || names(words, steps)) return true;
        }
        Matcher moving = MOVING.matcher(lower);
        if (moving.matches() && !A_PLACE_TO_GO.matcher(moving.group(1)).find() && (STEP_WORD.matcher(moving.group(1)).find() || names(moving.group(1), steps))
                && (moving.group(2) == null || names(moving.group(2), steps))) return true;
        Matcher edge = NAMED_THEN_EDGE.matcher(lower);
        if (edge.matches() && (STEP_WORD.matcher(edge.group(1)).find() || names(edge.group(1), steps))) return true;
        Matcher swapping = SWAPPING.matcher(lower);
        // two things swapped — "swap the dates and the search" —, never one set: "switch the filter to Open"
        if (swapping.matches() && TWO_THINGS.matcher(swapping.group(1)).find() && names(swapping.group(1), steps)) return true;
        Matcher renaming = RENAMING.matcher(lower);
        if (renaming.matches() && (STEP_WORD.matcher(renaming.group(1)).find()
                || !namesANewThing(renaming.group(1), steps) && names(QUOTED.matcher(renaming.group(1)).replaceAll(" "), steps))) return true;
        // rename "Log out" to "Sign out": the step's caption in quotes first
        Matcher quotedFirst = QUOTED.matcher(renaming.matches() ? renaming.group(1) : "");
        if (quotedFirst.lookingAt() && names(quotedFirst.group(), steps)) return true;
        Matcher should = SHOULD.matcher(lower);
        if (should.find() && !NEXT.matcher(should.group(1)).find() && (STEP_WORD.matcher(should.group(1)).find()
                || !SHOWN_ON_THE_SITE.matcher(lower.substring(should.end())).find() && names(should.group(1), steps))) return true;
        Matcher changing = CHANGING.matcher(lower);
        if (changing.matches() && names(changing.group(1), steps)) return true;
        boolean inserting = INSERTING.matcher(lower).find();
        if (inserting || lower.startsWith("before") || lower.startsWith("after") || lower.startsWith("avant") || lower.startsWith("apr")
                || lower.startsWith("between") || lower.startsWith("entre") || lower.startsWith("once") || lower.startsWith("une fois")) {
            Matcher nextTo = NEXT_TO_A_STEP.matcher(QUOTED.matcher(lower).replaceAll(" "));
            while (nextTo.find()) {
                String place = nextTo.group(1);
                if (LOGIN.matcher(place).find() || !names(place, steps)) continue;
                // "after opening the menu, …": a thing done, which AFTER_DOING weighs on two of a step's words
                if (!inserting && place.matches("(?U)^\\p{L}+ing(?!\\p{L}).*")) continue;
                // after the last step: where adding steps puts them already
                if (AFTER.matcher(nextTo.group()).lookingAt() && StepWords.namedBest(place, steps) == steps.size() - 1) continue;
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the sentence names one of the test's steps as a step, by its words — "push the payee step down below the
     * reference", "on peut se passer de l'étape qui ouvre le compte" —, whatever it asks of it: never a page's own step
     * gone to, "go to the payment step".
     */
    private static boolean namesAStepByItsWords(String lower, List<PlanStep> steps) {
        Matcher named = A_STEP_BY_ITS_WORDS.matcher(QUOTED.matcher(lower).replaceAll(" "));
        while (named.find()) {
            String words = named.group(1) != null ? named.group(1) : named.group(2);
            if (ChatReader.TO_A_PAGE_STEP.matcher(lower.substring(0, named.start())).find()) continue;
            if (StepWords.namesAStep(words, steps, 1)) return true;
        }
        return false;
    }

    /**
     * Whether a name is given to something new on the site — "the new page" —, no step of the test being about
     * something new itself: "start a new transfer".
     */
    private static boolean namesANewThing(String words, List<PlanStep> steps) {
        return A_NEW_THING.matcher(words).find() && steps.stream().noneMatch(step -> NEW.matcher(step.action().caption()).find());
    }

    /** Whether words name one of the steps: by their own words — a step's name in quotes too —, or by their place. */
    private static boolean names(String words, List<PlanStep> steps) {
        String plain = words.replaceAll("[\"“”«»]", " ");
        return PLACE.matcher(plain).find() || StepWords.namesAStep(plain, steps, 1);
    }

    private ChangeOrAdd() {}
}
