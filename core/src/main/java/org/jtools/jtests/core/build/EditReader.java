package org.jtools.jtests.core.build;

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

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.EditAnswer;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.prompt.EditPrompt;
import org.jtools.jtests.core.step.InvalidStepException;

/**
 * The change of a test's steps a sentence asks, read by the model ({@link EditPrompt}) and checked against the test
 * ({@link EditAnswer}): Build's chat, and the chat corpus' model run, ask it the same way. The model is told only the
 * test's steps; nothing is changed: the edit is said back first.
 */
final class EditReader {

    private static final Logger LOG = Logger.getLogger(EditReader.class.getName());

    private EditReader() {}

    /**
     * The edit {@code model} reads in a sentence, told the test's {@code steps} as {@link EditPrompt#steps} writes them,
     * scrubbed, numbered {@code first} to {@code last}; none when it reads no single edit in it. A refused answer is
     * asked again with the reason, {@value StepAsker#ATTEMPTS} times at most — fewer when the model repeats itself.
     */
    static Optional<ChatCommand> read(LanguageModel model, String sentence, String steps, int first, int last) throws ModelException {
        String feedback = "", reason = "";
        Set<String> refused = new HashSet<>();
        int tries = 0;
        for (int attempt = 1; attempt <= StepAsker.ATTEMPTS; attempt++) {
            tries = attempt;
            String answer = model.answer(EditPrompt.of(sentence, steps, feedback));
            try {
                return EditAnswer.read(answer, first, last);
            } catch (InvalidStepException invalid) {
                reason = invalid.getMessage();
                feedback = EditPrompt.refused(answer, reason);
                String why = reason;
                LOG.info(() -> "edit refused: " + why);
                // told why, a small model often says the same again: asking once more would only make the user wait
                if (!refused.add(answer.replaceAll("\\s+", ""))) break;
            }
        }
        throw new JTestsException(Said.of("session.noEdit", tries, reason));
    }
}
