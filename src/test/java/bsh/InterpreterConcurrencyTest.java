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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static bsh.TestUtil.script;
import static bsh.TestUtil.measureConcurrentTime;
import org.junit.Test;

import java.io.StringReader;
import java.lang.ref.WeakReference;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;

public class InterpreterConcurrencyTest {

    static final String script = script(
        /*  1 */ "call(param) {",
        /*  2 */ "",
        /*  3 */ "  class Echo {",
        /*  4 */ "",
        /*  5 */ "      final Object _s;",
        /*  6 */ "",
        /*  7 */ "      Echo(Object s) {",
        /*  8 */ "          _s = s;",
        /*  9 */ "      }",
        /* 10 */ "",
        /* 11 */ "      Object echo() {",
        /* 12 */ "          return _s;",
        /* 13 */ "      }",
        /* 14 */ "",
        /* 15 */ "  }",
        /* 16 */ "",
        /* 17 */ "  return new Echo(param).echo();",
        /* 18 */ "}",
        /* 19 */ "return this;"
    );


    @Test
    public void single_threaded() throws Exception {
        final Interpreter interpreter = new Interpreter();
        final This callable = (This) interpreter.eval(script);
        assertEquals("foo", callable.invokeMethod("call", new Object[] { "foo" }));
        assertEquals(42, callable.invokeMethod("call", new Object[] { 42 }));
        interpreter.getNameSpace().clear();
    }


    @Test
    public void multi_threaded_callable() throws Exception {
        final AtomicInteger counter = new AtomicInteger();
        final String script = script(
                "call(v) {",
                "   return v;",
                "}",
                "return this;"
            );
        final Interpreter interpreter = new Interpreter();
        final This callable = (This) interpreter.eval(script);
        final Runnable runnable = new Runnable() {
            public void run() {
                final int value = counter.incrementAndGet();
                try {
                    assertEquals(value, callable.invokeMethod("call", new Object[] { value }  ));
                } catch (final EvalError evalError) {
                    throw new RuntimeException(evalError);
                }
            }
        };
        measureConcurrentTime(runnable, 30, 30, 100);
        interpreter.getNameSpace().clear();
    }

    @Test(timeout = 30000)
    public void multi_threaded_array_allocation_keeps_its_own_lengths() throws Exception {
        final Interpreter interpreter = new Interpreter();
        final This callable = (This) interpreter.eval(
            "grid(a, b) { return new int[a.call()][b.call()]; } return this;");
        final CountDownLatch halfway = new CountDownLatch(1);
        final CountDownLatch otherDone = new CountDownLatch(1);
        final Callable<Integer> two = () -> 2, five = () -> 5, seven = () -> 7;
        // the other thread allocates between the two lengths of this one
        final Callable<Integer> three = () -> {
            halfway.countDown();
            otherDone.await();
            return 3;
        };
        final FutureTask<Object> other = new FutureTask<>(() -> {
            halfway.await();
            try {
                return callable.invokeMethod("grid", new Object[] { five, seven });
            } finally {
                otherDone.countDown();
            }
        });
        final Thread thread = new Thread(other);
        thread.setDaemon(true);
        thread.start();
        assertArrayEquals(new int[2][3],
            (int[][]) callable.invokeMethod("grid", new Object[] { two, three }));
        assertArrayEquals(new int[5][7], (int[][]) other.get());
        interpreter.getNameSpace().clear();
    }

    @Test
    public void multi_threaded_class_generation_garbage_collected() throws Exception {
        final Interpreter interpreter = new Interpreter();
        final This callable = (This) interpreter.eval(script);
        final AtomicInteger counter = new AtomicInteger();
        final Set<WeakReference<byte[]>> heap = ConcurrentHashMap.newKeySet();
        final Runnable runnable = new Runnable() {
            public void run() {
                try {
                    final int i = counter.incrementAndGet();
                    final Object o = callable.invokeMethod("call", new Object[]{i});
                    assertEquals(i, o);
                    heap.add(new WeakReference<byte[]>(new byte[1024*1000]));
                    System.gc();
                } catch (final EvalError evalError) {
                    throw new RuntimeException(evalError);
                }
            }
        };
        measureConcurrentTime(runnable, 3, 3, 100);
        heap.clear();
        interpreter.getNameSpace().clear();
    }

    @Test
    public void multi_threaded_class_generation() throws Exception {
        final Interpreter interpreter = new Interpreter();
        final This callable = (This) interpreter.eval(script);
        final AtomicInteger counter = new AtomicInteger();
        final Runnable runnable = new Runnable() {
            public void run() {
                try {
                    final int i = counter.incrementAndGet();
                    final Object o = callable.invokeMethod("call", new Object[]{i});
                    assertEquals(i, o);
                } catch (final EvalError evalError) {
                    throw new RuntimeException(evalError);
                }
            }
        };
        measureConcurrentTime(runnable, 30, 30, 100);
        interpreter.getNameSpace().clear();
    }

    @Test
    public void child_interpreter_does_not_share_its_parents_parser() throws Exception {
        final Interpreter parent = new Interpreter();
        final Interpreter child = new Interpreter(new StringReader(""),
            System.out, System.err, false, parent.getNameSpace(), parent, null);
        assertNotSame(parent.parser, child.parser);
    }


    @Test(timeout = 120000)
    public void concurrent_evals_on_one_interpreter_do_not_corrupt_each_other() throws Exception {
        final Interpreter interpreter = new Interpreter();
        final AtomicInteger counter = new AtomicInteger();
        final Runnable runnable = new Runnable() {
            public void run() {
                try {
                    for (int i = 0; i < 50; i++) {
                        final int n = counter.incrementAndGet();
                        assertEquals(n, interpreter.eval("return " + n + ";"));
                    }
                } catch (final EvalError evalError) {
                    throw new RuntimeException(evalError);
                }
            }
        };
        measureConcurrentTime(runnable, 16, 16, 20);
        interpreter.getNameSpace().clear();
    }

}
