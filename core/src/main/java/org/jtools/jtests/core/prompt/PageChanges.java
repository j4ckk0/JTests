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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a step changed on the page: the lines of its accessibility tree that went away and those that appeared. A
 * small model, told "button \"Add to cart\" went, button \"Remove\" came, the cart says 1", knows the step worked and
 * what to check — and does not do it again.
 */
public final class PageChanges {

    /** The most lines said each way: a step that changes the whole page says so in fewer. */
    static final int MAX_LINES = 25;

    private PageChanges() {}

    /** The lines that went ("- …") and came ("+ …") between the two trees; empty when nothing changed. */
    public static String between(String before, String after) {
        List<String> gone = gone(before, after);
        List<String> came = gone(after, before);
        StringBuilder changes = new StringBuilder();
        gone.stream().limit(MAX_LINES).forEach(line -> changes.append("- ").append(line).append('\n'));
        if (gone.size() > MAX_LINES) changes.append("- … and ").append(gone.size() - MAX_LINES).append(" more lines\n");
        came.stream().limit(MAX_LINES).forEach(line -> changes.append("+ ").append(line).append('\n'));
        if (came.size() > MAX_LINES) changes.append("+ … and ").append(came.size() - MAX_LINES).append(" more lines\n");
        return changes.toString();
    }

    /** The lines of the first tree that the second has no longer, in order; the two the other way round, those that came. */
    public static List<String> gone(String before, String after) { return missing(lines(before), lines(after)); }

    private static List<String> lines(String tree) {
        List<String> lines = new ArrayList<>();
        for (String line : tree.split("\n")) {
            String kept = line.strip();
            if (kept.startsWith("- ")) kept = kept.substring(2);
            if (!kept.isEmpty() && !kept.startsWith("/url:")) lines.add(kept);
        }
        return lines;
    }

    /** The lines of {@code these} that {@code those} has fewer times, in order. */
    private static List<String> missing(List<String> these, List<String> those) {
        Map<String, Integer> left = new HashMap<>();
        for (String line : those) left.merge(line, 1, Integer::sum);
        List<String> missing = new ArrayList<>();
        for (String line : these) {
            Integer count = left.get(line);
            if (count == null || count == 0) missing.add(line);
            else left.put(line, count - 1);
        }
        return missing;
    }
}
