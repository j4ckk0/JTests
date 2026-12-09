package org.jtools.jtests.core.guide;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 jtools.org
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

import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.step.GuideStep;

/**
 * The chat's page read or questioned: its DOM, through the browser's own connection — nothing installed in the
 * application —, and a model's analysis of it, from a screenshot or that DOM. Under {@link GuideSession}'s lock.
 */
final class PageInspection {

    private PageInspection() {}

    /** The page's DOM as the browser holds it now, scrubbed of the credentials. */
    static GuidedBrowser.PageDom dom(SiteConnection site) throws BrowserException {
        // the step on offer stays highlighted: the DOM read is of a copy, without the overlay
        GuidedBrowser.PageDom dom = site.browser().dom();
        return new GuidedBrowser.PageDom(site.scrub(dom.url()), dom.frames().stream()
                .map(frame -> new GuidedBrowser.PageDom.FrameDom(site.scrub(frame.url()), site.scrub(frame.html())))
                .toList());
    }

    /**
     * A model's analysis of the page, seen as a screenshot or as its DOM; {@code question} may be empty. A screenshot
     * cannot be scrubbed: what the page shows is what the model sees. {@code highlighted}, numbered {@code number}, is
     * the step highlighted — the demo's, or the step on offer —, drawn again once the screenshot is taken.
     */
    static String analyse(SiteConnection site, LanguageModel model, String question, PagePrompt.View view, GuideStep highlighted,
                          int number) throws ModelException, BrowserException {
        ModelRequest request = view == PagePrompt.View.SCREENSHOT
                ? PagePrompt.screenshot(question, screenshot(site, highlighted, number))
                : PagePrompt.dom(question, dom(site).asText(), model.maxPageChars());
        return site.scrub(model.answer(request));
    }

    /** A screenshot of the page as it is, without the highlight, which is drawn again once it is taken. */
    private static byte[] screenshot(SiteConnection site, GuideStep highlighted, int number) throws BrowserException {
        GuidedBrowser browser = site.browser();
        try {
            browser.clearHighlight();
        } catch (BrowserException gone) {
            // the page changed under the frame: there is nothing left to clear
        }
        byte[] png = browser.screenshot();
        if (highlighted != null) browser.highlight(highlighted, number);
        return png;
    }
}
