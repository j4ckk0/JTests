package org.jtools.jtests.core.plan;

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
import java.util.Collections;
import java.util.List;

/**
 * The plan's steps reordered or renamed, as {@link PlanEdit}s: each a new list, the one given left as it was.
 */
public final class PlanEdits {

    private PlanEdits() {}

    /** The step at {@code index} with a new explanation. */
    public static List<PlanEdit> renamed(List<PlanEdit> edits, int index, String caption) {
        List<PlanEdit> renamed = new ArrayList<>(edits);
        PlanEdit was = renamed.get(index);
        renamed.set(index, new PlanEdit(was.from(), caption, was.keepExpected()));
        return renamed;
    }

    /** The steps {@code moved} just before or just after {@code target}, which is not one of them, in their order. */
    public static List<PlanEdit> moved(List<PlanEdit> edits, List<PlanEdit> moved, PlanEdit target, boolean before) {
        List<PlanEdit> result = new ArrayList<>(edits);
        result.removeAll(moved);
        result.addAll(result.indexOf(target) + (before ? 0 : 1), moved);
        return result;
    }

    /** The steps {@code moved} first or last, in their order. */
    public static List<PlanEdit> movedToEdge(List<PlanEdit> edits, List<PlanEdit> moved, boolean start) {
        List<PlanEdit> result = new ArrayList<>(edits);
        result.removeAll(moved);
        result.addAll(start ? 0 : result.size(), moved);
        return result;
    }

    /** The two steps at these indexes, each in the other's place. */
    public static List<PlanEdit> swapped(List<PlanEdit> edits, int first, int second) {
        List<PlanEdit> result = new ArrayList<>(edits);
        Collections.swap(result, first, second);
        return result;
    }
}
