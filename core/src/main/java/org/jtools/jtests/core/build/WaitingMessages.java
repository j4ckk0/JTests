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

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.build.chat.ChatCommand;

/**
 * The user's messages sent while Build's builder works, in order, taken once it has finished — held, when the chat asked
 * the user about a step, until the answer: never built on a step the user may take back. Conversation takes them.
 */
final class WaitingMessages {

    /**
     * A message waiting: what it asks, the words the chat shows for it, the change said back it would answer, and
     * whether it was chosen — a button of the page — rather than typed.
     */
    record Message(ChatCommand command, Said message, Conversation.Proposal answering, boolean chosen) {

        Message(ChatCommand command, Said message, Conversation.Proposal answering) {
            this(command, message, answering, false);
        }
    }

    private final Queue<Message> queued = new ConcurrentLinkedQueue<>();
    /** The step the chat asked the user about while messages were waiting — 0 for none: they wait for the answer. */
    private volatile int heldFor;
    /** Whether they are being taken, once the builder has finished: the page still reads the state again meanwhile. */
    private volatile boolean draining;

    void add(Message message) { queued.add(message); }

    /** The next message, taken out; null when none waits. */
    Message next() { return queued.poll(); }

    int count() { return queued.size(); }

    boolean isEmpty() { return queued.isEmpty(); }

    /** Every message dropped, and the hold with them: whether any was waiting. */
    boolean dropAll() {
        heldFor = 0;
        boolean any = !queued.isEmpty();
        queued.clear();
        return any;
    }

    /** The messages held for the user's answer about that step; 0 holds none. */
    void holdFor(int step) { heldFor = step; }

    int heldFor() { return heldFor; }

    boolean isHeld() { return heldFor > 0; }

    void release() { heldFor = 0; }

    boolean isDraining() { return draining; }

    /** {@code take} run as the messages are being taken: the conversation is busy meanwhile. */
    void draining(Runnable take) {
        draining = true;
        try {
            take.run();
        } finally {
            draining = false;
        }
    }
}
