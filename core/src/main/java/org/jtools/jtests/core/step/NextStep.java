package org.jtools.jtests.core.step;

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

/**
 * What a language model answers when asked for the next step of a guide: a step to show and perform, or the end of
 * the guide with what it says was done.
 */
public sealed interface NextStep {

    /** A step to highlight, then perform once the user agrees. */
    record Proposed(GuideStep step) implements NextStep {}

    /** The user's request is fulfilled (or cannot be): the model's last word to them. */
    record Finished(String summary) implements NextStep {}
}
