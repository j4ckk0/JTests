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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * One piece of background work per site — a map's analysis, a play of variants, a document's reading —, each on a
 * virtual thread of its own, which Stop asks to stop and the program's end stops. Whether one runs already is its
 * owner's to say, from its own progress record and under its own lock.
 */
public final class SiteJobs {

    private final String threadName;
    private final Map<String, StoppableWork> jobs = new ConcurrentHashMap<>();

    public SiteJobs(String threadName) {
        this.threadName = threadName;
    }

    /** Starts the site's work; stopped, its wait under way ends with {@code stopped}. */
    public void start(String siteId, String stopped, Consumer<StoppableWork> work) {
        StoppableWork job = new StoppableWork(stopped);
        jobs.put(siteId, job);
        Thread.ofVirtual().name(threadName).start(() -> work.accept(job));
    }

    /** Asks the site's work under way to stop; nothing when there is none. */
    public void stop(String siteId) {
        StoppableWork job = jobs.get(siteId);
        if (job != null) job.stop();
    }

    /** Asks every site's work to stop: the program ends. */
    public void stopAll() {
        jobs.values().forEach(StoppableWork::stop);
    }
}
