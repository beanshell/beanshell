/*****************************************************************************
 * Licensed to the Apache Software Foundation (ASF) under one                *
 * or more contributor license agreements.  See the NOTICE file              *
 * distributed with this work for additional information                     *
 * regarding copyright ownership.  The ASF licenses this file                *
 * to you under the Apache License, Version 2.0 (the                         *
 * "License"); you may not use this file except in compliance                *
 * with the License.  You may obtain a copy of the License at                *
 *                                                                           *
 *     http://www.apache.org/licenses/LICENSE-2.0                            *
 *                                                                           *
 * Unless required by applicable law or agreed to in writing,                *
 * software distributed under the License is distributed on an               *
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY                    *
 * KIND, either express or implied.  See the License for the                 *
 * specific language governing permissions and limitations                   *
 * under the License.                                                        *
 *                                                                           *
/****************************************************************************/

package bsh;

import static bsh.TestUtil.eval;
import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A plain assignment creates a variable even with a scripted setter of that
 * name in scope, as in 2.x. These run where nothing has used {@code this},
 * since the test harness scripts all do. */
@RunWith(FilteredTestRunner.class)
public class ScriptedSetterAssignmentTest {

    @Test
    public void assignment_does_not_call_setter() throws Exception {
        assertEquals(5, eval(
            "setWaldo(v) { throw new Error(\"setter ran\"); }",
            "waldo = 5;",
            "return waldo;"));
    }

    @Test
    public void setter_idiom_assigns_a_local() throws Exception {
        assertEquals(true, eval(
            "setFoo(v) { foo = v; }",
            "setFoo(6);",
            "return foo == void;"));
    }

    @Test
    public void scripted_object_setter_idiom_assigns_a_local() throws Exception {
        assertEquals(true, eval(
            "obj() { setBar(v) { bar = v; } return this; }",
            "o = obj();",
            "o.setBar(7);",
            "return o.bar == void;"));
    }
}
