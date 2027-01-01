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
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An element of the page as the browser lists it, one a line: {@code - button "Add" css=#add (of "Banana Juice")}. The
 * one reading of those lines: the browser writes them, and whoever looks for an element in them asks here.
 *
 * @param number its place in the list, from 1: the browser finds it again by it
 * @param css    its selector; null when the list gives none
 * @param item   the item it belongs to when several share its name; null when it is alone to have it
 * @param line   the line as the model is told it, without its dash
 */
record PageElement(int number, String role, String name, String css, String item, String line) {

    private static final Pattern LINE = Pattern.compile("(?:- )?(\\S+) \"(.*?)\"(?: css=(.*?))?(?: \\(of \"(.*)\"\\))?");

    /** The elements listed, in the page's order; a line that is none is left out, and keeps its number. */
    static List<PageElement> read(String elements) {
        List<PageElement> read = new ArrayList<>();
        int number = 0;
        for (String text : elements.split("\n")) {
            number++;
            String line = text.strip();
            Matcher parts = LINE.matcher(line);
            if (parts.matches()) read.add(new PageElement(number, parts.group(1), parts.group(2), parts.group(3), parts.group(4),
                    line.startsWith("- ") ? line.substring(2) : line));
        }
        return read;
    }

    /** Its role and its name: {@code textbox "Search"}. */
    String called() { return role + " \"" + name + "\""; }

    /**
     * What the list calls the element of a CSS selector; empty when it has none. Quotes are compared alike: the model
     * writes {@code input[name='q']} for the list's {@code input[name="q"]}. A selector cut short is the first that
     * begins so.
     */
    static String called(String selector, String elements) {
        String css = selector.replace('\'', '"');
        String begun = "";
        for (PageElement element : read(elements)) {
            if (element.css == null) continue;
            String own = element.css.replace('\'', '"');
            if (own.equals(css)) return element.called();
            if (begun.isEmpty() && own.startsWith(css)) begun = element.called();
        }
        return begun;
    }
}
