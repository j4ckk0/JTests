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

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Plays a demo's steps one after another on a thread of its own, pausing before each while it is highlighted: the
 * step taken under the session's lock, the pause outside it, so that Pause and Stop never wait for it. A play stopped,
 * or replaced by another, ends at its next step without taking it. Its methods are called under the session's lock.
 */
final class DemoPlayer {

    private final Object lock;
    /** The play that may go on: a stop, or a new play, makes the one running stale. Guarded by the lock. */
    private int generation;
    private boolean playing;

    DemoPlayer(Object lock) {
        this.lock = lock;
    }

    /**
     * Takes {@code step} after {@code first}, then after each pause it answers, under the lock, until it answers null —
     * there is no step left — or the play is stopped; {@code ended} then runs, under the lock, when the play ended by itself.
     */
    void play(Duration first, Supplier<Duration> step, Runnable ended) {
        int play = ++generation;
        playing = true;
        Thread.ofVirtual().name("demo-player").start(() -> {
            Duration pause = first;
            while (true) {
                try {
                    Thread.sleep(pause);
                } catch (InterruptedException interrupted) {
                    return;
                }
                synchronized (lock) {
                    if (play != generation) return;
                    pause = step.get();
                    if (pause == null) {
                        stop();
                        ended.run();
                        return;
                    }
                }
            }
        });
    }

    /** Stops the play under way, if any: it takes no further step. */
    void stop() {
        generation++;
        playing = false;
    }

    boolean isPlaying() { return playing; }
}
