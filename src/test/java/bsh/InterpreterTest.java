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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.Reader;
import java.io.StringReader;
import java.lang.ref.WeakReference;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertThrows;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.isEmptyString;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.not;

import org.junit.Test;

public class InterpreterTest {
    ConsoleInterface getConsole(StringBuilder S, OutputStream oout, OutputStream oerr) {
        return new ConsoleInterface() {
            PrintStream err = new PrintStream(oerr);
            PrintStream out = new PrintStream(oout);
            @Override
            public Reader getIn() {
                return new StringReader("\n\n\n\n");
            }

            @Override
            public PrintStream getOut() {
                return this.out;
            }

            @Override
            public PrintStream getErr() {
                return this.err;
            }

            @Override
            public void println(Object o) {
                getOut().println(o);
            }

            @Override
            public void print(Object o) {
                getOut().print(o);
            }

            @Override
            public void error(Object o) {
                getErr().println(o);
            }

            @Override
            public void prompt(String prompt) {
                S.append('#').append(prompt).append('#');
            }
        };
    }

    /**
     * <a href="http://code.google.com/p/beanshell2/issues/detail?id=50">Issue #50</a>
     */
    @Test(timeout = 10000)
    public void check_for_memory_leak() throws Exception {
        final WeakReference<Object> reference = new WeakReference<Object>(new Interpreter().eval("x = new byte[1024 * 1000]; return x;"));
        while (reference.get() != null) {
            System.gc();
            Thread.sleep(1);
        }
    }


    @Test
    public void test_constructors() throws Exception {
        Interpreter one = new Interpreter();
        assertTrue(one.evalOnly);
        assertNull(one.getParent());
        assertEquals("<unknown source>", one.getSourceFileInfo());
        assertEquals("global", one.globalNameSpace.getName());
        NameSpace ns = new NameSpace("twoSpace");
        Interpreter two = new Interpreter(ns);
        assertTrue(two.evalOnly);
        assertNull(two.getParent());
        assertEquals("<unknown source>", two.getSourceFileInfo());
        assertEquals("twoSpace", two.globalNameSpace.getName());
        Interpreter three = new Interpreter(two);
        assertTrue(three.evalOnly);
        assertNotNull(three.getParent());
        assertSame(two, three.getParent());
        assertEquals("<unknown source>", three.getSourceFileInfo());
        assertEquals("twoSpace", three.globalNameSpace.getName());
        Interpreter four = new Interpreter(ns, one);
        assertTrue(four.evalOnly);
        assertNotNull(four.getParent());
        assertSame(one, four.getParent());
        assertEquals("<unknown source>", four.getSourceFileInfo());
        assertEquals("twoSpace", four.globalNameSpace.getName());
        Interpreter five = new Interpreter(ns, "known source");
        assertTrue(five.evalOnly);
        assertNull(five.getParent());
        assertEquals("known source", five.getSourceFileInfo());
        assertEquals("twoSpace", five.globalNameSpace.getName());
        Interpreter six = new Interpreter(ns, one, "known source");
        assertTrue(six.evalOnly);
        assertNotNull(six.getParent());
        assertSame(one, six.getParent());
        assertEquals("known source", six.getSourceFileInfo());
        assertEquals("twoSpace", six.globalNameSpace.getName());
        one.getNameSpace().clear();
    }

    @Test
    public void check_system_object() throws Exception {
        TestUtil.eval("bsh.system.foo = \"test\";");
        final Object result = TestUtil.eval("return bsh.system.foo;");
        assertEquals("test", result);
        assertNull(TestUtil.eval("return bsh.system.shutdownOnExit;"));
        Interpreter.setShutdownOnExit(false);
        assertEquals(Boolean.FALSE, TestUtil.eval("return bsh.system.shutdownOnExit;"));
    }

    @Test
    public void displays_the_prompt_by_given_console() throws Exception {
        ByteArrayOutputStream berr = new ByteArrayOutputStream();
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        final StringBuilder S = new StringBuilder();
        final ConsoleInterface C  = getConsole(S, bout, berr);
        //
        // default prompt
        //
        Interpreter bsh = new Interpreter(C);
        bsh.setExitOnEOF(false);
        bsh.run();
        assertEquals("#bsh % #", S.toString());
        S.delete(0, S.length());

        //
        // custom prompt
        //
        Interpreter bshc = new Interpreter(C, bsh);
        bshc.setExitOnEOF(false);
        bshc.set("bsh.prompt", "abc> ");
        bshc.run();
        assertEquals("#abc> #", S.toString());
        S.delete(0, S.length());
    }

    @Test
    public void get_the_prompt_by_command() throws Exception {
        ByteArrayOutputStream berr = new ByteArrayOutputStream();
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        final StringBuilder S = new StringBuilder();
        final ConsoleInterface C  = getConsole(S, bout, berr);

        Interpreter bsh = new Interpreter(C, new NameSpace("global"));
        bsh.setExitOnEOF(false);
        bsh.setConsole(C);
        assertEquals("bsh % ", bsh.eval("getBshPrompt();"));
    }

    @Test
    public void get_print_output() throws Exception {
        ByteArrayOutputStream berr = new ByteArrayOutputStream();
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        final StringBuilder S = new StringBuilder();
        final ConsoleInterface C  = getConsole(S, bout, berr);

        Interpreter bsh = new Interpreter(C);
        bsh.setExitOnEOF(false);
        bsh.print("foo");
        assertEquals("foo", bout.toString());
    }

    @Test
    public void print_command_output() throws Exception {
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        Interpreter bsh = new Interpreter();
        bsh.setOut(new PrintStream(bout));
        bsh.eval("print(5);");
        bsh.eval("print(\"abc\");");
        bsh.eval("print(new ArrayList());");
        bsh.eval("Integer boxed = 7; print(boxed);");
        bsh.eval("print(Integer.class);");
        bsh.eval("print(Integer);");
        bsh.eval("t = java.util.Map.Entry; print(t);");
        bsh.eval("print(null);");
        String[] lines = bout.toString().split("\\R");
        assertEquals("5I :int", lines[0]);
        assertEquals("abc", lines[1]);
        assertEquals("[] :List", lines[2]);
        assertEquals("7I :Integer", lines[3]);
        assertEquals("class java.lang.Integer :Class", lines[4]);
        assertEquals("Class Identifier: java.lang.Integer :bsh.ClassIdentifier", lines[5]);
        assertEquals("Class Identifier: java.util.Map$Entry :bsh.ClassIdentifier", lines[6]);
        assertEquals("null :null", lines[7]);
    }

    @Test
    public void get_println_output() throws Exception {
        ByteArrayOutputStream berr = new ByteArrayOutputStream();
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        final StringBuilder S = new StringBuilder();
        final ConsoleInterface C  = getConsole(S, bout, berr);

        Interpreter bsh = new Interpreter(C);
        bsh.setExitOnEOF(false);
        bsh.println("bar");
        assertEquals("bar", bout.toString().trim());
    }

    @Test
    public void get_error_output() throws Exception {
        ByteArrayOutputStream berr = new ByteArrayOutputStream();
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        final StringBuilder S = new StringBuilder();
        final ConsoleInterface C  = getConsole(S, bout, berr);

        Interpreter bsh = new Interpreter(C);
        bsh.setExitOnEOF(false);
        bsh.error("baz");
        assertEquals("// Error: baz", berr.toString().trim());
    }

    @Test
    public void get_debug_output() throws Exception {
        ByteArrayOutputStream berr = new ByteArrayOutputStream();
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        final StringBuilder S = new StringBuilder();
        final ConsoleInterface C  = getConsole(S, bout, berr);

        Interpreter bsh = new Interpreter(C);
        bsh.setExitOnEOF(false);
        Interpreter.Console.debug.println("bug");
        assertEquals("bug", berr.toString().trim());
    }


    @Test
    public void get_output_after_close() throws Exception {
        ByteArrayOutputStream berr = new ByteArrayOutputStream();
        ByteArrayOutputStream bout = new ByteArrayOutputStream();

        Interpreter bsh = new Interpreter(new StringReader(""),
                new PrintStream(bout), new PrintStream(berr), false);
        bsh.setExitOnEOF(false);
        bsh.getErr().close();
        bsh.getOut().close();
        bsh.print("foo");
        bsh.println("bar");
        bsh.error("baz");
        assertThat(bout.toString(), isEmptyString());
        assertThat(berr.toString(), isEmptyString());
    }

    @Test
    public void eval_reports_a_stack_overflow_at_its_statement() throws Exception {
        Interpreter bsh = new Interpreter();
        TargetError e = assertThrows(TargetError.class, () ->
            bsh.eval("f(n) { return f(n + 1); }\nf(1);"));
        assertTrue(e.getTarget() instanceof StackOverflowError);
        assertEquals(2, e.getErrorLineNumber());
        // the interpreter is still usable
        assertEquals(3, bsh.eval("1 + 2;"));
    }

    @Test
    public void run_reports_a_stack_overflow() throws Exception {
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        PrintStream err = new PrintStream(new ByteArrayOutputStream());
        Interpreter bsh = new Interpreter(
            new StringReader("f(n) { return f(n + 1); }\nf(1);\n"),
            new PrintStream(bout), err, false);
        bsh.setExitOnEOF(false);
        bsh.run();
        // the script's errors are reported on its output
        assertThat(bout.toString(), containsString(
            "Target Exception: java.lang.StackOverflowError at line 2"));
    }

    @Test
    public void get_default_output() throws Exception {
        PrintStream berr = new PrintStream(new ByteArrayOutputStream());
        PrintStream bout = new PrintStream(new ByteArrayOutputStream());

        Interpreter bsh = new Interpreter(new StringReader(""), bout, berr, false);
        bsh.setExitOnEOF(false);
        assertEquals(berr, bsh.getErr());
        assertEquals(bout, bsh.getOut());
        bsh.setErr(null);
        bsh.setOut(null);
        assertEquals(System.err, bsh.getErr());
        assertEquals(System.out, bsh.getOut());
    }

    @Test
    public void set_prompt_by_interpreter() throws Exception {
        final StringReader in = new StringReader("\n");
        for (String P: new String[] { "abc> ", "cde# " }) {
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream() ) {
                Interpreter bsh = new Interpreter(in, new PrintStream(baos),
                    new PrintStream(baos), true);
                bsh.setExitOnEOF(false);
                bsh.set("bsh.prompt", P);
                bsh.run();
                assertTrue(baos.toString().contains(P));
            }
        }
    }

    @Test
    public void overwrite_get_prompt_by_interpreter() throws Exception {
        final StringReader in = new StringReader("\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream() ) {
            Interpreter bsh = new Interpreter(in, new PrintStream(baos),
                new PrintStream(baos), true);

            bsh.setExitOnEOF(false);
            bsh.eval("getBshPrompt() { return 'abc>'; }");
            bsh.run();
            assertTrue(baos.toString().contains("abc>"));
        }
    }

    @Test
    public void no_debug_prompt_interpreter() throws Exception {
        final StringReader in = new StringReader("\nInterpreter.DEBUG.set(true);\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), true);

            bsh.setExitOnEOF(false);
            bsh.run();
            Interpreter.DEBUG.set(false);
            assertTrue(baos.toString().contains("bsh %"));
            assertEquals(2, baos.toString().split("Debug:").length);
        }
    }

    @Test
    public void debug_flag_survives_a_root_interpreter_built_while_evaluating()
            throws Exception {
        Interpreter bsh = new Interpreter();
        Interpreter.DEBUG.set(true);
        try {
            bsh.eval("i2 = new bsh.Interpreter();");
            assertTrue("a nested root interpreter belongs to this session",
                    Interpreter.DEBUG.get());
        } finally {
            Interpreter.DEBUG.set(false);
        }
    }

    @Test
    public void debug_flag_does_not_leak_into_new_root_interpreter() throws Exception {
        new Interpreter();
        Interpreter.DEBUG.set(true);
        try {
            assertTrue(Interpreter.DEBUG.get());
            new Interpreter();
            assertFalse(Interpreter.DEBUG.get());
        } finally {
            Interpreter.DEBUG.set(false);
        }
    }

    @Test
    public void debug_flag_persists_across_child_interpreter() throws Exception {
        Interpreter parent = new Interpreter();
        Interpreter.DEBUG.set(true);
        try {
            new Interpreter(parent);
            assertTrue(Interpreter.DEBUG.get());
        } finally {
            Interpreter.DEBUG.set(false);
        }
    }

    @Test
    public void setOutputFile_redirects_only_this_interpreter() throws Exception {
        File file = File.createTempFile("bsh-setOutputFile", ".out");
        file.deleteOnExit();
        PrintStream sysOut = System.out;
        PrintStream sysErr = System.err;
        try {
            Interpreter bsh = new Interpreter();
            bsh.setOutputFile(file.getAbsolutePath());
            bsh.println("hello from interpreter");
            bsh.getOut().flush();
            assertSame(sysOut, System.out);
            assertSame(sysErr, System.err);
            String content = new String(Files.readAllBytes(file.toPath()));
            assertThat(content, containsString("hello from interpreter"));
        } finally {
            file.delete();
        }
    }

    @Test
    public void overwrite_get_prompt_exception() throws Exception {
        final StringReader in = new StringReader("\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream() ) {
            Interpreter bsh = new Interpreter(in, new PrintStream(baos),
                new PrintStream(baos), true);

            bsh.setExitOnEOF(false);
            bsh.eval("getBshPrompt() { throw new Exception('prompt exception'); }");
            bsh.run();
            assertTrue(baos.toString().contains("bsh %"));
        }
    }

    @Test
    public void reset_interpreter() throws Exception {
        final Interpreter bsh = new Interpreter();
        assertEquals("test123", bsh.eval("'test' + (100 + 20 + 3)"));
        for (String cls:new String[] {"A","B","C","D","E"}) {
            assertEquals(cls, bsh.eval("class "+cls+" { a(){ return new Object(); }"
            +" b(){} c=a(); d=2; } return new "+cls+"().getClass().getName();"));
        }
        long b4 = Runtime.getRuntime().freeMemory();
        assertEquals(5, bsh.getClassManager().declarationCount());
        bsh.reset();
        assertEquals(0, bsh.getClassManager().declarationCount());
        TestUtil.cleanUp();
        assertThat(b4, lessThan(Runtime.getRuntime().freeMemory()));
    }

    @Test
    public void interpreter_eval_token_mgr_exception() throws Exception {
        final Interpreter bsh = new Interpreter();
        Exception e = assertThrows(EvalError.class, () -> bsh.eval("\\"));
        assertThat(e.getMessage(), containsString("inline evaluation of: `\\` Token Parsing Error:"));
        assertThat(e.getCause().getMessage(), containsString("Lexical error at line 1, column 1."));
    }

    @Test
    public void interpreter_run_token_mgr_exception() throws Exception {
        final StringReader in = new StringReader("\n\\\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), false);

            bsh.setExitOnEOF(true);
            bsh.run();
            assertThat(baos.toString(), containsString("Error parsing input: bsh.TokenMgrError: Lexical error at line 2, column 1.  Encountered: \"\\\\\""));
        }
    }

    @Test
    public void interpreter_run_interactive_token_mgr_exception() throws Exception {
        final StringReader in = new StringReader("\n\\\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), true);

            bsh.setExitOnEOF(false);
            bsh.run();
            assertThat(baos.toString(), containsString("bsh %"));
            assertThat(baos.toString(), containsString("Error parsing input: bsh.TokenMgrError: Lexical error at line 2, column 1.  Encountered: \"\\\\\""));
        }
    }

    @Test
    public void interpreter_eval_invalid_unicode_escape() throws Exception {
        final Interpreter bsh = new Interpreter();
        Exception e = assertThrows(EvalError.class, () -> bsh.eval("a = \"\\u00zz\";"));
        assertThat(e.getMessage(), containsString("Token Parsing Error:"));
        assertThat(e.getCause().getMessage(), containsString("Invalid escape character at line 1 column 7."));
    }

    @Test
    public void interpreter_run_interactive_invalid_unicode_escape() throws Exception {
        final StringReader in = new StringReader("a = \"\\u00zz\";\nb = 7;\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), true);

            bsh.setExitOnEOF(false);
            bsh.run();
            String out = baos.toString();
            assertThat(out, containsString("Error parsing input: bsh.TokenMgrError: Invalid escape character at line 1 column 7."));
            // the shell keeps prompting after the error rather than dying with an Error
            assertThat(out.indexOf("bsh %", out.indexOf("Invalid escape character")), not(-1));
        }
    }

    @Test
    public void debug_parse_error_lists_expected_tokens_by_image() throws Exception {
        final Interpreter bsh = new Interpreter();
        Interpreter.DEBUG.set(true);
        try {
            Exception e = assertThrows(EvalError.class, () -> bsh.eval("x = ;"));
            assertThat(e.getMessage(), containsString("boolean byte char"));
            assertThat(e.getMessage(), not(containsString("<BOOLEAN>")));
        } finally {
            Interpreter.DEBUG.set(false);
        }
    }

    @Test
    public void interpreter_run_target_error() throws Exception {
        final StringReader in = new StringReader("\nthrow new RuntimeException('make target error');\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), false);

            bsh.setExitOnEOF(false);
            bsh.run();
            assertThat(baos.toString(), containsString("Target Exception: Uncaught Exception at line 2 in"));
            assertThat(baos.toString(), containsString("Caused by: java.lang.RuntimeException: make target error"));
        }
    }

    @Test
    public void interpreter_run_eval_error() throws Exception {
        final StringReader in = new StringReader("\nInterpreter.DEBUG.set(true);\nunknown();\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), false);
            PrintStream sout = System.out;
            PrintStream serr = System.err;
            System.setOut(new PrintStream(baos));
            System.setErr(new PrintStream(baos));
            bsh.setExitOnEOF(false);
            bsh.run();
            Interpreter.DEBUG.set(false);
            System.setOut(sout);
            System.setOut(serr);
            assertThat(baos.toString(), containsString("Evaluation Error: Command not found: unknown()"));
        }
    }

    @Test
    public void interpreter_run_interpreter_error() throws Exception {
        final StringReader in = new StringReader("\nint i = new java.util.concurrent.atomic.AtomicInteger(5);\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), false);

            bsh.setExitOnEOF(false);
            bsh.run();
            assertThat(baos.toString(), containsString("Internal Error: Not a primitive wrapper type"));
        }
    }

    @Test
    public void interpreter_run_parser_error() throws Exception {
        final StringReader in = new StringReader("\nInterpreter.DEBUG.set(true);\n)\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), false);
            PrintStream sout = System.out;
            PrintStream serr = System.err;
            System.setOut(new PrintStream(baos));
            System.setErr(new PrintStream(baos));
            bsh.setExitOnEOF(false);
            bsh.run();
            Interpreter.DEBUG.set(false);
            System.setOut(sout);
            System.setOut(serr);
            assertThat(baos.toString(), containsString("Parser Error: Unable to parse code syntax. Encountered: )"));
        }
    }

    @Test
    public void interpreter_run_trace() throws Exception {
        final StringReader in = new StringReader("\nInterpreter.TRACE = true;\n'abc'*3;\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), false);
            bsh.setExitOnEOF(false);
            bsh.run();
            Interpreter.TRACE = false;
            assertThat(baos.toString(), containsString("// 'abc' * 3"));
        }
    }

    @Test
    public void interpreter_eval_trace() throws Exception {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();) {
            final Interpreter bsh = new Interpreter();
            bsh.setOut(new PrintStream(baos));
            Interpreter.TRACE = true;
            bsh.eval("'abc' * 3;");
            Interpreter.TRACE = false;
            assertThat(baos.toString(), containsString("// 'abc' * 3"));
        }
    }

    @Test
    public void interpreter_run_return() throws Exception {
        final StringReader in = new StringReader("\nreturn 1;\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), true);
            bsh.setExitOnEOF(false);
            bsh.run();
            Interpreter.TRACE = false;
            assertThat(baos.toString(), containsString("--> $0 = 1I :int"));
        }
    }

    @Test
    public void interpreter_run_showresults() throws Exception {
        final StringReader in = new StringReader("\nreturn 1;\nvoid;\n");
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
            CommandLineReader repl = new CommandLineReader(in) ) {
            Interpreter bsh = new Interpreter(repl, new PrintStream(baos),
                new PrintStream(baos), true);
            bsh.setShowResults(false);
            bsh.setExitOnEOF(false);
            bsh.run();
            Interpreter.TRACE = false;
            assertThat(baos.toString(), not(containsString("--> $0 = 1I :int")));
        }
    }

    @Test
    public void eval_after_a_parse_error_still_works_on_the_same_thread() throws Exception {
        Interpreter bsh = new Interpreter();
        assertEquals(1, bsh.eval("return 1;"));
        assertThrows(EvalError.class, () -> bsh.eval("int = ;"));
        assertEquals(3, bsh.eval("return 1 + 2;"));
    }

    @Test
    public void nested_eval_while_the_outer_eval_is_running() throws Exception {
        Interpreter bsh = new Interpreter();
        assertEquals(6, bsh.eval("return eval(\"return 1 + 2;\") + 3;"));
        assertEquals(4, bsh.eval("return 4;"));
    }

    @Test
    public void a_deserialized_interpreter_can_eval() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(new Interpreter());
        }
        try (ObjectInputStream in = new ObjectInputStream(
                new ByteArrayInputStream(bytes.toByteArray()))) {
            Interpreter bsh = (Interpreter) in.readObject();
            assertEquals(3, bsh.eval("return 1 + 2;"));
        }
    }

    @Test
    public void the_parser_is_reused_after_an_eval_and_dropped_after_a_failed_one() throws Exception {
        Interpreter bsh = new Interpreter();
        bsh.eval("return 1;");
        Parser spare = bsh.spareParser.get();
        assertNotNull(spare);
        bsh.eval("return 2;");
        assertSame(spare, bsh.spareParser.get());
        assertThrows(EvalError.class, () -> bsh.eval("int = ;"));
        assertNull(bsh.spareParser.get());
        bsh.eval("return 3;");
        assertNotNull(bsh.spareParser.get());
    }

    @Test
    public void a_failed_eval_does_not_leave_tokenizer_state_for_the_next_one() throws Exception {
        Interpreter bsh = new Interpreter();
        assertThrows(EvalError.class, () -> bsh.eval("foo )"));
        assertEquals(5, bsh.eval("@powerful class C1 { } 5"));
    }

    @Test
    public void a_released_child_no_longer_holds_its_parser() throws Exception {
        Interpreter bsh = new Interpreter();
        Interpreter child = (Interpreter) bsh.eval("return this.interpreter;");
        assertNull(child.parser);
    }

}
