package org.jtools.jtests.core.step;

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

import java.net.URI;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.WebAddress;

/**
 * Reads a language model's answer as the next step of a test — or a step stored in a plan —, and refuses anything
 * outside the closed set {@link StepAction} and {@link Target} describe: the model's words are data, never code, and
 * the page it read may have tried to steer it. Each refusal says why in words meant for the model, which is asked again with them.
 */
public final class StepParser {

    /** The ARIA roles Playwright's {@code getByRole} knows (its {@code AriaRole}): a role outside them finds nothing. */
    public static final Set<String> ARIA_ROLES = Set.of("alert", "alertdialog", "application", "article", "banner",
            "blockquote", "button", "caption", "cell", "checkbox", "code", "columnheader", "combobox", "complementary",
            "contentinfo", "definition", "deletion", "dialog", "directory", "document", "emphasis", "feed", "figure",
            "form", "generic", "grid", "gridcell", "group", "heading", "img", "insertion", "link", "list", "listbox",
            "listitem", "log", "main", "marquee", "math", "meter", "menu", "menubar", "menuitem", "menuitemcheckbox",
            "menuitemradio", "navigation", "none", "note", "option", "paragraph", "presentation", "progressbar", "radio",
            "radiogroup", "region", "row", "rowgroup", "rowheader", "scrollbar", "search", "searchbox", "separator",
            "slider", "spinbutton", "status", "strong", "subscript", "superscript", "switch", "tab", "table", "tablist",
            "tabpanel", "term", "textbox", "time", "timer", "toolbar", "tooltip", "tree", "treegrid", "treeitem");

    /** A key as Playwright's {@code press} names it: {@code Enter}, {@code Control+A}, {@code ArrowDown}. */
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9]+(\\+[A-Za-z0-9]+)*");
    /** The longest explanation a step may have: a sentence or two. */
    public static final int MAX_CAPTION = 300;
    private static final int MAX_TEXT = 500;
    /** The longest value a step may type: a plan holds no more. */
    public static final int MAX_VALUE = 2000;
    private static final String DONE = "done";
    /** The closed sets, as the model is told them when it strays: from the enums, so that they never drift. */
    private static final String ACTIONS = Arrays.stream(StepAction.values())
            .filter(action -> !action.isOfAField()).map(StepAction::jsonName).collect(Collectors.joining(", "));
    private static final String KINDS = Arrays.stream(Target.Kind.values()).map(Target.Kind::jsonName).collect(Collectors.joining(", "));

    private static final Pattern LISTED = Pattern.compile("(?:- )?[a-z]+ [\"']");

    /** Quotes a small model leaves bare in a string: an item told as the list tells it, an attribute's value in a selector. */
    private static final Pattern BARE_ITEM = Pattern.compile("\" ?\\(of \"([^\"]*)\"\\)(?=\\s*[,}])");
    private static final Pattern BARE_ATTRIBUTE = Pattern.compile("(\\[[\\w-]+[~|^$*]?=)\"([^\"\\]]*)\"]");

    private StepParser() {}

    /**
     * The next step a model's answer names: the JSON object in it (code fences and words around it ignored), checked
     * field by field. A {@code navigate} must stay on the application's origin.
     */
    public static NextStep parse(String answer, URI applicationOrigin) throws InvalidStepException {
        return fromJson(jsonObjectIn(answer), applicationOrigin, false);
    }

    /** The value an answer gives, whatever its action: a click's step has none, though a model may give what to type. Empty for none. */
    public static String valueIn(String answer) {
        try {
            String value = string(jsonObjectIn(answer), "value", MAX_VALUE);
            return value == null ? "" : value.strip();
        } catch (InvalidStepException none) {
            return "";
        }
    }

    /**
     * A step stored in a plan, or one the user showed, read with the very checks a model's answer goes through: a
     * file, or a page's words, is not trusted either. Two things more are allowed than of a model: a {@code fill} with an
     * empty value, which empties the field — what a test's variant tries, never a step a model proposes —, and the
     * checks of a field, which JTests writes itself ({@link StepAction#isOfAField}).
     */
    public static BrowserStep stored(Map<?, ?> json, URI applicationOrigin) throws InvalidStepException {
        if (fromJson(json, applicationOrigin, true) instanceof NextStep.Proposed(BrowserStep step)) return step;
        throw new InvalidStepException("A plan's step is an action, not \"done\".");
    }

    private static NextStep fromJson(Map<?, ?> json, URI applicationOrigin, boolean stored) throws InvalidStepException {
        String actionName = string(json, "action", 40);
        if (actionName == null) throw new InvalidStepException("The answer has no \"action\".");
        if (DONE.equals(actionName)) {
            String summary = string(json, "summary", MAX_CAPTION);
            if (summary == null) summary = string(json, "caption", MAX_CAPTION);
            return new NextStep.Finished(summary == null ? "" : summary);
        }
        StepAction named = StepAction.fromJsonName(actionName).filter(action -> stored || !action.isOfAField()).orElseThrow(() -> new InvalidStepException(
                "\"" + actionName + "\" is not an action: use one of " + ACTIONS + ", done."));
        // a small model writes a navigate's URL as its target — {"by": "url", "value": "/orders"} —, or names the link
        // to follow as its target without a URL, which is a click on it
        String urlAsTarget = named == StepAction.NAVIGATE && json.get("value") == null ? urlTarget(json.get("target")) : null;
        StepAction action = named == StepAction.NAVIGATE && json.get("value") == null && urlAsTarget == null && json.get("target") != null
                ? StepAction.CLICK : named;
        // an expect_text without the text expected is a check that the element is shown: what a small model means
        if (action == StepAction.EXPECT_TEXT && (json.get("value") == null || "".equals(json.get("value")))) action = StepAction.EXPECT_VISIBLE;
        String caption = string(json, "caption", MAX_CAPTION);
        if (caption == null || caption.isBlank()) throw new InvalidStepException("The step has no \"caption\" for the user.");
        Target target = action.needsTarget() ? target(json.get("target")) : null;
        String value = urlAsTarget != null ? urlAsTarget : action.needsValue() ? string(json, "value", MAX_VALUE) : null;
        if (action.needsValue() && (value == null || value.isEmpty()) && !(stored && action == StepAction.FILL && "".equals(value))) {
            throw new InvalidStepException("A \"" + action.jsonName() + "\" step needs a \"value\".");
        }
        if (action == StepAction.PRESS && !KEY.matcher(value).matches()) {
            throw new InvalidStepException("\"" + value + "\" is not a key: name one as Playwright does, Enter or Control+A.");
        }
        if (action == StepAction.NAVIGATE) value = sameOriginUrl(value, applicationOrigin);
        return new NextStep.Proposed(new BrowserStep(action, target, value, caption.strip()));
    }

    /** The URL of a target written {"by": "url", "value": "/orders"}, or null. */
    private static String urlTarget(Object target) {
        if (target instanceof Map<?, ?> map && "url".equals(map.get("by"))) {
            for (String key : new String[] {"value", "text", "url", "name"}) {
                if (map.get(key) instanceof String url && !url.isBlank() && url.length() <= MAX_VALUE) return url;
            }
        }
        return null;
    }

    /**
     * The first JSON object of an answer, whole: what a small model writes after it — a second object, a brace too
     * many, words — left aside, as the words before it are. The object then goes through every check: nothing is
     * trusted more for being found this way.
     */
    public static Map<?, ?> jsonObjectIn(String answer) throws InvalidStepException {
        if (answer == null) throw new InvalidStepException("The answer is empty.");
        int start = answer.indexOf('{');
        if (start < 0) throw new InvalidStepException("The answer holds no JSON object.");
        int end = endOfObject(answer, start);
        if (end < 0) end = answer.lastIndexOf('}');
        if (end < start) throw new InvalidStepException("The answer holds no JSON object.");
        try {
            if (Json.parse(answer.substring(start, end + 1)) instanceof Map<?, ?> map) return map;
        } catch (RuntimeException malformed) {
            String quoted = BARE_ATTRIBUTE.matcher(BARE_ITEM.matcher(answer).replaceAll(" (of '$1')\"")).replaceAll("$1'$2']");
            if (!quoted.equals(answer)) return jsonObjectIn(quoted);
            throw new InvalidStepException("The JSON object is malformed: " + malformed.getMessage());
        }
        throw new InvalidStepException("The answer holds no JSON object.");
    }

    /**
     * Where the object opened at {@code start} closes: its matching brace, the braces in its strings not counted; -1
     * when it never closes.
     */
    static int endOfObject(String text, int start) {
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') i++;
                else if (c == '"') inString = false;
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static Target target(Object json) throws InvalidStepException {
        if (!(json instanceof Map<?, ?> target)) throw new InvalidStepException("The step needs a \"target\" object.");
        String by = string(target, "by", 20);
        String text = string(target, "name", MAX_TEXT);
        if (text == null) text = string(target, "text", MAX_TEXT);
        // a small model writes a selector under its own key — {"by": "css", "css": "#add"} —, or leaves "by" out for it
        String selector = string(target, "css", MAX_TEXT);
        if (selector == null) selector = string(target, "selector", MAX_TEXT);
        if ((text == null || text.isEmpty()) && selector != null) {
            text = selector;
            if (by == null) by = Target.Kind.CSS.jsonName();
        }
        if (text == null || text.isEmpty()) throw new InvalidStepException("The target needs a \"name\" or a \"text\".");
        if (Target.Kind.CSS.jsonName().equals(by)) text = asSelector(text);
        for (Target.Kind kind : Target.Kind.values()) {
            if (!kind.jsonName().equals(by)) continue;
            if (kind != Target.Kind.ROLE) return Target.of(kind, text);
            String role = string(target, "role", 40);
            if (role == null || !ARIA_ROLES.contains(role)) {
                throw new InvalidStepException("\"" + role + "\" is not an ARIA role Playwright knows.");
            }
            return Target.role(role, text);
        }
        // a small model writes the role itself as "by" — {"by": "link", "name": "Orders"} —, or leaves "by" out for a role
        if (by != null && ARIA_ROLES.contains(by)) return Target.role(by, text);
        if (by == null && target.get("role") instanceof String role && ARIA_ROLES.contains(role)) return Target.role(role, text);
        throw new InvalidStepException("\"by\" is one of " + KINDS + "; not \"" + by + "\".");
    }

    /** Whether Playwright knows that ARIA role. */
    public static boolean isAriaRole(String role) {
        return ARIA_ROLES.contains(role);
    }

    /** A selector as the list of the page's elements shows it, copied whole: its "css=" and its item left out. */
    private static String asSelector(String listed) {
        String selector = listed.strip();
        if (selector.startsWith("css=")) selector = selector.substring(4);
        // a whole line, its role and its name before: no selector, but the element it names is found in the list
        if (LISTED.matcher(selector).lookingAt()) return selector;
        int item = selector.indexOf(" (of \"");
        return (item < 0 ? selector : selector.substring(0, item)).strip();
    }

    private static String sameOriginUrl(String value, URI applicationOrigin) throws InvalidStepException {
        URI url;
        try {
            url = WebAddress.parsed(value.strip(), applicationOrigin::resolve);
        } catch (IllegalArgumentException malformed) {
            throw new InvalidStepException("\"" + value + "\" is not a URL.");
        }
        if (!WebAddress.isOn(url, applicationOrigin)) {
            throw new InvalidStepException("A test stays on " + applicationOrigin + ": " + value + " is elsewhere.");
        }
        // the username stands in a page's path or query alone: elsewhere it would choose the server
        String written = WebAddress.withPlaceholder(url.toString());
        if (WebAddress.pathOn(written, applicationOrigin) == null) throw new InvalidStepException("\"" + value + "\" is not a URL of " + applicationOrigin + ".");
        return written;
    }

    private static String string(Map<?, ?> json, String key, int maxLength) throws InvalidStepException {
        Object value = json.get(key);
        if (value == null) return null;
        if (!(value instanceof String text)) throw new InvalidStepException("\"" + key + "\" must be a string.");
        if (text.length() > maxLength) throw new InvalidStepException("\"" + key + "\" is longer than " + maxLength + " characters.");
        return text;
    }
}
