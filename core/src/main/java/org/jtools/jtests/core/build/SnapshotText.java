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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * What a check means when its text is one the page's snapshot shows and no element holds as it is: the snapshot leaves
 * out a tag written in a sentence, puts two elements side by side on one line, and marks a ticked box "[checked]". The
 * model copied what it read; the check is made on the element that shows it.
 */
final class SnapshotText {

    /** A line of the snapshot that shows a text: {@code - text: 3 items}, {@code - paragraph: Saved}. */
    private static final Pattern SHOWN = Pattern.compile("- [a-z]+(?: \\[[^\\]]*])*: (.+)");
    /** The mark of a ticked box, copied with its name. */
    private static final Pattern TICKED = Pattern.compile("(.+?)\"? ?\\[checked]");
    /** A box in the snapshot, ticked. */
    private static final Pattern TICKED_BOX = Pattern.compile("'?(checkbox|radio|switch|menuitemcheckbox|menuitemradio) \"(.+)\" .*\\[checked].*");
    /** Words that ask that something is not so: a box ticked now is then what the test should find wrong. */
    private static final Pattern DENIED = Pattern.compile("(?iuU)\\b(?:not|no|never|un(?:ticked|checked|selected)|pas|plus|aucune?|jamais|d[ée]coch\\w+)\\b|n['’]t\\b");

    private SnapshotText() {}

    /**
     * The check, which finds no element as it is, on the one that shows its text; null when the snapshot shows no such
     * text, or no single element does: what the page does not show may be the defect the test is there to find.
     */
    static BrowserStep found(BrowserStep step, String tree, String request, Browser browser) throws BrowserException {
        Target target = step.target();
        if (target.kind() == Target.Kind.CSS || target.kind() == Target.Kind.TEST_ID || target.text() == null) return null;
        BrowserStep ticked = ticked(step, tree, request, browser);
        if (ticked != null) return ticked;
        if (target.kind() != Target.Kind.TEXT) return null;
        String text = oneSpaced(target.text());
        String value = step.action() == StepAction.EXPECT_TEXT ? oneSpaced(step.value()) : text;
        // an element that shows the text without the value expected would make a check that fails for no defect
        if (text.isEmpty() || value.isEmpty() || !text.contains(value) || !isShown(text, tree)) return null;
        for (String selector : List.of(":text(" + quoted(text) + "):visible", ":text-is(" + quoted(value) + "):visible")) {
            Target shown = Target.of(Target.Kind.CSS, selector);
            if (browser.count(shown) == 1) return new BrowserStep(step.action(), shown, step.value(), step.caption());
        }
        return null;
    }

    /** The check that a box is ticked, for one that copies the snapshot's mark of it; null when the page has no such box ticked. */
    private static BrowserStep ticked(BrowserStep step, String tree, String request, Browser browser) throws BrowserException {
        Matcher marked = TICKED.matcher(step.target().text().strip());
        if (!marked.matches() || DENIED.matcher(request).find()) return null;
        for (String line : tree.split("\n")) {
            Matcher box = TICKED_BOX.matcher(item(line));
            if (!box.matches()) continue;
            String copied = oneSpaced(marked.group(1)), name = oneSpaced(box.group(2));
            if (!copied.equals(name) && !copied.endsWith("\"" + name)) continue;
            Target target = Target.role(box.group(1), box.group(2));
            if (browser.count(target) == 1) return new BrowserStep(StepAction.EXPECT_TICKED, target, null, step.caption());
        }
        return null;
    }

    private static boolean isShown(String text, String tree) {
        return tree.lines().map(line -> SHOWN.matcher(line.strip())).filter(Matcher::matches)
                .anyMatch(line -> oneSpaced(line.group(1).replace("\\\"", "\"")).contains(text));
    }

    private static String item(String line) {
        String item = line.strip();
        return item.startsWith("- ") ? item.substring(2) : item;
    }

    private static String oneSpaced(String text) { return text == null ? "" : text.strip().replaceAll("\\s+", " "); }

    private static String quoted(String text) { return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
}
