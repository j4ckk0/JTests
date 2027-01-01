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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Why a test or a step failed, in brief, from its failure's message: the whole message, and its trace, are in the
 * run's report.
 */
public final class FailureSummary {

    /** The line of a Playwright error that says what happened: {@code message='net::ERR_CONNECTION_REFUSED at …}. */
    private static final Pattern PLAYWRIGHT_MESSAGE = Pattern.compile("^Error \\{\\R\\s*message='([^\\r\\n]*)");
    /** What Playwright's call log says the browser waited for: {@code waiting for getByRole(…)}. */
    private static final Pattern WAITING_FOR = Pattern.compile("waiting for ([^\\r\\n]*)");

    private FailureSummary() {}

    /**
     * What happened, on one line: the message's first line — Playwright's own message when it wraps it in
     * <code>Error { message='…'</code>, whose first line says nothing —, without the words JUnit puts before an assumption's.
     */
    public static String what(String message) {
        Matcher playwright = PLAYWRIGHT_MESSAGE.matcher(message);
        String line = playwright.find() ? playwright.group(1) : message.strip().lines().findFirst().orElse("");
        return line.strip().replaceFirst("^Assumption failed: ", "");
    }

    /** What the browser was waiting for when it failed, as Playwright's call log says it; empty when it says none. */
    public static String waitingFor(String message) {
        Matcher waiting = WAITING_FOR.matcher(message);
        return waiting.find() ? waiting.group(1).strip() : "";
    }
}
