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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A value the user asked to replace throughout a test — "use 'Earl Grey' instead of 'Tea'" —, replaced in a step where it
 * stands for that value: what it types, chooses or checks, and its explanation.
 */
public final class ValueReplacement {

    private ValueReplacement() {}

    /**
     * The step with the value replaced where it types, chooses or checks it — a check's text on the page too, "Order
     * saved: Tea" —, and in its explanation: whole words only, never inside a stand-in for the login. What an action
     * clicks is left as it was.
     */
    public static BrowserStep replaced(BrowserStep step, String from, String to) {
        boolean hasValue = step.action() == StepAction.FILL || step.action() == StepAction.SELECT || step.action() == StepAction.EXPECT_TEXT;
        String value = hasValue && step.value() != null ? words(step.value(), from, to) : step.value();
        Target target = step.target();
        if (step.action().isCheck() && target != null && target.kind() != Target.Kind.CSS
                && target.kind() != Target.Kind.TEST_ID) {
            target = new Target(target.kind(), target.role(), words(target.text(), from, to));
        }
        return new BrowserStep(step.action(), target, value, words(step.caption(), from, to));
    }

    /** A stand-in for the login in a step: {{username}}, {{password}}. */
    private static final Pattern STAND_IN = Pattern.compile("\\{\\{[^}]*}}");

    /** The text with every whole word {@code from} — not "1" in "10" — as {@code to}, the stand-ins for the login left whole. */
    public static String words(String text, String from, String to) {
        Pattern word = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(from) + "(?![\\p{L}\\p{N}])");
        String replacement = Matcher.quoteReplacement(to);
        StringBuilder out = new StringBuilder();
        Matcher stand = STAND_IN.matcher(text);
        int at = 0;
        while (stand.find()) {
            out.append(word.matcher(text.substring(at, stand.start())).replaceAll(replacement)).append(stand.group());
            at = stand.end();
        }
        return out.append(word.matcher(text.substring(at)).replaceAll(replacement)).toString();
    }
}
