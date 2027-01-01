package org.jtools.jtests.core;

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

/**
 * A job on a thread of its own that the user can ask to stop. The job looks at {@link #stopAsked()} between its steps,
 * and runs each of its waits — a model's answer, a browser's steps — through {@link #waitFor}, which the stop
 * interrupts at once. The interruption never outlives the wait: the job writes its files after one, and a flag left
 * set would make those writes fail. One object per job: the next job starts with a new one, not asked to stop.
 */
public final class StoppableWork {

    /** A wait: its result, or a failure of its own — a model's {@code ModelException}, for one. */
    @FunctionalInterface
    public interface Wait<T, E extends Exception> {
        T get() throws E;
    }

    /** How a wait ends when the job was asked to stop: its message is the one the job was given for that. */
    public static final class Stopped extends JTestsException {
        Stopped(String message) {
            super(message);
        }
    }

    private final String stoppedMessage;
    private volatile boolean stopAsked;
    /** The job's thread while it waits, which a stop interrupts; null between waits. Read and set under the lock only. */
    private Thread waiting;
    private final Object lock = new Object();

    /** {@code stoppedMessage}: what the user reads when a wait ends with the stop. */
    public StoppableWork(String stoppedMessage) {
        this.stoppedMessage = stoppedMessage;
    }

    /** Asks the job to stop: the wait under way, if any, is interrupted. Never waits for the job. */
    public void stop() {
        stopAsked = true;
        synchronized (lock) {
            if (waiting != null) waiting.interrupt();
        }
    }

    public boolean stopAsked() { return stopAsked; }

    /**
     * The wait's result, unless the job is asked to stop: then a wait not begun yet is refused, and one that fails
     * after the stop — the interruption makes it fail — ends with {@link Stopped}; any other failure is passed on as
     * it is. A wait that ends with its result keeps it, even when the stop came meanwhile: what it did is done. The
     * thread is registered before the stop is looked at, so that a stop asked in between still interrupts it; and its
     * interruption is cleared as it leaves, under the same lock as the stop's, so that none lands after.
     */
    public <T, E extends Exception> T waitFor(Wait<T, E> wait) throws E {
        synchronized (lock) {
            waiting = Thread.currentThread();
        }
        try {
            if (stopAsked) throw new Stopped(stoppedMessage);
            return wait.get();
        } catch (Exception failed) {
            if (stopAsked) throw new Stopped(stoppedMessage);
            throw failed;
        } finally {
            synchronized (lock) {
                waiting = null;
                // an interruption that came as the wait ended is not carried on to what follows
                Thread.interrupted();
            }
        }
    }
}
