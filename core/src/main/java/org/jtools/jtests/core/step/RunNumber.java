package org.jtools.jtests.core.step;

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

import java.util.concurrent.ThreadLocalRandom;

/**
 * The number a value's {@link BrowserStep#RUN} stands for, drawn each time a test starts: what the test creates has a
 * name of its own at each run, where a site takes a name once. Drawn, not counted: a test runs on any computer, and
 * nothing tells it what the site already holds.
 */
public final class RunNumber {

    /** The smallest and the number after the largest: always {@value #DIGITS} digits, so that a value's length is known. */
    public static final int FROM = 10_000_000, BELOW = 100_000_000, DIGITS = 8;

    private RunNumber() {}

    public static String draw() { return String.valueOf(ThreadLocalRandom.current().nextInt(FROM, BELOW)); }
}
