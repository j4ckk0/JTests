package org.jtools.jtests.core.port;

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

import java.nio.file.Path;

/**
 * A language model this JTests can run itself, with llama.cpp: a GGUF file imported into JTests' data folder — from a
 * model pack, or the user's own — or one in {@code llm/} beside the program's jar, as a with-model distribution carries it.
 *
 * @param name    its file's name, which the user's choice keeps: {@code Qwen3-1.7B-Q8_0.gguf}
 * @param licence its licence's text beside it, when a pack or a distribution brought it; null for the user's own file
 * @param carried whether it is beside the program's jar: JTests does not remove it
 */
public record IntegratedModel(String name, Path file, long size, Path licence, boolean carried) {}
