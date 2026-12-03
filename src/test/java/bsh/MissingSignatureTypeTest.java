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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.StringReader;

import javax.script.ScriptEngine;
import javax.script.ScriptException;

import fixture.OptionalMethodFixture;

import org.junit.Test;
import org.junit.runner.RunWith;

import bsh.engine.BshScriptEngine;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.instanceOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

@RunWith(FilteredTestRunner.class)
public class MissingSignatureTypeTest {

    private static final String SCRIPT =
        "class C { NoSuchType m() { return 1; } }\nnew C();";

    @Test
    public void eval_reports_a_missing_signature_type_as_a_target_error() {
        TargetError e = assertThrows(TargetError.class,
            () -> new Interpreter().eval(SCRIPT));
        assertThat(e.getTarget(), instanceOf(NoClassDefFoundError.class));
        assertThat(e.getTarget().getMessage(), containsString("NoSuchType"));
        assertEquals(2, e.getErrorLineNumber());
    }

    @Test
    public void java_eval_called_from_a_running_script_gets_a_target_error()
            throws Exception {
        Interpreter outer = new Interpreter();
        outer.set("test", this);
        Object reported = outer.eval(
            "test.evalAndReport(new bsh.Interpreter(),"
            + " \"class C { NoSuchType m() { return 1; } } new C();\");");
        assertEquals("java.lang.NoClassDefFoundError", reported);
    }

    public String evalAndReport(Interpreter interpreter, String script) {
        try {
            interpreter.eval(script);
            return "no error";
        } catch (TargetError e) {
            return e.getTarget().getClass().getName();
        } catch (EvalError e) {
            return "EvalError";
        }
    }

    @Test
    public void script_engine_reports_it_as_a_script_exception() {
        ScriptEngine engine = new BshScriptEngine();
        assertThrows(ScriptException.class, () -> engine.eval(SCRIPT));
    }

    @Test
    public void run_loop_reports_it_as_a_target_exception() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(bytes);
        Interpreter interpreter = new Interpreter(
            new StringReader(SCRIPT + "\n"), out, out, false);
        interpreter.run();
        assertThat(interpreter.get("$_e"), instanceOf(NoClassDefFoundError.class));
    }

    @Test
    public void a_java_class_with_a_missing_dependency_is_catchable() throws Exception {
        Interpreter interpreter = new Interpreter();
        interpreter.setClassLoader(new MissingDependencyClassLoader());
        Object result = interpreter.eval(
            "try { new fixture.OptionalMethodFixture(); return \"no error\"; }"
            + " catch (NoClassDefFoundError e) { return e.getMessage(); }");
        assertThat((String) result, containsString("MissingDependency"));
    }

    @Test
    public void a_java_class_with_a_missing_dependency_is_a_target_error() {
        Interpreter interpreter = new Interpreter();
        interpreter.setClassLoader(new MissingDependencyClassLoader());
        TargetError e = assertThrows(TargetError.class,
            () -> interpreter.eval("new fixture.OptionalMethodFixture();"));
        assertThat(e.getTarget(), instanceOf(NoClassDefFoundError.class));
    }

    private static class MissingDependencyClassLoader extends ClassLoader {
        MissingDependencyClassLoader() {
            super(MissingSignatureTypeTest.class.getClassLoader());
        }

        @Override
        protected synchronized Class<?> loadClass(String name, boolean resolve)
                throws ClassNotFoundException {
            if (name.equals(OptionalMethodFixture.MissingDependency.class.getName()))
                throw new ClassNotFoundException(name);
            if (!name.equals(OptionalMethodFixture.class.getName()))
                return super.loadClass(name, resolve);

            // Define the fixture here so its method dependency uses this loader.
            Class<?> fixture = findLoadedClass(name);
            if (fixture == null) {
                String resource = name.replace('.', '/') + ".class";
                try (InputStream input = getParent().getResourceAsStream(resource)) {
                    if (input == null)
                        throw new ClassNotFoundException(name);
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[1024];
                    int count;
                    while ((count = input.read(buffer)) != -1)
                        bytes.write(buffer, 0, count);
                    byte[] definition = bytes.toByteArray();
                    fixture = defineClass(name, definition, 0, definition.length);
                } catch (IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
            if (resolve)
                resolveClass(fixture);
            return fixture;
        }
    }
}
