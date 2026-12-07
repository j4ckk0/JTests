package org.jtools.jtests.core.workbench;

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
 * A step of a plan as the user edited it: which step of the saved plan it is ({@code from}, its index there), the
 * explanation it now has, and whether it keeps its expected result. What a step does is never edited: a new step is
 * built, and tried, in the chat.
 */
public record PlanEdit(int from, String caption, boolean keepExpected) {}
