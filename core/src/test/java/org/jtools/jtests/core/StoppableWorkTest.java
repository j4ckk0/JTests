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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;

class StoppableWorkTest {

    private static final String STOPPED = "Stopped.";

    @Test
    void aStopEndsTheWaitAtOnce() throws Exception {
        StoppableWork work = new StoppableWork(STOPPED);
        CountDownLatch waiting = new CountDownLatch(1);
        AtomicReference<Throwable> ended = new AtomicReference<>();
        AtomicBoolean interruptedAfter = new AtomicBoolean(true);
        Thread job = Thread.ofPlatform().start(() -> {
            try {
                work.waitFor(() -> {
                    waiting.countDown();
                    try {
                        Thread.sleep(60_000);
                    } catch (InterruptedException interrupted) {
                        // as the models do: the interruption kept, and a failure of their own
                        Thread.currentThread().interrupt();
                        throw new IOException("Interrupted while answering.");
                    }
                    throw new AssertionError("the wait is given up");
                });
            } catch (Throwable thrown) {
                ended.set(thrown);
            }
            interruptedAfter.set(Thread.currentThread().isInterrupted());
        });
        assertTrue(waiting.await(5, TimeUnit.SECONDS), "the job waits");

        long stoppedAt = System.nanoTime();
        work.stop();
        job.join(5_000);
        assertFalse(job.isAlive(), "the wait is given up");
        assertTrue(System.nanoTime() - stoppedAt < 2_000_000_000L, "stopped without waiting for the end of the wait");
        assertInstanceOf(StoppableWork.Stopped.class, ended.get(), "the wait ends with the stop, not its own failure");
        assertEquals(STOPPED, ended.get().getMessage());
        assertFalse(interruptedAfter.get(), "the interruption does not outlive the wait");
    }

    @Test
    void aStopAskedBeforeTheWaitRefusesIt() {
        StoppableWork work = new StoppableWork(STOPPED);
        work.stop();
        AtomicBoolean waited = new AtomicBoolean();

        StoppableWork.Stopped stopped = assertThrows(StoppableWork.Stopped.class, () -> work.waitFor(() -> {
            waited.set(true);
            return "answered";
        }));
        assertEquals(STOPPED, stopped.getMessage());
        assertFalse(waited.get(), "the wait is not begun");
        assertFalse(Thread.interrupted(), "nothing is interrupted");
    }

    @Test
    void withoutAStopAWaitEndsAsItDoes() throws Exception {
        StoppableWork work = new StoppableWork(STOPPED);

        assertEquals("answered", work.waitFor(() -> "answered"));
        IOException failure = assertThrows(IOException.class, () -> work.waitFor(() -> {
            throw new IOException("No answer.");
        }));
        assertEquals("No answer.", failure.getMessage());
        assertFalse(work.stopAsked());
    }

    @Test
    void aWaitThatEndsWithItsResultKeepsItAndNoInterruption() throws Exception {
        StoppableWork work = new StoppableWork(STOPPED);

        // the stop lands while the wait is still under way, which then ends as if it had not seen it
        String answer = work.waitFor(() -> {
            Thread stopper = Thread.ofPlatform().start(work::stop);
            spinUntil(() -> Thread.currentThread().isInterrupted(), "the stop interrupts the wait");
            spinUntil(() -> !stopper.isAlive(), "the stop ends");
            return "answered";
        });
        assertEquals("answered", answer, "what the wait did is done");
        assertTrue(work.stopAsked());
        assertFalse(Thread.interrupted(), "the interruption does not outlive the wait");
    }

    @Test
    void aStopAsTheWaitEndsLeavesNoInterruption() {
        for (int round = 0; round < 2_000; round++) {
            StoppableWork work = new StoppableWork(STOPPED);
            AtomicBoolean ready = new AtomicBoolean();
            AtomicBoolean ending = new AtomicBoolean();
            // the stopper is already running, and the rounds spread its stop: while the wait ends, as it leaves, or after
            int delay = round % 400;
            Thread stopper = Thread.ofPlatform().start(() -> {
                ready.set(true);
                while (!ending.get()) Thread.onSpinWait();
                for (int spin = 0; spin < delay; spin++) Thread.onSpinWait();
                work.stop();
            });
            spinUntil(ready::get, "the stopper starts");
            String answer = work.waitFor(() -> {
                ending.set(true);
                for (int spin = 0; spin < 200; spin++) Thread.onSpinWait();
                return "answered";
            });
            assertEquals("answered", answer);
            // the stop has surely landed before the flag is read; nothing here waits, which an interruption would fail
            spinUntil(() -> !stopper.isAlive(), "the stop ends");
            assertTrue(work.stopAsked());
            assertFalse(Thread.interrupted(), "round " + round + ": the interruption does not outlive the wait");
        }
    }

    /** Spins until the condition holds — nothing an interruption would fail —, failing after 5 s rather than hanging. */
    private static void spinUntil(BooleanSupplier condition, String what) {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) fail("waited too long: " + what);
            Thread.onSpinWait();
        }
    }
}
