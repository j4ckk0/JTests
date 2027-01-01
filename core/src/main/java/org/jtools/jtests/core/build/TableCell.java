package org.jtools.jtests.core.build;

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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * A count a check expects beside a name — "Gardeners" to show "1 member" —, where the page has a table: the row of that
 * name, and the column that counts members. The page writes "1" there and "members" once, over the column, so the check
 * as the model writes it would never hold.
 */
final class TableCell {

    /** A count and what is counted: "1 member", "3 open orders". */
    private static final Pattern COUNT = Pattern.compile("(\\d+)\\s+(\\p{L}[\\p{L}\\s'’-]*)");
    /** A line of the tree: its indent, its role, and its name if any. */
    private static final Pattern LINE = Pattern.compile("( *)- '?([a-z]+)(?: \"((?:[^\"\\\\]|\\\\.)*)\")?.*");
    private static final String HEADER = "columnheader";

    private TableCell() {}

    /**
     * The check of the cell that holds the count; null when the step is no such check, or when no single table, row and
     * column are meant. The number expected stays the one asked for: another one in the cell is a defect to find.
     */
    static BrowserStep of(BrowserStep step, String tree, Browser browser) throws BrowserException {
        if (step.action() != StepAction.EXPECT_TEXT || step.value() == null || step.target() == null || step.target().text() == null
                || step.target().kind() == Target.Kind.CSS || step.target().kind() == Target.Kind.TEST_ID) return null;
        Matcher count = COUNT.matcher(step.value().strip());
        // a page that writes the count in words has it somewhere: the check is right as it is
        if (!count.matches() || tree.contains(step.value().strip())) return null;
        String name = step.target().text().strip();
        List<String> counted = StepWords.words(count.group(2));
        int column = 0;
        List<List<String>> rows = rows(tree);
        List<String> headers = List.of();
        for (List<String> row : rows) {
            if (row.getFirst().equals(HEADER)) {
                headers = row.subList(1, row.size());
                continue;
            }
            if (!row.contains(name)) continue;
            int found = 0;
            for (int i = 0; i < headers.size(); i++) {
                if (!StepWords.shares(counted, StepWords.words(headers.get(i)))) continue;
                if (found != 0) return null;
                found = i + 1;
            }
            // the row's cells follow its role, which stands first
            if (found == 0 || found >= row.size() || !row.get(found).matches("\\d+") || column != 0) return null;
            column = found;
        }
        if (column == 0) return null;
        Target cell = Target.of(Target.Kind.CSS, "tr:has(:text-is(" + SnapshotText.quoted(name) + ")) > :nth-child(" + column + ")");
        return browser.count(cell) == 1 ? new BrowserStep(StepAction.EXPECT_TEXT, cell, count.group(1), step.caption()) : null;
    }

    /** The rows of the page's tables, in order: the role of its cells, a header's or not, then the name of each, empty for none. */
    private static List<List<String>> rows(String tree) {
        List<List<String>> rows = new ArrayList<>();
        int row = -1;
        int cells = -1;
        for (String text : tree.split("\n")) {
            Matcher line = LINE.matcher(text);
            if (!line.matches()) continue;
            int indent = line.group(1).length();
            String role = line.group(2);
            if (role.equals("row")) {
                row = indent;
                cells = -1;
            } else if (indent <= row) {
                row = -1;
            } else if (row >= 0 && (cells < 0 || indent == cells) && (role.equals(HEADER) || role.equals("cell") || role.equals("rowheader"))) {
                if (cells < 0) rows.add(new ArrayList<>(List.of(role)));
                cells = indent;
                rows.getLast().add(line.group(3) == null ? "" : line.group(3).strip());
            }
        }
        return rows;
    }
}
