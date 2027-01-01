package org.jtools.jtests.core.variant;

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

import org.jtools.jtests.core.plan.TestPlan;

/**
 * A variant of a test: the test with one step changed, or a random walk from one of its pages — its class name, the
 * changed step's number (a walk's first click's), the family of change it belongs to and its kind ({@code max},
 * {@code too_long}, {@code direct_address}, {@code random}…), and its plan: the base's with that step alone changed,
 * or the steps a walk took.
 */
public record Variant(String className, int stepNumber, Family family, String kind, TestPlan plan) {

    /** What a variant tries, and so how its outcome reads. */
    public enum Family {
        /**
         * A limit value in a field ({@link LimitVariants}): the site may take it otherwise than the test — that is what
         * it finds out —, and a variant it took as the test is kept as a test all the same.
         */
        LIMIT,
        /**
         * Another way to the same step ({@link RouteVariants}): the site should take it as the test; one it takes
         * otherwise is a way that does not work.
         */
        ROUTE,
        /**
         * Random clicks from a page the test reaches ({@link VariantPlayer#wander}), on the site's own links and buttons:
         * the site should show no error; its steps are those it took.
         */
        RANDOM,
    }
}
