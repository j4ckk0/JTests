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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.TestPlan;

/**
 * The orders of the chat that changed the test worked on, to undo and redo: each one the test's plan before it and
 * after it, with the words that asked it. One order is one change, however many steps it added. A history only holds
 * while the test is as it left it: once the test changed elsewhere — its page, another test worked on —, it is
 * forgotten, so that an undo never puts back a plan over a change it did not see. Called from the request threads and
 * the builder's: every method holds its lock.
 */
final class ChangeHistory {

    /** The most orders kept to undo: the oldest are forgotten first. */
    static final int MOST = 50;

    /** An order that changed the test: its plan before and after, and the words that asked it, scrubbed of the login: undo says them once the site may be closed. */
    record Change(TestPlan before, TestPlan after, Said said) {}

    private final Deque<Change> done = new ArrayDeque<>();
    private final Deque<Change> undone = new ArrayDeque<>();

    /**
     * An order taken: kept to undo when it changed the test — a refused one, or one that added nothing, did not —, and
     * what was undone before it can no longer be redone. A test begun by this order has nothing to go back to.
     */
    synchronized void record(TestPlan before, TestPlan after, Said said) {
        if (before == null || after == null || before.equals(after)) return;
        done.push(new Change(before, after, said));
        while (done.size() > MOST) done.removeLast();
        undone.clear();
    }

    /** The last order, to undo, while the test is as it left it ({@code now}); none otherwise, the history forgotten. */
    synchronized Optional<Change> toUndo(TestPlan now) {
        if (!done.isEmpty() && !done.peek().after().equals(now)) forget();
        return Optional.ofNullable(done.peek());
    }

    /** The last order undone, to redo, while the test is as the undo left it ({@code now}); none otherwise, the history forgotten. */
    synchronized Optional<Change> toRedo(TestPlan now) {
        if (!undone.isEmpty() && !undone.peek().before().equals(now)) forget();
        return Optional.ofNullable(undone.peek());
    }

    /** That order undone: it can be redone. */
    synchronized void undid(Change change) {
        if (done.peek() == change) undone.push(done.pop());
    }

    /** That order done again: it can be undone. */
    synchronized void redid(Change change) {
        if (undone.peek() == change) done.push(undone.pop());
    }

    /** Nothing to undo nor redo: another test is worked on. */
    synchronized void forget() {
        done.clear();
        undone.clear();
    }
}
