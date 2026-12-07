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

import java.math.BigDecimal;
import java.math.BigInteger;

class BSHUnaryExpression extends SimpleNode implements ParserConstants
{
    public int kind;
    public boolean postfix = false;

    BSHUnaryExpression(int id) { super(id); }

    public Object eval( CallStack callstack, Interpreter interpreter)
        throws EvalError
    {
        Node node = jjtGetChild(0);

        // If this is a unary increment of decrement (either pre or postfix)
        // then we need an LHS to which to assign the result.  Otherwise
        // just do the unary operation for the value.
        try {
            if ( kind == INCR || kind == DECR ) {
                LHS lhs = ((BSHPrimaryExpression)node).toLHS(
                    callstack, interpreter );
                return lhsUnaryOperation( lhs, interpreter.getStrictJava() );
            } else {
                Object operand = node.eval(callstack, interpreter);
                if ( operand == Primitive.NULL )
                    checkNullOperand( variableType(node, callstack) );
                return unaryOperation( operand, kind );
            }
        } catch ( UtilEvalError e ) {
            throw e.toEvalError( this, callstack );
        }
    }

    /** The declared type of an operand that is a plain variable name.
     * @param node the operand
     * @param callstack the evaluation call stack
     * @return the variable's type, or null when untyped or not a variable
     * @throws UtilEvalError thrown by getVariableImpl */
    private Class<?> variableType( Node node, CallStack callstack )
            throws UtilEvalError {
        if ( node.jjtGetNumChildren() != 1
                || !(node.jjtGetChild(0) instanceof BSHAmbiguousName) )
            return null;
        Variable var = callstack.top().getVariableImpl(
            ((BSHAmbiguousName) node.jjtGetChild(0)).text, true );
        return null == var ? null : var.getType();
    }

    /** Apply Java's null rule to a null operand of a wrapper type, as the
     * binary operators do: a null Integer, Character or other Number, or a
     * null Boolean with !, throws a NullPointerException. Any other null is
     * rejected by the operation itself.
     * @param type the operand's declared type, or null when untyped
     * @throws UtilTargetError for a null wrapper */
    private void checkNullOperand( Class<?> type ) throws UtilTargetError {
        if ( null == type )
            return;
        if ( kind == BANG ? type == Boolean.class
                : Number.class.isAssignableFrom(type)
                    || type == Character.class )
            throw new UtilTargetError( new NullPointerException(
                "null value with unary operator " + tokenImage(kind) ) );
    }

    private Object lhsUnaryOperation( LHS lhs, boolean strictJava )
        throws UtilEvalError
    {
        Interpreter.debug("lhsUnaryOperation");
        Object prevalue, postvalue;
        prevalue = lhs.getValue();
        if ( prevalue == Primitive.NULL )
            checkNullOperand( lhs.getDeclaredType() );
        postvalue = unaryOperation(prevalue, kind);

        Object retVal;
        if ( postfix )
            retVal = prevalue;
        else
            retVal = postvalue;

        // narrow to the declared type, as Java's implicit cast does (JLS 15.14.2)
        lhs.assign( Primitive.narrowLikeCast(
            postvalue, lhs.getDeclaredType() ), strictJava );
        return retVal;
    }

    private Object unaryOperation( Object op, int kind ) throws UtilEvalError
    {
        boolean primitive = op instanceof Primitive;
        if ( op instanceof Boolean )
            op = (Boolean) op ? Primitive.TRUE : Primitive.FALSE;
        else if ( op instanceof Byte )
            op = new Primitive(((Byte) op).byteValue());
        else if ( op instanceof Short )
            op = new Primitive(((Short) op).shortValue());
        else if ( op instanceof Character )
            op = new Primitive(((Character) op).charValue());
        else if ( op instanceof Integer )
            op = new Primitive(((Integer) op).intValue());
        else if ( op instanceof Long )
            op = new Primitive(((Long) op).longValue());
        else if ( op instanceof Float )
            op = new Primitive(((Float) op).floatValue());
        else if ( op instanceof Double )
            op = new Primitive(((Double) op).doubleValue());
        else if ( op instanceof BigInteger )
            op = new Primitive((BigInteger) op);
        else if ( op instanceof BigDecimal )
            op = new Primitive((BigDecimal) op);

        if ( !(op instanceof Primitive) )
            throw new UtilEvalException( "Unary operation " + tokenImage(kind)
                + " inappropriate for object" );

        Primitive result = Operators.unaryOperation((Primitive) op, kind);
        // Box updated reference values for assignment and prefix results.
        if ( !primitive && (kind == INCR || kind == DECR) )
            return result.getValue();
        return result;
    }

    @Override
    public String toString() {
        return super.toString() + ": " + tokenImage(kind);
    }
}
