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
import org.jtools.jtests.core.port.Browser.PageSnapshot;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * A step that can be shown and is likely not the one asked for: why, said to the model, which is asked again. Once for
 * a step: words are counted here, where the model reads the page, so the step it answers next is taken.
 */
final class SecondLook {

    private SecondLook() {}

    /**
     * Why to ask again: the step leads to the page the browser is on, or fills another field than the one the request
     * names. Empty to take the step.
     *
     * @param words     the request's words, in its English too when the model gave it
     * @param firstPage the test's first page: going back there is a step, even from there
     */
    static String at(BrowserStep step, String words, String goal, PageSnapshot page, String firstPage) {
        if (leadsHere(step, page.ariaTree(), page.url()) && !StepAsker.samePage(page.url(), firstPage) && !StepAsker.RELOAD.matcher(goal).find()) {
            return "The browser is on that page already: this step changes nothing. When the request means something else, answer the step that "
                    + "leads there: a tab, a button or a link of this page, whose name may be in another language than the request, or another "
                    + "page. When it is this page that the request asks for, answer the same step again.";
        }
        String named = NamedField.insteadOf(step, words, page.elements());
        return named.isEmpty() ? "" : "The request names the field " + named + ", not " + step.target().describe()
                + ": fill that one, with the value the request gives, written exactly as in it.";
    }

    /** Whether a step leads to the page the browser is on: a navigate to its address, a click on a link to it, as the snapshot tells it. */
    static boolean leadsHere(BrowserStep step, String tree, String currentUrl) {
        if (step.action() == StepAction.NAVIGATE) return StepAsker.samePage(step.value(), currentUrl);
        if (step.action() != StepAction.CLICK || step.target() == null || step.target().text() == null) return false;
        Target target = step.target();
        if (target.kind() != Target.Kind.TEXT && !(target.kind() == Target.Kind.ROLE && "link".equals(target.role()))) return false;
        String[] lines = tree.split("\n");
        boolean found = false;
        for (int i = 0; i + 1 < lines.length; i++) {
            if (!lines[i].strip().startsWith("- link \"" + target.text() + "\"")) continue;
            String address = lines[i + 1].strip();
            if (!address.startsWith("- /url: ") || !StepAsker.samePage(address.substring("- /url: ".length()), currentUrl)) return false;
            found = true;
        }
        return found;
    }
}
