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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The cell of a table that holds the count a check expects beside a name. */
class TableCellTest {

    private static final String TREE = """
            - table:
              - rowgroup:
                - row "Sort by Name Members":
                  - columnheader
                  - columnheader "Sort by Name":
                    - button "Sort by Name": Name
                  - columnheader "Members"
                  - columnheader
              - rowgroup:
                - row "Gardeners 1 Edit":
                  - cell "Photo":
                    - img "Photo"
                  - cell "Gardeners":
                    - link "Gardeners":
                      - /url: /teams/1
                  - cell "1"
                  - cell "Edit"
                - row "Bakers 12 Edit":
                  - cell
                  - cell "Bakers"
                  - cell "12"
                  - cell "Edit"
            - text: Teams share their dashboards
            """;

    private static BrowserStep of(String name, String value, String tree) throws Exception {
        return TableCell.of(new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.TEXT, name), value, "Count them"), tree, new BuildSessionTest.FakeBrowser());
    }

    private static BrowserStep cell(String name, String count) {
        return new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "tr:has(:text-is(\"" + name + "\")) > :nth-child(3)"), count, "Count them");
    }

    @Test
    void checksTheCountInItsColumn() throws Exception {
        assertEquals(cell("Gardeners", "1"), of("Gardeners", "1 member", TREE));
        assertEquals(cell("Bakers", "4"), of("Bakers", "4 members", TREE), "the count asked for, though the page shows another");
    }

    @Test
    void leavesACheckThatNoColumnAnswers() throws Exception {
        assertNull(of("Gardeners", "1 order", TREE), "no column of that");
        assertNull(of("Plumbers", "1 member", TREE), "no row of that name");
        assertNull(of("Gardeners", "member", TREE), "no count");
        assertNull(of("Gardeners", "1 member", TREE + "- text: Gardeners has 1 member\n"), "the page writes it so");
        assertNull(of("Gardeners", "1 member", TREE + TREE), "two tables have it");
        assertNull(of("Gardeners", "1 member", TREE.replace("cell \"1\"", "cell \"Lea\"")), "the column holds names, no count");
    }
}
