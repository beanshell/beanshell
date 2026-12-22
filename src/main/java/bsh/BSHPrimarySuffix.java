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

import java.lang.reflect.Array;
import java.util.List;
import java.util.Map.Entry;

class BSHPrimarySuffix extends SimpleNode
{
    public static final int
        CLASS = 6,
        INDEX = 1,
        NAME = 2,
        PROPERTY = 3,
        NEW = 4;

    public int operation;
    Object index;
    public String field;
    public boolean slice = false, step = false,
        hasLeftIndex = false, hasRightIndex = false,
        safeNavigate = false;

    BSHPrimarySuffix(int id) { super(id); }

    /*
        Perform a suffix operation on the given object and return the
        new value.
        <p>

        obj will be a Node when suffix evaluation begins, allowing us to
        interpret it contextually. (e.g. for .class) Thereafter it will be
        a value object or LHS (as determined by toLHS).
        <p>

        We must handle the toLHS case at each point here.
        <p>
    */
    public Object doSuffix(
        Object obj, boolean toLHS,
        CallStack callstack, Interpreter interpreter)
        throws EvalError
    {
        return doSuffix(obj, toLHS, callstack, interpreter, null);
    }

    Object doSuffix(Object obj, boolean toLHS, CallStack callstack,
            Interpreter interpreter, CallArguments.Result result) throws EvalError {
        Class<?> receiverType = result == null ? null : result.type;
        if (result != null) result.type = null;
        // Handle ".class" suffix operation
        // Prefix must be a BSHType
        if ( operation == CLASS )
            if ( obj instanceof BSHType ) {
                if ( toLHS )
                    throw new EvalException("Can't assign .class",
                        this, callstack );
                return ((BSHType)obj).getType( callstack, interpreter );
            } else
                throw new EvalException(
                    "Attempt to use .class suffix on non class.",
                    this, callstack );

        /*
            Evaluate our prefix if it needs evaluating first.
            If this is the first evaluation our prefix mayb be a Node
            (directly from the PrimaryPrefix) - eval() it to an object.
            If it's an LHS, resolve to a value.

            Note: The ambiguous name construct is now necessary where the node
            may be an ambiguous name.  If this becomes common we might want to
            make a static method nodeToObject() or something.  The point is
            that we can't just eval() - we need to direct the evaluation to
            the context sensitive type of result; namely object, class, etc.
        */
        if (obj instanceof Node) {
            if (result != null) {
                CallArguments.Result receiver = new CallArguments.Result();
                obj = CallArguments.eval((Node) obj, callstack, interpreter, receiver);
                receiverType = receiver.type;
            } else if (obj instanceof BSHAmbiguousName)
                obj = ((BSHAmbiguousName) obj).toObject(callstack, interpreter);
            else
                obj = ((Node) obj).eval(callstack, interpreter);
        } else if (obj instanceof LHS) try {
            if (result != null) receiverType = ((LHS) obj).getType();
            obj = ((LHS) obj).getValue();
        } catch (UtilEvalError e) {
            throw e.toEvalError(this, callstack);
        }

        try
        {
            switch(operation)
            {
                case INDEX:
                    Object indexed = doIndex(obj, toLHS, callstack, interpreter);
                    if (result != null && obj.getClass().isArray())
                        result.type = receiverType != null && receiverType.isArray()
                                ? receiverType.getComponentType() : obj.getClass().getComponentType();
                    return indexed;

                case NAME:
                    return doName(obj, toLHS, callstack, interpreter, result);

                case PROPERTY:
                    return doProperty( toLHS, obj, callstack, interpreter, result );

                case NEW:
                    return doNewInner(obj, toLHS, callstack, interpreter);
                default:
                    throw new InterpreterError( "Unknown suffix type" );
            }
        }
        catch(ReflectError e)
        {
            throw new EvalError("reflection error: " + e, this, callstack, e );
        }
    }

    /*
        Instance.new InnerClass() implementation
    */
    private Object doNewInner(Object obj, boolean toLHS,
            CallStack callstack, Interpreter interpreter) throws EvalError {
        BSHAllocationExpression alloc = (BSHAllocationExpression) jjtGetChild(0);
        if (Reflect.isGeneratedClass(obj.getClass())) {
            callstack.pop();
            callstack.push(Reflect.getThisNS(obj));
            return alloc.eval(callstack, interpreter);
        }

        return alloc.constructFromEnclosingInstance(obj, callstack, interpreter);
    }

    /*
        Field access, .length on array, or a method invocation
        Must handle toLHS case for each.
    */
    private Object doName(
        Object obj, boolean toLHS,
        CallStack callstack, Interpreter interpreter, CallArguments.Result result)
            throws EvalError, ReflectError {
        try {
            // Safe Navigate operator ?. abort on null
            if (this.safeNavigate && Primitive.NULL == obj)
                throw SafeNavigate.doAbort();

            // .length on array
            if ( field.equals("length") && obj.getClass().isArray() ) {
                // Validate if can get this field
                Interpreter.mainSecurityGuard.canGetField(obj, field);

                if ( toLHS )
                    throw new EvalError(
                        "Can't assign array length", this, callstack );
                else
                    return new Primitive(Array.getLength(obj));
            }

            // field access
            if ( jjtGetNumChildren() == 0 ) {
                // Validate if can get this field
                Interpreter.mainSecurityGuard.canGetField(obj, field);

                // reading a field of an undefined value gives void, also after ?.
                if ( !toLHS && Primitive.VOID == obj )
                    return Primitive.VOID;

                // a field of null throws a NullPointerException, as in Java
                if ( toLHS && Primitive.NULL == obj )
                    throw new UtilTargetError( new NullPointerException(
                        "Attempt to access field '" +field+"' on null value" ) );

                if ( toLHS ) try {
                    return Reflect.getLHSObjectField(obj, field);
                } catch (Throwable t) {
                    return new LHS(obj, field);
                }
                else try {
                    return Reflect.getObjectFieldValue(obj, field, result);
                } catch (ReflectError e) {
                    throw new UtilEvalError( e.getMessage(), e );
                }
            }

            // Method invocation
            // (LHS or non LHS evaluation can both encounter method calls)
            CallArguments arguments = ((BSHArguments)jjtGetChild(0))
                    .getCallArguments(callstack, interpreter);
            Object[] oa = arguments.values;

            // Validate if can invoke this method
            Interpreter.mainSecurityGuard.canInvokeMethod(obj, field, oa);

            return Reflect.invokeObjectMethod(
                obj, field, arguments, interpreter, callstack, this, result);
        } catch (UtilEvalError e1) {
            throw e1.toEvalError(this, callstack);
        }
    }

    /**
    */
    static int getIndexAux(Object obj, int idx, CallStack callstack,
        Interpreter interpreter, Node callerInfo )
                throws EvalError {
        int index;
        // an error in the index expression itself passes through as it is
        Object indexVal = callerInfo.jjtGetChild(idx).eval(
                callstack, interpreter );
        // a null index throws a NullPointerException, as unboxing does in Java
        if ( Primitive.NULL == indexVal )
            throw new TargetError( new NullPointerException(
                "null value as array index" ), callerInfo, callstack );
        try {
            if ( !(indexVal instanceof Primitive) )
                indexVal = Types.castObject(
                    indexVal, Integer.TYPE, Types.ASSIGNMENT );
            if ( !((Primitive) indexVal).isNumber() )
                throw Types.castError("int", StringUtil.typeString(indexVal), Types.ASSIGNMENT);
            index = (int) Primitive.castWrapper(Integer.TYPE, indexVal);
        } catch( Exception e ) {
            Interpreter.debug("doIndex: "+e);
            throw new EvalException(
                "Array index does not evaluate to an integer.",
                callerInfo, callstack, e);
        }
        return index;
    }

    /** Array index or bracket expression implementation.
     * @param obj array or list instance
     * @param toLHS whether to return an LHS instance
     * @param callstack the evaluation call stack
     * @param interpreter the evaluation interpreter
     * @return data as per index expression or LHS for assignment
     * @throws EvalError with evaluation exceptions */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private Object doIndex(
        Object obj, boolean toLHS,
        CallStack callstack, Interpreter interpreter )
                throws EvalError {
        // indexing null throws a NullPointerException, as in Java
        if ( Primitive.NULL == obj )
            throw new TargetError( new NullPointerException(
                "Attempt to index a null value" ), this, callstack );

        // Map or Entry index access not applicable to strict java
        if ( !interpreter.getStrictJava() ) {
            // allow index access for maps
            if ( Types.isPropertyTypeMap(obj) ) {
                Object key = jjtGetChild(0).eval(callstack, interpreter);
                return toLHS ? new LHS(obj, key)
                      : getProperty(obj, key, callstack);
            }
            // allow index access for map entries
            if ( Types.isPropertyTypeEntry(obj) ) {
                Object key = jjtGetChild(0).eval(callstack, interpreter);
                if ( toLHS ) {
                    if ( key.equals(((Entry) obj).getKey()) )
                        return new LHS(obj);
                    throw new EvalError("No such property: " + key, this, callstack);
                }
                return getProperty(obj, key, callstack);
            }
        }

        Class<?> cls = obj.getClass();
        if ( ( interpreter.getStrictJava() || !(obj instanceof List) )
                && !cls.isArray() )
            throw new EvalError("Not an array or List type", this, callstack );

        int length = obj instanceof List
                ? ((List) obj).size() : Array.getLength(obj);

        int index = length + 1;
        // allow index access for a Map.Entry array.
        if ( !interpreter.getStrictJava()
                && Types.isPropertyTypeEntryList(cls) ) {
            Object key = jjtGetChild(0).eval(callstack, interpreter);
            int idx = 0;
            boolean numeric = (key instanceof Primitive && ((Primitive) key).isNumber())
                || (Primitive.isWrapperType(key.getClass()) && Types.isNumeric(key));
            if ( numeric ) try {
                idx = (int) Primitive.castWrapper(Integer.TYPE, key);
            } catch ( UtilTargetError e ) {
                throw e.toEvalError( this, callstack );
            }
            if ( numeric && length > idx && -length < idx )
                index = idx;
            else if (toLHS) {
                Entry entry = Reflect.getEntryForKey(key, (Entry[]) obj);
                // a missing key is an error, as for a single entry
                if ( null == entry )
                    throw new EvalError("No such property: " + key, this, callstack);
                return new LHS(entry);
            }
            else
                return getProperty(obj, key, callstack);
        } else if ( index > length )
            index = getIndexAux( obj, 0, callstack, interpreter, this );

        // Negative index or slice expressions not applicable to strict java
        if ( !interpreter.getStrictJava() ) {
            if ( 0 > index )
                index = length + index;
            if ( this.slice ) {
                if ( toLHS )
                    throw new EvalError("cannot assign to array slice",
                            this, callstack);
                int rindex = 0, stepby = 0;
                if ( this.step ) {
                    Integer step = null;
                    if ( hasLeftIndex && hasRightIndex
                            && jjtGetNumChildren() == 3 )
                        step = getIndexAux(obj, 2, callstack, interpreter, this);
                    else if ( (!hasLeftIndex || !hasRightIndex)
                            && jjtGetNumChildren() == 2 )
                        step = getIndexAux(obj, 1, callstack, interpreter, this);
                    else if ( !hasLeftIndex && !hasRightIndex ) {
                        step = getIndexAux(obj, 0, callstack, interpreter, this);
                        index = 0;
                    }
                    if ( null != step ) {
                        if ( step == 0 )
                            throw new EvalError("array slice step cannot be zero",
                                    this, callstack);
                        stepby = step;
                    }
                }
                if ( hasLeftIndex && hasRightIndex )
                    rindex = getIndexAux(obj, 1, callstack, interpreter, this);
                else if ( !hasRightIndex )
                    rindex = length;
                else {
                    rindex = index;
                    index = 0;
                }
                if ( 0 > rindex )
                    rindex = length + rindex;
                if ( obj.getClass().isArray() )
                    return BshArray.slice(obj, index, rindex, stepby);
                return BshArray.slice((List<Object>) obj, index, rindex, stepby);
            }
        } else if ( this.slice )
            throw new EvalError("expected ']' but found ':'", this, callstack);


        if ( toLHS )
            return new LHS(obj, index);
        else try {
            return BshArray.getIndex(obj, index);
        } catch ( UtilEvalError e ) {
            throw e.toEvalError("Error array get index", this, callstack);
        }
    }

    /** Read a map, entry or entry array element by key.
     * @param obj the map, entry or entry array
     * @param key the key
     * @param callstack default eval call stack
     * @return the element, or void if there is none
     * @throws EvalError if reading it fails */
    private Object getProperty(Object obj, Object key, CallStack callstack)
            throws EvalError {
        try {
            return Reflect.getObjectProperty(obj, key);
        } catch ( UtilEvalError e ) {
            throw e.toEvalError(this, callstack);
        }
    }

    /**
        Property access.
        Must handle toLHS case.
    */
    private Object doProperty( boolean toLHS,
        Object obj, CallStack callstack, Interpreter interpreter, CallArguments.Result result )
        throws EvalError
    {
        if(obj == Primitive.VOID)
            throw new EvalError(
            "Attempt to access property on undefined variable or class name",
                this, callstack );

        // a property of null throws a NullPointerException, as in Java
        if ( Primitive.NULL == obj )
            throw new TargetError( new NullPointerException(
                "Attempt to access property on null value" ), this, callstack );

        if ( obj instanceof Primitive )
            throw new EvalError("Attempt to access property on a primitive",
                this, callstack );

        Object value = jjtGetChild(0).eval(callstack, interpreter);

        if ( !( value instanceof String ) )
            throw new EvalError(
                "Property expression must be a String or identifier.",
                this, callstack );

        if ( toLHS )
            return new LHS(obj, (String)value);

        Object val;
        try {
            val = Reflect.getObjectProperty( obj, (String)value, result );
        } catch (UtilEvalError e) {
            throw e.toEvalError(this, callstack);
        }

        if ( Primitive.VOID == val ) {
            // a missing map key or entry is void, as with m.key
            if ( Types.isPropertyTypeMap(obj) || Types.isPropertyTypeEntry(obj)
                    || Types.isPropertyTypeEntryList(obj.getClass()) )
                return Primitive.VOID;
            throw new EvalException("No such property: " + value,
                this, callstack );
        }

        return null == val || Primitive.NULL == val
                ? Primitive.NULL : Primitive.unwrap(val);
    }

    @Override
    public String toString() {
        if (operation == INDEX)
            return super.toString() + ":INDEX [" + hasLeftIndex + ":" + slice + " " + hasRightIndex + ":" + step + "]";
        if (operation == NAME)
            return super.toString() + ":NAME " + field;
        if (operation == PROPERTY)
            return super.toString() + ":PROPERTY {}";
        if (operation == NEW)
            return super.toString() + ":NEW new";
        if (operation == CLASS)
            return super.toString() + ":CLASS class";
        return super.toString() + ":NO OPERATION";
    }
}

