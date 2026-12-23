/** Copyright 2018 Nick nickl- Lombard
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License. */
package bsh;

import java.util.ArrayList;
import java.util.List;

public class BSHTryWithResources extends SimpleNode {
    private static final long serialVersionUID = 1L;
    public BSHTryWithResources(int id) { super(id); }

    /** Declare the resources in order, adding each one's variable to
     * opened as soon as it exists, so that the ones already created can
     * be closed when a later one fails. */
    void open( CallStack callstack, Interpreter interpreter,
            List<Variable> opened) throws EvalError {
        for (int i=0; i < jjtGetNumChildren(); i++) {
            BSHAutoCloseable resource = (BSHAutoCloseable) jjtGetChild(i);
            resource.eval(callstack, interpreter);
            opened.add(resource.varThis);
        }
    }

    /** Close the opened resources in reverse order (JLS 14.20.3.1) and
     * return the exceptions thrown. */
    static List<Throwable> autoClose(List<Variable> opened) {
        List<Throwable> thrown = new ArrayList<>();
        for (int i=opened.size() - 1; i >= 0; i--) try {
            Object value = opened.get(i).getValue();
            if (value instanceof AutoCloseable)
                ((AutoCloseable) value).close();
        } catch (Throwable e) {
            thrown.add(e);
        }
        return thrown;
    }
}
