package org.jtools.jtests.core.sitemap;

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

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * What JTests never clicks on its own, by its name and its address: a way out, a deletion, a change of the site's
 * language, a button that acts. The browser sends reads only while a site is mapped, but a read may do such things too.
 */
public final class RiskyNames {

    /** A way out, wherever a link's name or address says it: never followed — the map would go on logged out. */
    private static final Pattern WAY_OUT = Pattern.compile("(?iu)(^|\\W)(log\\s*-?\\s*out|log\\s*-?\\s*off|sign\\s*-?\\s*out|logout|signout|"
            + "d[ée]connexion|se\\s+d[ée]connecter)(\\W|$)");
    /**
     * What deletes, empties or undoes something: never followed when a link's name starts with it — "Empty cart",
     * "Reset App State" — or its address says it; "Cart, empty" only tells how the cart is.
     */
    private static final Pattern UNDOES = Pattern.compile("(?iu)(delete|remove|reset|clear|empty|cancel|unsubscribe|supprimer|effacer|vider|annuler)(?!\\p{L})");
    /**
     * What a link a script follows does when its name starts with it: an action, not a way to a page — "Add to cart",
     * "Buy now", "Save". Never clicked; a link with an address only opens its page.
     */
    private static final Pattern ACTS = Pattern.compile("(?iu)(add|buy|order|pay|submit|send|save|confirm|check\\s*out|checkout|finish|place|"
            + "purchase|subscribe|book|vote|like|follow|accept|apply|upload|post|publish|approve|register|sign\\s*up|create|update|edit|"
            + "rename|move|archive|restore|start|stop|run|ajouter|acheter|commander|payer|envoyer|valider|enregistrer|confirmer|"
            + "cr[ée]er|modifier|s'inscrire)(?!\\p{L})");
    /**
     * A form's button that opens another form rather than sending this one, though named like an action: "Add an
     * address", "Edit the delivery".
     */
    private static final Pattern OPENS_A_FORM = Pattern.compile("(?iu)(add|edit|ajouter|modifier)(?!\\p{L})");
    /** How a button that opens something ends, though named like an action: "Create…". */
    private static final Pattern ASKS_MORE = Pattern.compile("(…|\\.\\.\\.)\\s*$");
    private static final Pattern LANGUAGE_IN_ADDRESS = Pattern.compile("(?i)[?&](lang|language|locale|hl)=");
    /** How each language calls itself, in lower case, those of a few letters aside: they may be anything. */
    private static final Set<String> LANGUAGES = Arrays.stream(Locale.getAvailableLocales())
            .map(locale -> locale.getDisplayLanguage(locale).toLowerCase(Locale.ROOT)).filter(name -> name.length() >= 4 || name.matches("(?U).*[^\\p{ASCII}].*"))
            .collect(Collectors.toUnmodifiableSet());
    private static final Pattern UNDOES_IN_ADDRESS = Pattern.compile("(?i)(^|[^a-z])(delete|remove|reset|clear|empty|cancel|unsubscribe)([^a-z]|$)");

    private RiskyNames() {}

    /** Whether that is how a language calls itself, alone or with its country: "Français", "Português do Brasil". */
    static boolean isALanguage(String name) {
        String called = name.strip().toLowerCase(Locale.ROOT);
        return LANGUAGES.contains(called) || LANGUAGES.contains(called.split("[\\s(]", 2)[0]) || called.startsWith("bahasa ");
    }

    /**
     * Whether a link is never followed: a way out, one that deletes, empties or undoes something, or one that changes
     * the site's language — which a site may keep for the account, by a mere read.
     */
    public static boolean risky(String name, String href) {
        String address = href == null ? "" : href;
        if (WAY_OUT.matcher(name).find() || WAY_OUT.matcher(address).find()) return true;
        return UNDOES.matcher(name.strip()).lookingAt() || UNDOES_IN_ADDRESS.matcher(address).find()
                || LANGUAGE_IN_ADDRESS.matcher(address).find() || isALanguage(name);
    }

    /** Whether a button of a form is pressed: not one that sends it, nor a way out or a deletion; "Add", "Edit" are. */
    static boolean pressable(String name) {
        String stripped = name.strip();
        if (stripped.isEmpty() || risky(stripped, "")) return false;
        return !acts(stripped) || OPENS_A_FORM.matcher(stripped).lookingAt();
    }

    /** Whether a name starts like an action rather than a way to a page: "Add to cart". */
    static boolean acts(String name) { return ACTS.matcher(name).lookingAt(); }

    /** Whether a button's name ends as one that opens something does: "Create…". */
    static boolean asksMore(String name) { return ASKS_MORE.matcher(name).find(); }
}
