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
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.CompletionException;

import bsh.security.SecurityError;
import java.util.concurrent.atomic.AtomicInteger;

/**
    New object, new array, or inner class style allocation with body.
*/
class BSHAllocationExpression extends SimpleNode
{
    BSHAllocationExpression(int id) { super(id); }
    private static final AtomicInteger innerClassCount = new AtomicInteger();

    public Object eval( CallStack callstack, Interpreter interpreter)
        throws EvalError
    {
        // loose typed array initializer ex. new {1, 2, 3};
        if ( jjtGetNumChildren() == 1 && jjtGetChild(0)
                instanceof BSHArrayDimensions )
                return arrayAllocation( (BSHArrayDimensions) jjtGetChild(0),
                       Void.TYPE, callstack, interpreter );

        // type is either a class name or a primitive type
        Node type = jjtGetChild(0);

        // args is either constructor arguments or array dimensions
        Node args = jjtGetChild(1);

        if ( type instanceof BSHAmbiguousName )
        {
            BSHAmbiguousName name = (BSHAmbiguousName)type;

            if (args instanceof BSHArguments)
                return objectAllocation(name, (BSHArguments)args,
                    callstack, interpreter );
            else
                return objectArrayAllocation(name, (BSHArrayDimensions)args,
                    callstack, interpreter );
        }
        else
            return primitiveArrayAllocation((BSHPrimitiveType)type,
                (BSHArrayDimensions)args, callstack, interpreter );
    }

    private Object objectAllocation(
        BSHAmbiguousName nameNode, BSHArguments argumentsNode,
        CallStack callstack, Interpreter interpreter
    )
        throws EvalError
    {
        CallArguments arguments = argumentsNode.getCallArguments(callstack, interpreter);
        Object[] args = arguments.values;
        if ( args == null)
            throw new EvalError( "Null args in new.", this, callstack );

        // Lookup class
        Object obj = nameNode.toObject(
            callstack, interpreter, true /*force class*/ );


        Class<?> type = null;
        if ( obj instanceof ClassIdentifier )
            type = ((ClassIdentifier)obj).getTargetClass();
        else
            throw new EvalException(
                "Unknown class: "+nameNode.text, this, callstack );

        // Is an inner class style object allocation
        boolean hasBody = jjtGetNumChildren() > 2;

        // Validate if can construct a instance of this class
        try {
            Interpreter.mainSecurityGuard.canConstruct(type, args);
        } catch (SecurityError error) {
            throw error.toEvalError(this, callstack);
        }

        if ( hasBody )
        {
            return constructAnonymous( type, arguments,
                (BSHBlock)jjtGetChild(2), callstack, interpreter );
        } else
            return constructObject(type, arguments, callstack, interpreter);
    }

    /**
     * Construct an instance of an anonymous class from already evaluated
     * constructor arguments, and record the allocation on the instance's
     * namespace. The arguments are not evaluated again.
     * @param type the interface or superclass
     * @param body the class body; may belong to an edited copy of this node
     * @param callstack top is the scope the anonymous class is defined in
     */
    Object constructAnonymous( Class<?> type, CallArguments arguments,
            BSHBlock body, CallStack callstack, Interpreter interpreter )
        throws EvalError
    {
        NameSpace scope = callstack.top();
        Object obj = type.isInterface()
            ? constructWithInterfaceBody(
                type, arguments.values, body, callstack, interpreter )
            : constructWithClassBody(
                type, arguments, body, callstack, interpreter );
        This self = This.of(obj);
        if ( self != null )
            self.getNameSpace().setAllocation(
                new AllocationInfo(this, scope, type, arguments));
        return obj;
    }

    Object constructFromEnclosingInstance(Object obj, CallStack callstack,
            Interpreter interpreter ) throws EvalError {

        String typeString = "";
        if (jjtGetChild(0) instanceof BSHAmbiguousName)
            typeString = ((BSHAmbiguousName) jjtGetChild(0)).text;

        CallArguments arguments = new CallArguments(Reflect.ZERO_ARGS);
        if (jjtGetChild(1) instanceof BSHArguments)
            arguments = ((BSHArguments) jjtGetChild(1)).getCallArguments(callstack, interpreter);

        Class<?> type = null;
        for (Class<?> t : obj.getClass().getDeclaredClasses())
            if (Types.getBaseName(t.getName()).equals(typeString)) {
                type = t;
                break;
            }

        try {
            return Reflect.constructWithArguments(type, obj, arguments);
        } catch (InvocationTargetException e) {
            throw new TargetError("Object constructor", e.getCause(),
                    this, callstack, true);
        } catch (UtilEvalError e) {
            // an argument that can't be passed, such as a lambda that doesn't fit
            throw e.toEvalError(this, callstack);
        }
    }

    private Object constructObject(Class<?> type, CallArguments arguments,
            CallStack callstack, Interpreter interpreter ) throws EvalError {
        final boolean isGeneratedClass = Reflect.isGeneratedClass(type);
        if (isGeneratedClass) {
            This.registerConstructorContext(callstack, interpreter);
        }
        Object obj;
        try {
            obj = Reflect.constructWithArguments(type, null, arguments);
        } catch ( ReflectError e) {
            throw new EvalException(
                "Constructor error: " + e.getMessage(), this, callstack, e);
        } catch (InvocationTargetException | CompletionException e) {
            // No need to wrap this debug
            Interpreter.debug("The constructor threw an exception:\n\t"
                    + e.getCause());
            throw new TargetError("Object constructor", e.getCause(),
                    this, callstack, true);
        } catch (UtilEvalError e) {
            // an argument that can't be passed, such as a lambda that doesn't fit
            throw e.toEvalError(this, callstack);
        } finally {
            if (isGeneratedClass)
                // clean up, prevent memory leak
                This.registerConstructorContext(null, null);
        }
        String className = type.getName();
        // Is it an inner class?
        if ( className.indexOf("$") == -1 )
            return obj;

        // work through to class 'this'
        This ths = callstack.top().getThis( null );
        NameSpace instanceNameSpace = ths.getNameSpace();

        // method and class name spaces acceptable
        if ( null != Name.getClassNameSpace(instanceNameSpace)
                && !Reflect.getClassModifiers(obj.getClass()).hasModifier("static") ) {
            Reflect.getThisNS(obj).setParent(instanceNameSpace);
        } else if ( Reflect.getClassModifiers(obj.getClass()).hasModifier("static") ) {
            // add class static parent as instance parent
            Reflect.getThisNS(obj).setParent(Reflect.getThisNS(obj.getClass()).getParent());
        }

        return obj;
    }

    private Object constructWithClassBody(
        Class<?> type, CallArguments arguments, BSHBlock block,
        CallStack callstack, Interpreter interpreter )
        throws EvalError
    {
        try {
            Interpreter.mainSecurityGuard.canExtends(type);
        } catch (SecurityError error) {
            throw error.toEvalError(this, callstack);
        }

        String anon = "anon" + innerClassCount.incrementAndGet();
        String name = callstack.top().getName().replace('/', '_') + "$" + anon;
        try {
            This.CONTEXT_ARGS.get().put(anon,
                superConstructorArgs(type, arguments));
        } catch ( Throwable e ) {
            throw new EvalException("Error constructing inner class instance: "
                + e, this, callstack, e);
        }
        Modifiers modifiers = new Modifiers(Modifiers.CLASS);
        Class<?> clas = ClassGenerator.getClassGenerator().generateClass(
                name, modifiers, null/*interfaces*/, type/*superClass*/,
                block, ClassGenerator.Type.ANONYMOUS, callstack, interpreter );
        try {
            return Reflect.constructWithArguments( clas, null, arguments );
        } catch ( Exception e ) {
            Throwable cause = e;
            if ( e instanceof InvocationTargetException )
                cause = e.getCause();
            throw new EvalException("Error constructing inner class instance: "
                + e, this, callstack, cause);
        } finally {
            // this is the only instance and nothing can name the class, so let
            // it unload once the instance is gone
            interpreter.getClassManager().forgetAnonymousClass(clas.getName());
        }
    }

    /** The generated anonymous-class constructor forwards to super() using
     * static per-slot bytecode with no vararg awareness of its own, so the
     * vararg tail must already be wrapped (or not) correctly here, using the
     * same declared-type reasoning as an ordinary varargs invocation. */
    private static Object[] superConstructorArgs(Class<?> type, CallArguments arguments)
            throws Throwable {
        Invocable con = BshClassManager.memberCache.get(type)
                .findMethod(type.getName(), arguments.types);
        if ( con == null || !con.isVarArgs() || (con.isInnerClass() && !con.isStatic()) )
            return arguments.values;
        int lastIndex = con.getParameterCount() - 1;
        if ( lastIndex < 0 || lastIndex > arguments.values.length )
            return arguments.values;
        Class<?> arrayType = con.getParameterTypes()[lastIndex];
        Object[] source = arguments.values;
        int sourceIndex = lastIndex;
        // The caller may have passed the array itself rather than a tail. This
        // is the declared type, not the value: (Object[])null and (Object)null
        // are both a null value and only the type tells them apart.
        if ( arguments.values.length == con.getParameterCount() ) {
            Class<?> lastType = arguments.types[lastIndex];
            if ( null == lastType || arrayType.isAssignableFrom(lastType) )
                return arguments.values;
            if ( lastType == Object[].class && arguments.values[lastIndex] instanceof Object[] ) {
                source = (Object[]) arguments.values[lastIndex];
                sourceIndex = 0;
            }
        }
        Object[] wrapped = new Object[con.getParameterCount()];
        System.arraycopy(arguments.values, 0, wrapped, 0, lastIndex);
        // the tail has to be the constructor's own array type, not Object[],
        // or the super() call finds no matching constructor
        Class<?> component = arrayType.getComponentType();
        int tail = source.length - sourceIndex;
        Object varargs = Array.newInstance(component, tail);
        for ( int i = 0; i < tail; i++ )
            Array.set(varargs, i,
                    con.coerceToType(source[sourceIndex + i], component));
        wrapped[lastIndex] = varargs;
        return wrapped;
    }

    private Object constructWithInterfaceBody(
        Class<?> type, Object[] args, BSHBlock body,
        CallStack callstack, Interpreter interpreter )
        throws EvalError
    {
        NameSpace namespace = callstack.top();
        NameSpace local = new NameSpace(namespace, "AnonymousBlock");
        callstack.push(local);
        try {
            body.eval( callstack, interpreter, true/*overrideNamespace*/ );
        } finally {
            callstack.pop();
        }
        // statical import fields from the interface so that code inside
        // can refer to the fields directly (e.g. HEIGHT)
        local.importStatic( type );
        try {
            return local.getThis(interpreter).getInterface( type );
        } catch (SecurityError error) {
            throw error.toEvalError(this, callstack);
        }
    }

    private Object objectArrayAllocation(
        BSHAmbiguousName nameNode, BSHArrayDimensions dimensionsNode,
        CallStack callstack, Interpreter interpreter
    )
        throws EvalError
    {
        Class<?> type = nameNode.toClass( callstack, interpreter );

        return arrayAllocation( dimensionsNode, type, callstack, interpreter );
    }

    private Object primitiveArrayAllocation(
            BSHPrimitiveType typeNode, BSHArrayDimensions dimensionsNode,
            CallStack callstack, Interpreter interpreter)
            throws EvalError {
        Class<?> type = typeNode.getType();

        return arrayAllocation( dimensionsNode, type, callstack, interpreter );
    }

    private Object arrayAllocation(
            BSHArrayDimensions dimensionsNode, Class<?> type,
            CallStack callstack, Interpreter interpreter )
            throws EvalError {
        /*
            dimensionsNode can return either a fully initialized array or VOID.
            when VOID the prescribed array dimensions (defined and undefined)
            are contained in the node.
        */
        Object result = dimensionsNode.eval( type, callstack, interpreter );
        if ( result != Primitive.VOID )
            return result;
        else
            return arrayNewInstance( type, dimensionsNode, callstack, interpreter );
    }

    /**
        Create an array of the dimensions specified in dimensionsNode.
        dimensionsNode may contain a number of "undefined" as well as "defined"
        dimensions.
        <p>

        Background: in Java arrays are implemented in arrays-of-arrays style
        where, for example, a two dimensional array is a an array of arrays of
        some base type.  Each dimension-type has a Java class type associated
        with it... so if foo = new int[5][5] then the type of foo is
        int [][] and the type of foo[0] is int[], etc.  Arrays may also be
        specified with undefined trailing dimensions - meaning that the lower
        order arrays are not allocated as objects. e.g.
        if foo = new int [5][]; then foo[0] == null //true; and can later be
        assigned with the appropriate type, e.g. foo[0] = new int[5];
        (See Learning Java, O'Reilly & Associates more background).
        <p>

        To create an array with undefined trailing dimensions using the
        reflection API we must use an array type to represent the lower order
        (undefined) dimensions as the "base" type for the array creation...
        Java will then create the correct type by adding the dimensions of the
        base type to specified allocated dimensions yielding an array of
        dimensionality base + specified with the base dimensons unallocated.
        To create the "base" array type we simply create a prototype, zero
        length in each dimension, array and use it to get its class
        (Actually, I think there is a way we could do it with Class.forName()
        but I don't trust this).   The code is simpler than the explanation...
        see below.
    */
    private Object arrayNewInstance(
            Class<?> type, BSHArrayDimensions dimensionsNode,
            CallStack callstack, Interpreter interpreter) throws EvalError {
        if ( dimensionsNode.numUndefinedDims > 0 ) {
            Object proto = Array.newInstance(
                type, new int [dimensionsNode.numUndefinedDims] ); // zeros
            type = proto.getClass();
        }

        try {
            Object arr = Array.newInstance(
                type, dimensionsNode.definedDimensions);
            return arr;
        } catch( NegativeArraySizeException e1 ) {
            throw new TargetError( e1, this, callstack );
        } catch( Exception e ) {
            throw new EvalException("Can't construct primitive array: "
                    + e.getMessage(), this, callstack, e);
        }
    }
}
