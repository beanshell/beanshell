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
 *                                                                           *
 * This file is part of the BeanShell Java Scripting distribution.           *
 * Documentation and updates may be found at http://www.beanshell.org/       *
 * Patrick Niemeyer (pat@pat.net)                                            *
 * Author of Learning Java, O'Reilly & Associates                            *
 *                                                                           *
 *****************************************************************************/

package bsh;

/**
    UtilEvalException is an error corresponding to an EvalException but
    thrown by a utility or other class that does not have the caller context
    (Node) available to it: an error in the script that the script can catch,
    such as an operator applied to an operand of the wrong type.
    See UtilEvalError for an explanation of the difference between
    UtilEvalError and EvalError.

    @see UtilEvalError
    @see EvalException
*/
class UtilEvalException extends UtilEvalError
{
    UtilEvalException( String s ) {
        super(s);
    }

    UtilEvalException( String s, Throwable cause ) {
        super(s, cause);
    }

    /**
        Override toEvalError to throw EvalException type.
    */
    @Override
    public EvalError toEvalError(
        String msg, Node node, CallStack callstack  )
    {
        return toEvalException( msg, node, callstack );
    }
}
