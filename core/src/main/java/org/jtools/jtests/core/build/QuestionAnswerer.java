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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.build.ChatEntry.Kind;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.Passages;
import org.jtools.jtests.core.prompt.QuestionPrompt;

/**
 * A question asked in the chat's "Ask a question", answered on the builder's thread — Stop cuts the model's wait
 * short —: the model is given the page open, the site's map and the user guide's passages the question's words name,
 * each cut to what a small model's context takes, all of it scrubbed. The answer is said with where it came from;
 * a check it suggests is offered, to be read in the message box. Without a model, the guide's sections are named.
 * Neither the question nor the answer is logged.
 */
final class QuestionAnswerer {

    private static final Logger LOG = Logger.getLogger(QuestionAnswerer.class.getName());

    /** The most a question's sources take, whatever the model would take: its context, and its speed. */
    static final int MOST_SOURCES = 12_000;
    /** The most the guide's passages take, and the site's map's pages. */
    static final int MOST_GUIDE = 3_500, MOST_MAP = 3_500;
    /** How many guide sections are named when no model answers. */
    static final int SECTIONS_NAMED = 3;

    private QuestionAnswerer() {}

    /** Answers {@code question} in the session's chat; the user's question is already there. */
    static void answer(BuildSession session, StoppableWork job, String question) {
        String asked = session.scrub(question);
        List<Passages.Passage> guide = Passages.chosen(asked, QuestionPrompt.guide(), 0, MOST_GUIDE);
        LanguageModel model;
        try {
            model = session.model();
        } catch (JTestsException none) {
            session.addToChat(Kind.INFO, guide.isEmpty() ? Said.of("ask.noModelNothing") : Said.of("ask.noModel", sections(guide)));
            return;
        }
        BuildSession.QuestionSources found = session.questionSources();
        String map = Passages.text(Passages.chosen(asked, Passages.ofSiteMap(found.map()), 1, MOST_MAP));
        int room = Math.max(0, Math.min(model.maxPageChars(), MOST_SOURCES) - map.length() - Passages.text(guide).length());
        boolean cut = found.page().length() > room;
        String page = cut ? found.page().substring(0, room) : found.page();
        ModelRequest request = QuestionPrompt.of(asked, new QuestionPrompt.Sources(found.pageAddress(), page, cut, map, guide));
        String answer;
        try {
            answer = job.waitFor(() -> model.answer(request));
        } catch (StoppableWork.Stopped stopped) {
            session.addToChat(Kind.INFO, Said.of("chat.stopped"));
            return;
        } catch (ModelException failed) {
            session.addToChat(Kind.PROBLEM, Said.asIs(session.scrub(failed.getMessage())));
            return;
        }
        LOG.info(() -> "question answered by " + model.describe());
        QuestionPrompt.Answer read = QuestionPrompt.read(answer);
        Said from = switch (read.source()) {
            case PAGE -> Said.of("ask.fromPage", found.pageAddress());
            case MAP -> Said.of("ask.fromMap");
            case GUIDE -> guide.isEmpty() ? Said.of("ask.fromGuideAlone") : Said.of("ask.fromGuide", sections(guide));
            case NONE -> found.map().isEmpty() ? Said.of("ask.fromNothingNoMap") : Said.of("ask.fromNothing");
            case UNSAID -> Said.of("ask.fromUnsaid");
        };
        Said said = Said.sentences(Said.asIs(session.scrub(read.text())), from);
        if (read.check().isEmpty()) session.addToChat(Kind.INFO, said);
        else session.addToChat(Kind.INFO, said, new ChatEntry.Offer(ChatMode.BUILD, read.check(), false));
    }

    /** The guide's sections the passages are in, each once, in their order: “Export and import”, “The workspace”. */
    static String sections(List<Passages.Passage> passages) {
        Set<String> named = new LinkedHashSet<>();
        for (Passages.Passage passage : passages) {
            if (!passage.heading().isEmpty()) named.add(passage.heading());
            if (named.size() == SECTIONS_NAMED) break;
        }
        return named.stream().map(heading -> "“" + heading + "”").collect(Collectors.joining(", "));
    }
}
