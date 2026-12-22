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
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.security.Security;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.regex.Pattern;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static bsh.This.Keys.BSHTHIS;
import static bsh.This.Keys.BSHSTATIC;
import static bsh.This.Keys.BSHCLASSMODIFIERS;
import static bsh.Capabilities.haveAccessibility;
/**
 * All of the reflection API code lies here.  It is in the form of static
 * utilities.  Maybe this belongs in LHS.java or a generic object
 * wrapper class.
 *
 * @author Pat Niemeyer
 * @author Daniel Leuck
 * @author Nick nickl- Lombard
 */
/*
    Note: This class is messy.  The method and field resolution need to be
    rewritten.  Various methods in here catch NoSuchMethod or NoSuchField
    exceptions during their searches.  These should be rewritten to avoid
    having to catch the exceptions.  Method lookups are now cached at a high
    level so they are less important, however the logic is messy.
*/
public final class Reflect {
    public static final Object[] ZERO_ARGS = {};
    public static final Class<?>[] ZERO_TYPES = {};
    static final String GET_PREFIX = "get";
    static final String SET_PREFIX = "set";
    static final String IS_PREFIX = "is";
    private static final Pattern DEFAULT_PACKAGE
        = Pattern.compile("[^\\.]+|bsh\\..*");
    private static final Pattern PACKAGE_ACCESS;
    static {
        String packageAccess = Security.getProperty("package.access");
        if (null == packageAccess) packageAccess = "null";

        String pattern = Stream.of(packageAccess.split(","))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.joining("|", "(?:", ").*"));
        PACKAGE_ACCESS = Pattern.compile(pattern);
    }


    /** Invoke method on arbitrary object instance. May be static (through the object
     * instance) or dynamic. Object may be a bsh scripted object (bsh.This type).
     * @return the result of the method call */
    public static Object invokeObjectMethod(
            Object object, String methodName, Object[] args,
            Interpreter interpreter, CallStack callstack,
            Node callerInfo) throws EvalError {
        return invokeObjectMethod(object, methodName, new CallArguments(args),
                interpreter, callstack, callerInfo, null);
    }

    static Object invokeObjectMethod(Object object, String methodName, CallArguments arguments,
            Interpreter interpreter, CallStack callstack, Node callerInfo,
            CallArguments.Result result) throws EvalError {
        Object[] args = arguments.values;
        // Bsh scripted object
        if (object instanceof This && !This.isExposedThisMethod(methodName))
            return ((This) object).invokeMethod(
                    methodName, arguments, interpreter, callstack, callerInfo,
                    false/* declaredOnly */, result);
        // Plain Java object, script engine exposed instance and find java method to invoke
        BshClassManager bcm = interpreter.getClassManager();
        // Flag primitive for overwrites, value/type exposure and recursion loop metigation.
        boolean isPrimitive = object instanceof Primitive;
        try { // The type exposed to script engine and used for method lookup
            Class<?> type = object.getClass();
            if (isPrimitive) { // Overwrite methods cosmetically deferred to bsh.Primitive
                if (methodName.equals("equals")) return ((Primitive)object).equals(args[0]);
                // NULL and VOID remain Primitive the rest are value/primitive type exposed
                if (object != Primitive.NULL && object != Primitive.VOID) {
                    type = ((Primitive)object).getType();
                    object = Primitive.unwrap(object);
                } // Cosmetic Void.TYPE returned while internal type remains bsh.Primitive
                if (methodName.equals("getType") || methodName.equals("getClass"))
                    return (object == Primitive.VOID) ? ((Primitive)object).getType() : type;
            } try { // Script engine exposed instance for method lookup and invocation here
                Invocable method = resolveExpectedJavaMethod(
                        bcm, type, object, methodName, arguments, false);
                NameSpace ns = getThisNS(object);
                if (null != ns) ns.setNode(callerInfo);
                if (result != null) result.type = method.getReturnType();
                return method.invokeWithArguments(object, arguments); // script engine exposed instance call
            } catch (ReflectError re) { // Void has overstayed its welcome round about here
                if (object == Primitive.VOID) throw new EvalError("Attempt to invoke method: "
                    + methodName + "() on undefined", callerInfo, callstack, re);
                // Handle primitive method not found. Autoboxing or magic math method lookup.
                // Errors gets rolled up, and not found is deferred back to exposed type.
                if (isPrimitive && !interpreter.getStrictJava()) try { // mitigate recursion
                    if (!Types.isNumeric(object)) return invokeObjectMethod( // autobox type
                        object, methodName, args, interpreter, callstack, callerInfo);
                    return numericMathMethod( // find magic math method on all numeric types
                        object, type, methodName, args, interpreter, callstack, callerInfo);
                } catch (TargetError te) { throw te; // method found but errored throw it up
                } catch (EvalError ee) { /* not found deffered fall through to exposed type */ }
                throw new EvalError( // Deferred/unhandled method not found on exposed type
                    "Error in method invocation: " + re.getMessage(), callerInfo, callstack, re);
            } catch (InvocationTargetException e) {
                throw targetErrorFromTargetException(e, methodName, callstack, callerInfo);
            }
        } catch (UtilEvalError e) {
            throw e.toEvalError(callerInfo, callstack);
        }
    }

    /** Package scoped target error, extracted as a method, to prevent duplication.
     * Due to the two paths leading to method invocation, via BSHMethodInvocation and
     * BSHPrimarySuffix, gets consolidated here.
     * @return error instance to throw */
    static TargetError targetErrorFromTargetException(InvocationTargetException e,
            String methodName, CallStack callstack, Node callerInfo) {
        String msg = "Method Invocation " + methodName;
        Throwable te = e.getCause();
        // Try to squeltch the native code stack trace if the exception was caused by
        // a reflective call back into the bsh interpreter (e.g. eval() or source()
        boolean isNative = true;
        if (te instanceof EvalError)
            isNative = (te instanceof TargetError) && ((TargetError) te).inNativeCode();

        return new TargetError(msg, te, callerInfo, callstack, isNative);
    }

    /** Determine which math class to call first, based on the floating point flag.
     * If the method is not found on the primary class, attempt using alternative.
     * Errors and exceptions will abort and get rolled up.
     * @return the result of the method call */
    private static Object numericMathMethod(Object object, Class<?> type, String methodName,
            Object[] args, Interpreter interpreter, CallStack callstack, Node callerInfo)
            throws EvalError {
        Class<?> mathType = Types.isFloatingpoint(object) ? BigDecimal.class : BigInteger.class;
        try {
            return invokeMathMethod(mathType,
                    object, type, methodName, args, interpreter, callstack, callerInfo);
        } catch (TargetError te) { // method found but errored lets throw it back up
            throw te.reThrow("Method found on " + mathType.getSimpleName() + " but with error");
        } catch (EvalError ee) { // method not found try alternative math provider
            return invokeMathMethod(
                Types.isFloatingpoint(object) ? BigInteger.class : BigDecimal.class,
                    object, type, methodName, args, interpreter, callstack, callerInfo);
        }
    }

    /** Cast object up to math type, and invoke the math method with the supplied
     * arguments. Assess the method return, if mathType, cast return back down to
     * return type and complete the magic. Otherwise return non chaining result.
     * @return the result of the method call */
    private static Object invokeMathMethod(Class<?> mathType, Object object, Class<?> returnType,
        String methodName, Object[] args, Interpreter interpreter, CallStack callstack,
            Node callerInfo) throws EvalError {
        try {
            // the receiver converts like an explicit cast, 1.5f.bitLength() uses 1
            Object value = Primitive.unwrap(object);
            Object receiver = value instanceof Number
                ? Primitive.castNumberStrictJava(mathType, (Number) value)
                : Primitive.castWrapper(mathType, object);
            Object retrn = invokeObjectMethod(receiver,
                methodName, args, interpreter, callstack, callerInfo);
            if (retrn instanceof Primitive && ((Primitive)retrn).getType() == mathType)
                return Primitive.wrap(Primitive.castWrapper(returnType, retrn), returnType);
            return retrn;
        } catch (UtilTargetError e) {
            throw e.toEvalError(callerInfo, callstack);
        }
    }

    /**
        Invoke a method known to be static.
        No object instance is needed and there is no possibility of the
        method being a bsh scripted method.
    */
    public static Object invokeStaticMethod(
            BshClassManager bcm, Class<?> clas, String methodName,
            Object [] args, Node callerInfo )
                    throws ReflectError, UtilEvalError,
                           InvocationTargetException {
        return invokeStaticMethod(bcm, clas, methodName, new CallArguments(args), callerInfo, null);
    }

    static Object invokeStaticMethod(BshClassManager bcm, Class<?> clas, String methodName,
            CallArguments arguments, Node callerInfo, CallArguments.Result result)
            throws ReflectError, UtilEvalError, InvocationTargetException {
        Interpreter.debug("invoke static Method");
        NameSpace ns = getThisNS(clas);
        if (null != ns)
            ns.setNode(callerInfo);
        Invocable method = resolveExpectedJavaMethod(
            bcm, clas, null, methodName, arguments, true);
        if (result != null) result.type = method.getReturnType();
        return method.invokeWithArguments(null, arguments);
    }

    public static Object getStaticFieldValue(Class<?> clas, String fieldName)
            throws UtilEvalError, ReflectError {
        return getFieldValue( clas, null, fieldName, true/*onlystatic*/);
    }

    /**
     * Check for a field with the given name in a java object or scripted object
     * if the field exists fetch the value, if not check for a property value.
     * If neither is found return Primitive.VOID.
     */
    public static Object getObjectFieldValue( Object object, String fieldName )
            throws UtilEvalError, ReflectError {
        return getObjectFieldValue(object, fieldName, null);
    }

    /** Same as {@link #getObjectFieldValue(Object, String)}, optionally
     * reporting the field's or property getter's declared type. */
    static Object getObjectFieldValue(
            Object object, String fieldName, CallArguments.Result result )
            throws UtilEvalError, ReflectError {
        if ( object instanceof This ) {
            return ((This) object).namespace.getVariable( fieldName );
        } else if( object == Primitive.NULL ) {
            throw new UtilTargetError( new NullPointerException(
                "Attempt to access field '" +fieldName+"' on null value" ) );
        } else {
            try {
                Object value = getFieldValue(
                    object.getClass(), object, fieldName, false/*onlystatic*/);
                if (result != null) result.field(object, fieldName);
                return value;
            } catch ( ReflectError e ) {
                // no field, try property access, a Class value also reaches
                // the static getters of the class it stands for
                if ( hasObjectPropertyGetter( object.getClass(), fieldName )
                        || object instanceof Class && hasObjectPropertyGetter(
                            (Class<?>) object, fieldName) )
                    return getObjectProperty( object, fieldName, result );
                else
                    throw e;
            }
        }
    }

    static LHS getLHSStaticField(Class<?> clas, String fieldName)
            throws UtilEvalError, ReflectError {
        try {
            Invocable f = resolveExpectedJavaField(
                clas, fieldName, true/*onlystatic*/);
            return new LHS(f);
        } catch ( ReflectError e ) {
            NameSpace ns = getThisNS(clas);
            if (isGeneratedClass(clas) && null != ns && ns.isClass) {
                Variable var = ns.getVariableImpl(fieldName, true);
                if ( null != var && (!var.hasModifier("private")
                        || haveAccessibility()) )
                    return new LHS(ns, fieldName);
            }

            // not a field, try property access
            if ( hasObjectPropertySetter( clas, fieldName ) )
                return new LHS( clas, fieldName );
            else
                throw e;
        }
    }

    /**
        Get an LHS reference to an object field.

        This method also deals with the field style property access.
        In the field does not exist we check for a property setter.
    */
    static LHS getLHSObjectField( Object object, String fieldName )
            throws UtilEvalError, ReflectError {
        if ( object instanceof This )
            return new LHS( ((This)object).namespace, fieldName, false );
        try {
            Invocable f = resolveExpectedJavaField(
                object.getClass(), fieldName, false/*staticOnly*/ );
            return new LHS(object, f);
        } catch ( ReflectError e ) {
            NameSpace ns = getThisNS(object);
            if (isGeneratedClass(object.getClass()) && null != ns && ns.isClass) {
                Variable var = ns.getVariableImpl(fieldName, true);
                if ( null != var && (!var.hasModifier("private")
                        || haveAccessibility()) )
                    return new LHS(ns, fieldName);
            }
            // not a field, try property access
            if ( hasObjectPropertySetter( object.getClass(), fieldName ) )
                return new LHS( object, fieldName );
            else
                throw e;
        }
    }

    private static Object getFieldValue(
            Class<?> clas, Object object, String fieldName, boolean staticOnly)
            throws UtilEvalError, ReflectError {
        Invocable f;
        try {
            f = resolveExpectedJavaField(clas, fieldName, staticOnly);
        } catch ( ReflectError e ) {
            NameSpace ns = getThisNS(clas);
            if (isGeneratedClass(clas) && null != ns && ns.isClass)
                if (staticOnly) {
                    Variable var = ns.getVariableImpl(fieldName, true);
                    Object val = Primitive.VOID;
                    if ( null != var && (!var.hasModifier("private")
                            || haveAccessibility()) )
                        val = ns.unwrapVariable(var);
                    if (Primitive.VOID != val)
                        return val;
                }
                else if (null != (ns = getThisNS(object))) {
                    Variable var = ns.getVariableImpl(fieldName, true);
                    Object val = Primitive.VOID;
                    if ( null != var && (!var.hasModifier("private")
                            || haveAccessibility()) )
                        val = ns.unwrapVariable(var);
                    if (Primitive.VOID != val)
                        return val;
                }
            // Lambda wrappers, proxies and Java classes implement a scripted interface
            // without a namespace; its constants live only in the interface's static namespace.
            if (null == ns && GeneratedClass.class.isAssignableFrom(clas)) {
                Object constant = scriptedInterfaceConstant(clas, fieldName);
                if (constant != Primitive.VOID)
                    return constant;
            }
            throw e;
        }
        return invokeField(f, object, fieldName);
    }

    private static Object invokeField(Invocable f, Object object, String fieldName)
            throws UtilEvalError, ReflectError {
        try {
            return f.invoke(object);
        } catch(InvocationTargetException e) {
            if (e.getCause() instanceof InterpreterError)
                throw (InterpreterError)e.getCause();
            if (e.getCause() instanceof UtilEvalError)
                throw new UtilTargetError(e.getCause());
            // the class failed to initialize
            if (e.getCause() instanceof Error)
                throw new UtilTargetError(e.getCause());
            throw new ReflectError("Can't access field: "
                + fieldName, e.getCause());
        }
    }

    private static Object scriptedInterfaceConstant(Class<?> clas, String fieldName)
            throws UtilEvalError {
        for (Class<?> iface : clas.getInterfaces()) {
            if (isGeneratedClass(iface)) {
                NameSpace ns = getThisNS(iface);
                Variable var = ns == null ? null : ns.getVariableImpl(fieldName, true);
                if (var != null && (!var.hasModifier("private") || haveAccessibility()))
                    return ns.unwrapVariable(var);
            }
            Object inherited = scriptedInterfaceConstant(iface, fieldName);
            if (inherited != Primitive.VOID)
                return inherited;
        }
        return Primitive.VOID;
    }

    /*
        Note: this method and resolveExpectedJavaField should be rewritten
        to invert this logic so that no exceptions need to be caught
        unecessarily.  This is just a temporary impl.
        @return the field or null if not found
    */
    protected static Invocable resolveJavaField(
            Class<?> clas, String fieldName, boolean staticOnly )
            throws UtilEvalError {
        try {
            return resolveExpectedJavaField( clas, fieldName, staticOnly );
        } catch ( ReflectError e ) {
            return null;
        }
    }

    /**
        @throws ReflectError if the field is not found.
    */
    /*
        Note: this should really just throw NoSuchFieldException... need
        to change related signatures and code.
    */
    protected static Invocable resolveExpectedJavaField(
            Class<?> clas, String fieldName, boolean staticOnly)
            throws UtilEvalError, ReflectError {
        Invocable field = BshClassManager.memberCache
                .get(clas).findField(fieldName);

        if (null == field)
            throw new ReflectError("No such field: "
                    + fieldName + " for class: " + clas.getName());

        if ( staticOnly && !field.isStatic() )
            throw new UtilEvalError(
                "Can't reach instance field: " + fieldName
              + " from static context: " + clas.getName() );

        return field;
    }

    /**
        This method wraps resolveJavaMethod() and expects a non-null method
        result. If the method is not found it throws a descriptive ReflectError.
    */
    protected static Invocable resolveExpectedJavaMethod(
            BshClassManager bcm, Class<?> clas, Object object,
            String name, Object[] args, boolean staticOnly )
            throws ReflectError, UtilEvalError {
        return resolveExpectedJavaMethod(bcm, clas, object, name, new CallArguments(args), staticOnly);
    }

    static Invocable resolveExpectedJavaMethod(BshClassManager bcm, Class<?> clas,
            Object object, String name, CallArguments arguments, boolean staticOnly)
            throws ReflectError, UtilEvalError {
        if ( object == Primitive.NULL )
            throw new UtilTargetError( new NullPointerException(
                "Attempt to invoke method " +name+" on null value" ) );

        Class<?>[] types = arguments.types;
        Invocable method = resolveJavaMethod( clas, name, types, staticOnly );
        if ( null != bcm && bcm.getStrictJava()
                && method != null && method.getDeclaringClass().isInterface()
                && method.getDeclaringClass() != clas
                && Modifier.isStatic(method.getModifiers()))
            // static interface methods are class only
            method = null;

        if ( method == null )
            throw new ReflectError(
                ( staticOnly ? "Static method " : "Method " )
                + StringUtil.methodString(name, types) +
                " not found in class'" + clas.getName() + "'");

        return method;
    }

    /**
        The full blown resolver method.  All other method invocation methods
        delegate to this.  The method may be static or dynamic unless
        staticOnly is set (in which case object may be null).
        If staticOnly is set then only static methods will be located.
        <p>

        This method performs caching (caches discovered methods through the
        class manager and utilizes cached methods.)
        <p>

        This method determines whether to attempt to use non-public methods
        based on Capabilities.haveAccessibility() and will set the accessibilty
        flag on the method as necessary.
        <p>

        If, when directed to find a static method, this method locates a more
        specific matching instance method it will throw a descriptive exception
        analogous to the error that the Java compiler would produce.
        Note: as of 2.0.x this is a problem because there is no way to work
        around this with a cast.


        @param staticOnly
            The method located must be static, the object param may be null.
        @return the method or null if no matching method was found.
    */
    protected static Invocable resolveJavaMethod(
            Class<?> clas, String name, Class<?>[] types,
            boolean staticOnly ) throws UtilEvalError {
        if ( clas == null )
            throw new InterpreterError("null class");

        Invocable method = BshClassManager.memberCache
                .get(clas).findMethodOrProperty(name, types);
        Interpreter.debug("resolved java method: ", method, " on class: ", clas);
        checkFoundStaticMethod( method, staticOnly, clas );
        return method;
    }

    /** Find a static method member of baseClass, for the given name.
     * @param baseClass class to query
     * @param methodName method name to find
     * @return a BshMethod wrapped Method. */
    static BshMethod staticMethodImport(Class<?> baseClass, String methodName) {
        Invocable method = BshClassManager.memberCache.get(baseClass)
                .findStaticMethod(methodName);
        if (null != method)
            return new BshMethod(method, null);
        return null;
    }

    /**
        Primary object constructor
        This method is simpler than those that must resolve general method
        invocation because constructors are not inherited.
     <p>
     This method determines whether to attempt to use non-public constructors
     based on Capabilities.haveAccessibility() and will set the accessibilty
     flag on the method as necessary.
     <p>
    */
    static Object constructObject( Class<?> clas, Object[] args )
            throws ReflectError, InvocationTargetException, UtilEvalError {
        return constructObject(clas, null, args);
    }
    static Object constructObject( Class<?> clas, Object object, Object[] args )
            throws ReflectError, InvocationTargetException, UtilEvalError {
        return constructWithArguments(clas, object, new CallArguments(args));
    }

    static Object constructWithArguments(Class<?> clas, Object object, CallArguments arguments)
            throws ReflectError, InvocationTargetException, UtilEvalError {
        Object[] args = arguments.values;
        if ( null == clas )
            return Primitive.NULL;
        if ( clas.isInterface() )
            throw new ReflectError(
                "Can't create instance of an interface: "+clas);

        Class<?>[] types = arguments.types;
        if (clas.isMemberClass() && !isStatic(clas) && null != object)
            types = Stream.concat(Stream.of(object.getClass()),
                    Stream.of(types)).toArray(Class[]::new);
        Interpreter.debug("Looking for most specific constructor: ", clas);
        Invocable con = BshClassManager.memberCache.get(clas)
                .findMethod(clas.getName(), types);
        if ( con == null || (args.length != con.getParameterCount()
                    && !con.isVarArgs() && !con.isInnerClass()))
            throw cantFindConstructor( clas, types );

        try {
            return con.invokeWithArguments(object, arguments);
        } catch(InvocationTargetException  e) {
            if (e.getCause().getCause() instanceof IllegalAccessException)
                throw new ReflectError(
                    "We don't have permission to create an instance. "
                    + e.getCause().getCause().getMessage()
                    + " Use setAccessibility(true) to enable access.",
                    e.getCause().getCause());
            throw e;
        }
    }


    /**
     * Find the best match for signature idealMatch and return the method.
     * This method anticipates receiving the full list of BshMethods of
     * the same name, regardless of the potential arity/validity of
     * each method.
     *
     * @param idealMatch the signature to look for
     * @param methods the set of candidate {@link BshMethod}s which
     * differ only in the types of their arguments.
     */
    public static BshMethod findMostSpecificBshMethod(
            Class<?>[] idealMatch, List<BshMethod> methods ) {
        Interpreter.debug("find most specific BshMethod for: "+
                          Arrays.toString(idealMatch));
        int match = findMostSpecificBshMethodIndex( idealMatch, methods );
        return match == -1 ? null : methods.get(match);
    }


    /**
     * Resolve a call carrying a lambda argument.
     *
     * Fixed-arity candidates are no longer tried to exhaustion over every
     * round before expanding any varargs candidate: a natural-signature pass
     * (rounds 1-2, analogous to JLS 15.12.2 phases 1-2) runs first, then an
     * expanded-varargs pass at the same rounds (phase 3), and only then do
     * the two passes repeat at BSH_ASSIGNABLE (bsh's own round-four
     * extension, with no Java equivalent -- fixed-shaped candidates keep
     * first refusal there, preserving ties existing tests depend on).
     *
     * Within each round range, candidates a lambda can only reach through
     * BshLambda.castLambda's raw shortcut (Object/BshLambda taking any
     * lambda at BSH_ASSIGNABLE without being a functional interface) are
     * held back to a final pair of raw-only passes, fixed before varargs --
     * otherwise a fixed-arity f(Object) would beat f(Runnable...) though
     * Java rejects the former outright and picks the latter.
     *
     * @param lambdas the lambda arguments by position, as lambdaDescriptors
     * @param fixedSigs the same-arity candidate signatures
     * @param fixedRemap their indices in the caller's method list
     * @param varargsSigs the varargs candidate signatures, expanded to arity
     * @param varargsRemap their indices in the caller's method list
     * @return the index of the chosen method, or -1
     */
    private static int findMostSpecificForLambdaCall(Class<?>[] idealMatch,
            LambdaDescriptor[] lambdas,
            Class<?>[][] fixedSigs, List<Integer> fixedRemap,
            Class<?>[][] varargsSigs, List<Integer> varargsRemap) {
        int match = findMostSpecificFunctional( idealMatch, lambdas, fixedSigs, fixedRemap,
            Types.JAVA_BASE_ASSIGNABLE, Types.JAVA_BOX_TYPES_ASSIGABLE );
        if ( match < 0 )
            match = findMostSpecificFunctional( idealMatch, lambdas, varargsSigs, varargsRemap,
                Types.JAVA_BASE_ASSIGNABLE, Types.JAVA_BOX_TYPES_ASSIGABLE );
        if ( match < 0 )
            match = findMostSpecificFunctional( idealMatch, lambdas, fixedSigs, fixedRemap,
                Types.BSH_ASSIGNABLE, Types.BSH_ASSIGNABLE );
        if ( match < 0 )
            match = findMostSpecificFunctional( idealMatch, lambdas, varargsSigs, varargsRemap,
                Types.BSH_ASSIGNABLE, Types.BSH_ASSIGNABLE );
        if ( match < 0 )
            match = findMostSpecificRaw( idealMatch, fixedSigs, fixedRemap );
        if ( match < 0 )
            match = findMostSpecificRaw( idealMatch, varargsSigs, varargsRemap );
        Interpreter.debug(" match (lambda) ="+match);
        return match;
    }

    /** The best match over the given rounds, among the candidates each
        lambda can reach without BshLambda.castLambda's raw shortcut. */
    private static int findMostSpecificFunctional(Class<?>[] idealMatch,
            LambdaDescriptor[] lambdas, Class<?>[][] sigs, List<Integer> remap,
            int firstRound, int lastRound) {
        List<Class<?>[]> kept = new ArrayList<>();
        List<Integer> keptRemap = new ArrayList<>();
        candidates:
        for ( int i = 0; i < sigs.length; i++ ) {
            for ( int p = 0; p < lambdas.length; p++ )
                if ( lambdas[p] != null && isRawLambdaTargetOnly(lambdas[p], sigs[i][p]) )
                    continue candidates;
            kept.add( sigs[i] );
            keptRemap.add( remap.get(i) );
        }
        int match = findMostSpecificSignature(
            idealMatch, kept.toArray(new Class[kept.size()][]), firstRound, lastRound );
        return match < 0 ? -1 : keptRemap.get(match);
    }

    /** The best match at BSH_ASSIGNABLE, where the raw shortcut applies. */
    private static int findMostSpecificRaw(Class<?>[] idealMatch,
            Class<?>[][] sigs, List<Integer> remap) {
        int match = findMostSpecificSignature( idealMatch, sigs,
            Types.BSH_ASSIGNABLE, Types.BSH_ASSIGNABLE );
        return match < 0 ? -1 : remap.get(match);
    }

    /** Whether nothing but BshLambda.castLambda's raw shortcut -- Object and
        BshLambda take any lambda at BSH_ASSIGNABLE, without being functional
        interfaces -- would let this lambda match this parameter type. */
    private static boolean isRawLambdaTargetOnly(LambdaDescriptor lambda, Class<?> type) {
        return ( type == Object.class || type == BshLambda.class )
            && !lambda.fits(type);
    }

    /**
     * Find the best match for signature idealMatch and return the position
     * of the matching signature within the list.
     * This method anticipates receiving the full list of BshMethods of the
     * same name,regardless of the potential arity/validity of each method.
     * Filter the list of methods for only valid candidates
     * before performing the comparison (e.g. method name and
     * number of args match).  Also expand the parameter type list
     * for VarArgs methods.
     *
     * @param idealMatch the signature to look for
     * @param methods the set of candidate BshMethods which differ only in the
     * types of their arguments.
     */
    public static int findMostSpecificBshMethodIndex(Class<?>[] idealMatch,
                                                      List<BshMethod> methods) {
        for (int i=0; i<methods.size(); i++)
            Interpreter.debug("  "+i+":"+methods.get(i).toString()+" "+methods.get(i).getClass().getName());

        /*
         * Filter for non-varArgs method signatures of the same arity
         */
        List<Class<?>[]> candidateSigs = new ArrayList<>();

        // array to remap the index in the new list
        ArrayList<Integer> remap = new ArrayList<>();

        int i=0;
        for( BshMethod m : methods ) {
            Class<?>[] parameterTypes = m.getParameterTypes();
            if (idealMatch.length == parameterTypes.length) {
                remap.add(i);
                candidateSigs.add( parameterTypes );
            }
            i++;
        }
        Class<?>[][] sigs = candidateSigs.toArray(new Class[candidateSigs.size()][]);

        /*
         * Filter for varArgs method signatures of sufficient arity.
         * Expand out the vararg parameters.
         */
        List<Class<?>[]> varargsCandidateSigs = new ArrayList<>();
        ArrayList<Integer> varargsRemap = new ArrayList<>();
        i=0;
        for( BshMethod m : methods ) {
            Class<?>[] parameterTypes = m.getParameterTypes();
            if (m.isVarArgs()
                && idealMatch.length >= parameterTypes.length-1 ) {
                Class<?>[] candidateSig = new Class[idealMatch.length];
                System.arraycopy(parameterTypes, 0, candidateSig, 0,
                                 parameterTypes.length-1);
                Class<?> arrayCompType = parameterTypes[parameterTypes.length-1].getComponentType();
                Arrays.fill(candidateSig, parameterTypes.length-1,
                            idealMatch.length, arrayCompType);
                varargsRemap.add(i);
                varargsCandidateSigs.add( candidateSig );
            }
            i++;
        }
        Class<?>[][] varargsSigs = varargsCandidateSigs.toArray(new Class[varargsCandidateSigs.size()][]);

        LambdaDescriptor[] lambdas = BshLambda.lambdaDescriptors(idealMatch);
        if ( lambdas != null )
            return findMostSpecificForLambdaCall( idealMatch, lambdas, sigs, remap,
                varargsSigs, varargsRemap );

        int match = findMostSpecificFixedThenVarargs( idealMatch, sigs, remap,
            varargsSigs, varargsRemap );
        Interpreter.debug(" remap: "+remap);
        Interpreter.debug(" remap (varargs): "+Arrays.toString(varargsRemap.toArray(new Integer[0])));
        Interpreter.debug(" match: "+match);
        return match;
    }

    /**
     * Find the best match for signature idealMatch and return the method.
     * This method anticipates receiving the full list of methods of
     * the same name, regardless of the potential arity/validity of
     * each method.
     *
     * @param idealMatch the signature to look for
     * @param methods the set of candidate {@link Invocable}s which
     * differ only in the types of their arguments.
     */
    public static Invocable findMostSpecificInvocable(
            Class<?>[] idealMatch, List<Invocable> methods ) {
        Interpreter.debug("find most specific Invocable for: "+
                          Arrays.toString(idealMatch));

        int match = findMostSpecificInvocableIndex( idealMatch, methods );
        return match == -1 ? null : methods.get(match);
    }

    /**
     * Find the best match for signature idealMatch and return the position
     * of the matching signature within the list.
     * This method anticipates receiving the full list of methods of the
     * same name,regardless of the potential arity/validity of each method.
     * Filter the list of methods for only valid candidates
     * before performing the comparison (e.g. method name and
     * number of args match).  Also expand the parameter type list
     * for VarArgs methods.
     *
     * This method currently does not take into account Java 5 covariant
     * return types... which I think will require that we find the most
     * derived return type of otherwise identical best matches.
     *
     * @param idealMatch the signature to look for
     * @param methods the set of candidate method which differ only in the
     * types of their arguments.
     */
    public static int findMostSpecificInvocableIndex(Class<?>[] idealMatch,
                                                      List<Invocable> methods) {
        for (int i=0; i<methods.size(); i++)
            Interpreter.debug("  "+i+"="+methods.get(i).toString());

        /*
         * Filter for non-varArgs method signatures of the same arity
         */
        List<Class<?>[]> candidateSigs = new ArrayList<>();
        // array to remap the index in the new list
        ArrayList<Integer> remap = new ArrayList<>();
        int i=0;
        for( Invocable method : methods ) {
            Class<?>[] parameterTypes = method.getParameterTypes();
            if (idealMatch.length == parameterTypes.length) {
                remap.add(i);
                candidateSigs.add( parameterTypes );
            }
            i++;
        }
        Class<?>[][] sigs = candidateSigs.toArray(new Class[candidateSigs.size()][]);

        /*
         * Filter for varArgs method signatures of sufficient arity
         */
        List<Class<?>[]> varargsCandidateSigs = new ArrayList<>();
        ArrayList<Integer> varargsRemap = new ArrayList<>();
        i=0;
        for( Invocable method : methods ) {
            Class<?>[] parameterTypes = method.getParameterTypes();
            if (method.isVarArgs()
                && idealMatch.length >= parameterTypes.length-1 ) {
                Class<?>[] candidateSig = new Class[idealMatch.length];
                System.arraycopy(parameterTypes, 0, candidateSig, 0,
                                 parameterTypes.length-1);
                Arrays.fill(candidateSig, parameterTypes.length-1,
                            idealMatch.length, method.getVarArgsComponentType());
                varargsRemap.add(i);
                varargsCandidateSigs.add( candidateSig );
            }
            i++;
        }
        Class<?>[][] varargsSigs = varargsCandidateSigs.toArray(new Class[varargsCandidateSigs.size()][]);

        LambdaDescriptor[] lambdas = BshLambda.lambdaDescriptors(idealMatch);
        if ( lambdas != null )
            return findMostSpecificForLambdaCall( idealMatch, lambdas, sigs, remap,
                varargsSigs, varargsRemap );

        int match = findMostSpecificFixedThenVarargs( idealMatch, sigs, remap,
            varargsSigs, varargsRemap );
        Interpreter.debug(" remap="+Arrays.toString(remap.toArray(new Integer[0])));
        Interpreter.debug(" remap (varargs) ="+Arrays.toString(varargsRemap.toArray(new Integer[0])));
        Interpreter.debug(" match="+match);
        return match;
    }

    /** Fixed-arity candidates are matched at rounds 1-2 (JLS 15.12.2 phases
        1-2), then expanded-varargs candidates at rounds 1-2 (phase 3), then
        each again at BSH_ASSIGNABLE -- bsh's own round-four extension, with
        no Java equivalent -- where fixed-shaped candidates keep first
        refusal, preserving ties reachable only through that round. */
    private static int findMostSpecificFixedThenVarargs(Class<?>[] idealMatch,
            Class<?>[][] sigs, List<Integer> remap,
            Class<?>[][] varargsSigs, List<Integer> varargsRemap) {
        int match = findMostSpecificSignature( idealMatch, sigs,
            Types.JAVA_BASE_ASSIGNABLE, Types.JAVA_BOX_TYPES_ASSIGABLE );
        if ( match >= 0 )
            return remap.get(match);

        match = findMostSpecificSignature( idealMatch, varargsSigs,
            Types.JAVA_BASE_ASSIGNABLE, Types.JAVA_BOX_TYPES_ASSIGABLE );
        if ( match >= 0 )
            return varargsRemap.get(match);

        match = findMostSpecificSignature( idealMatch, sigs,
            Types.BSH_ASSIGNABLE, Types.BSH_ASSIGNABLE );
        if ( match >= 0 )
            return remap.get(match);

        match = findMostSpecificSignature( idealMatch, varargsSigs,
            Types.BSH_ASSIGNABLE, Types.BSH_ASSIGNABLE );
        return match < 0 ? -1 : varargsRemap.get(match);
    }

    /**
        Implement JLS 15.11.2
        Return the index of the most specific arguments match or -1 if no
        match is found.
        This method is used by both methods and constructors (which
        unfortunately don't share a common interface for signature info).

     @return the index of the most specific candidate

     */
    /*
     Note: Two methods which are equally specific should not be allowed by
     the Java compiler.  In this case BeanShell keeps the first candidate it
     encounters in the array below and this is the *most recently declared*
     overload, not the first: NameSpace.setMethod inserts each new
     declaration at the front of the per-name method list (#833). We could
     add a test for this case here (I believe) by adding another
     isSignatureAssignable() in the other direction between the target and
     "best" match.  If the assignment works both ways then neither is more
     specific and they are ambiguous.  I'll leave this test out for now
     because I'm not sure how much another test would impact performance.
     Method selection is now cached at a high level, so a few friendly
     extraneous tests shouldn't be a problem.
    */
    static int findMostSpecificSignature(
        Class<?>[] idealMatch, Class<?>[][] candidates ) {
        return findMostSpecificSignature( idealMatch, candidates,
            Types.FIRST_ROUND_ASSIGNABLE, Types.LAST_ROUND_ASSIGNABLE );
    }

    /** As findMostSpecificSignature, over the given rounds only.
     @param firstRound the first assignability round to try
     @param lastRound the last assignability round to try */
    static int findMostSpecificSignature(
        Class<?>[] idealMatch, Class<?>[][] candidates,
        int firstRound, int lastRound ) {
        LambdaDescriptor[] lambdas = BshLambda.lambdaDescriptors(idealMatch);

        for ( int round = firstRound; round <= lastRound; round++ ) {
            if ( lambdas != null ) {
                int match = mostSpecificForLambdas( idealMatch, candidates, lambdas, round );
                if ( match >= 0 )
                    return match;
                continue;
            }
            Class<?>[] bestMatch = null;
            int bestMatchIndex = -1;

            for (int i=0; i < candidates.length; i++) {
                Class<?>[] targetMatch = candidates[i];
                if (null != bestMatch && Types
                        .areSignaturesEqual(targetMatch, bestMatch))
                    // overridden keep first
                    continue;

                // If idealMatch fits targetMatch and this is the first match
                // or targetMatch is more specific than the best match, make it
                // the new best match.
                if ( Types.isSignatureAssignable(
                        idealMatch, targetMatch, round )
                    && ( bestMatch == null
                        || Types.areSignaturesEqual(idealMatch, targetMatch)
                    || ( Types.isSignatureAssignable(targetMatch, bestMatch,
                                Types.JAVA_BASE_ASSIGNABLE)
                       && !Types.areSignaturesEqual(idealMatch, bestMatch)))) {
                    bestMatch = targetMatch;
                    bestMatchIndex = i;
                }
            }
            if ( bestMatch != null )
                return bestMatchIndex;
        }
        return -1;
    }

    // Set-based, so the choice cannot depend on declaration order; see LambdaDescriptor.select.
    private static int mostSpecificForLambdas(Class<?>[] idealMatch, Class<?>[][] candidates,
            LambdaDescriptor[] lambdas, int round) {
        List<Integer> applicable = new ArrayList<>();
        candidates:
        for (int i = 0; i < candidates.length; i++) {
            if (!Types.isSignatureAssignable(idealMatch, candidates[i], round))
                continue;
            for (int earlier : applicable)
                if (Types.areSignaturesEqual(candidates[i], candidates[earlier]))
                    continue candidates; // overridden keep first
            applicable.add(i);
        }
        return applicable.isEmpty() ? -1 : LambdaDescriptor.select(lambdas, candidates, applicable);
    }

    static String accessorName( String prefix, String propName ) {
        char[] ch = propName.toCharArray();
        ch[0] = Character.toUpperCase(ch[0]);
        return prefix + new String(ch);
    }

    public static boolean hasObjectPropertyGetter(
            Class<?> clas, String propName ) {
        if ( Types.isPropertyType(clas) )
            return true;
        return null != BshClassManager.memberCache
                .get(clas).findGetter(propName);
    }

    public static boolean hasObjectPropertySetter(
            Class<?> clas, String propName ) {
        if ( Types.isPropertyType(clas) )
            return true;
        return null != BshClassManager.memberCache
                .get(clas).findSetter(propName);
    }

    @SuppressWarnings("rawtypes")
    public static Object getObjectProperty(Object obj, String propName)
            throws UtilEvalError {
        return getObjectProperty(obj, propName, null);
    }
    @SuppressWarnings("rawtypes")
    static Object getObjectProperty(Object obj, String propName,
            CallArguments.Result result) throws UtilEvalError {
        if (Types.isPropertyTypeEntry(obj)) switch (propName) {
            case "key":
                return nullToPrimitive(((Entry) obj).getKey());
            case "val": case "value":
                return nullToPrimitive(((Entry) obj).getValue());
        }
        return getObjectProperty(obj, (Object) propName, result);
    }
    @SuppressWarnings("rawtypes")
    public static Object getObjectProperty(Object obj, Object propName)
            throws UtilEvalError {
        return getObjectProperty(obj, propName, null);
    }
    @SuppressWarnings("rawtypes")
    static Object getObjectProperty(Object obj, Object propName,
            CallArguments.Result result) throws UtilEvalError {
        if ( Types.isPropertyTypeMap(obj) ) try {
            Map map = (Map) obj;
            if (map.containsKey(propName))
                return nullToPrimitive(map.get(propName));
            return Primitive.VOID;
        } catch ( RuntimeException e ) {
            // the map refused the key, e.g. a TreeMap key that isn't Comparable
            throw new UtilTargetError(e);
        }

        if ( Types.isPropertyTypeEntry(obj) ) {
            Entry entre = (Entry) obj;
            if (propName.equals(entre.getKey()))
                return nullToPrimitive(entre.getValue());
            return Primitive.VOID;
        }

        Class<?> cls = obj.getClass();
        if ( Types.isPropertyTypeEntryList(cls) ) {
            Entry entre = getEntryForKey(propName, (Entry[]) obj);
            if ( null != entre )
                return nullToPrimitive(entre.getValue());
            return Primitive.VOID;
        }

        if ( obj instanceof Class )
            cls = (Class) obj;
        Invocable getter = BshClassManager.memberCache.get(cls)
                .findGetter(propName.toString());
        if ( null == getter || !isReceiver(obj, getter) ) {
            Interpreter.debug("property getter not found");
            return Primitive.VOID;
        }
        if (result != null) result.type = getter.getReturnType();
        try {
            return getter.invoke(obj);
        } catch(InvocationTargetException e) {
            // the getter ran and failed, as a call to it would
            throw new UtilTargetError(
                "Property accessor threw exception", e.getCause());
        }
    }

    /** A class name finds its instance accessors too, which can't run on the
        class object unless they are Class's own, such as getName(). */
    private static boolean isReceiver(Object obj, Invocable accessor) {
        return !(obj instanceof Class) || accessor.isStatic()
            || accessor.getDeclaringClass().isInstance(obj);
    }

    /** A null from a map, entry or list is the script's null. */
    private static Object nullToPrimitive(Object value) {
        return value == null ? Primitive.NULL : value;
    }

    /** Set an entry's value, with the entry's own exception if it refuses,
     * e.g. an immutable entry.
     * @param entry the entry
     * @param value the value to set
     * @return the previous value
     * @throws UtilTargetError the entry's exception */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static Object setEntryValue(Entry entry, Object value)
            throws UtilTargetError {
        try {
            return entry.setValue(Primitive.unwrap(value));
        } catch ( RuntimeException e ) {
            throw new UtilTargetError(e);
        }
    }

    @SuppressWarnings("rawtypes")
    public static Entry getEntryForKey(Object key, Entry[] entries) {
        // a null element has no key
        for ( Entry ntre : entries )
            if ( null != ntre && key.equals(ntre.getKey()) )
                return ntre;
        return null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Object setObjectProperty(
        Object obj, String propName, Object value) throws UtilEvalError {
        if (Types.isPropertyTypeEntry(obj)) switch(propName) {
            case "val": case "value":
                return setEntryValue((Entry) obj, value);
        }
        return setObjectProperty(obj, (Object) propName, value);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Object setObjectProperty(
        Object obj, Object propName, Object value) throws UtilEvalError {
        if ( Types.isPropertyTypeMap(obj) ) try {
            return ((Map) obj).put(propName, Primitive.unwrap(value));
        } catch ( RuntimeException e ) {
            // the map refused the entry, e.g. an unmodifiable map
            throw new UtilTargetError(e);
        }

        if ( Types.isPropertyTypeEntry(obj) ) {
            Entry entre = (Entry) obj;
            if ( propName.equals(entre.getKey()) )
                return setEntryValue(entre, value);
            throw new ReflectError("No such property setter: " + propName
                    + " for type: " + StringUtil.typeString(obj));
        }

        Class<?> cls = obj.getClass();
        if ( Types.isPropertyTypeEntryList(cls) ) {
            Entry entre = getEntryForKey(propName, (Entry[]) obj);
            if ( null != entre )
                return setEntryValue(entre, value);
            throw new ReflectError("No such property setter: " + propName
                    + " for type: " + StringUtil.typeString(obj));
        }

        if ( obj instanceof Class )
            cls = (Class) obj;

        Invocable setter = BshClassManager.memberCache.get(cls)
                .findSetter(propName.toString());
        if ( null == setter || !isReceiver(obj, setter) )
            throw new ReflectError("No such property setter: " + propName
                    + " for type: " + StringUtil.typeString(cls));
        try {
            // a value the setter can't take, such as a lambda that doesn't
            // fit, is an error the script can catch
            return setter.invokeWithArguments(obj,
                new CallArguments(new Object[] { Primitive.unwrap(value) }));
        } catch(InvocationTargetException e) {
            // the setter ran and failed, as a call to it would
            throw new UtilTargetError(
                "Property accessor threw exception", e.getCause());
        }
    }

    /**
        A command may be implemented as a compiled Java class containing one or
        more static invoke() methods of the correct signature.  The invoke()
        methods must accept two additional leading arguments of the interpreter
        and callstack, respectively. e.g. invoke(interpreter, callstack, ... )
        This method adds the arguments and invokes the static method, returning
        the result.
    */
    public static Object invokeCompiledCommand(
        Class<?> commandClass, Object [] args, Interpreter interpreter,
        CallStack callstack, Node callerInfo )
        throws UtilEvalError
    {
        // add interpereter and namespace to args list
        Object[] invokeArgs = new Object[args.length + 2];
        invokeArgs[0] = interpreter;
        invokeArgs[1] = callstack;
        System.arraycopy( args, 0, invokeArgs, 2, args.length );
        BshClassManager bcm = interpreter.getClassManager();
        try {
            return invokeStaticMethod(
                bcm, commandClass, "invoke", invokeArgs, callerInfo );
        } catch ( InvocationTargetException e ) {
            // nothing to pass on, as with too few arguments: a TargetError
            // would unwrap this to a null target, which a try swallows
            if ( e.getCause() instanceof InvocationTargetException
                    && null == e.getCause().getCause() )
                throw new UtilEvalError( e.getCause().getMessage(), e );
            // the command threw, as a method call would
            throw new UtilTargetError(
                "Error in compiled command " + commandClass.getName(),
                e.getCause() );
        } catch ( ReflectError e ) {
            // the caller names the command, give only the reason
            throw new UtilEvalError( e.getMessage(), e );
        }
    }

    static void logInvokeMethod(String msg, Invocable method, List<Object> params) {
        if (Interpreter.DEBUG.get()) {
            logInvokeMethod(msg, method, params.toArray());
        }
    }
    static void logInvokeMethod(String msg, Invocable method, Object[] args) {
        if (Interpreter.DEBUG.get()) {
            Interpreter.debug(msg, method, " with args:");
            for (int i = 0; i < args.length; i++) {
                final Object arg = args[i];
                Interpreter.debug("args[", i, "] = ", arg, " type = ", (arg == null ? "<unknown>" : arg.getClass()));
            }
        }
    }

    private static void checkFoundStaticMethod(
        Invocable method, boolean staticOnly, Class<?> clas )
        throws UtilEvalError
    {
        // We're looking for a static method but found an instance method
        if ( method != null && staticOnly && !method.isStatic() )
            throw new UtilEvalError(
                "Cannot reach instance method: "
                + StringUtil.methodString(
                    method.getName(), method.getParameterTypes() )
                + " from static context: "+ clas.getName() );
    }

    private static ReflectError cantFindConstructor(
        Class<?> clas, Class<?>[] types )
    {
        if ( types.length == 0 )
            return new ReflectError(
                "Can't find default constructor for: "+clas);
        else
            return new ReflectError(
                "Can't find constructor: "
                    + StringUtil.methodString( clas.getName(), types )
                    +" in class: "+ clas.getName() );
    }

    /*
     * Whether class is a bsh script generated type
     */
    public static boolean isGeneratedClass(Class<?> type) {
        return null != type && type != GeneratedClass.class
                && GeneratedClass.class.isAssignableFrom(type)
                && !BshLambda.isWrapperClass(type);
    }

    /**
     * Get the static bsh namespace field from the class.
     * @param className may be the name of clas itself or a superclass of clas.
     */
    public static This getClassStaticThis(Class<?> clas, String className) {
        try {
            // Read the holder directly: getFieldValue's scripted fallback calls back into getThisNS.
            String holder = BSHSTATIC + className;
            return (This) invokeField(resolveExpectedJavaField(clas, holder, true), null, holder);
        } catch (Exception e) {
            throw new InterpreterError("Unable to get class static space: " + e, e);
        }
    }

    /**
     * Get the instance bsh namespace field from the object instance.
     * @return the class instance This object or null if the object has not
     * been initialized.
     */
    public static This getClassInstanceThis(Object instance, Class<?> genClass) {
        try {
            // Resolve on genClass itself: a subclass may declare a holder with the same simple name.
            String holder = BSHTHIS + genClass.getSimpleName();
            Object o = invokeField(resolveExpectedJavaField(genClass, holder, false), instance, holder);
            return (This) Primitive.unwrap(o); // unwrap Primitive.Null to null
        } catch (Exception e) {
            throw new InterpreterError("Generated class: Error getting This " + e, e);
        }
    }

    /*
     * Get This namespace from the class static field BSHSTATIC
     */
    public static NameSpace getThisNS(Class<?> type) {
        if (!isGeneratedClass(type))
            return null;
        try {
            return getClassStaticThis(type, type.getSimpleName()).namespace;
        } catch (Exception e) {
            if (e.getCause() instanceof UtilTargetError) {
                Throwable reason = e.getCause().getCause();
                // report what the class's static initializer threw
                if (reason instanceof ExceptionInInitializerError
                        && null != reason.getCause())
                    reason = reason.getCause();
                throw new InterpreterError(reason.getMessage(), reason);
            }
            return null;
        }
    }

    /*
     * Get This namespace from the instance field BSHTHIS
     */
    public static NameSpace getThisNS(Object object) {
        if (null == object)
            return null;
        Class<?> type = object.getClass();
        if (!isGeneratedClass(type))
            return null;
        try {
            if (object instanceof Proxy)
                return getThisNS(type.getInterfaces()[0]);
            return getClassInstanceThis(object, type).namespace;
        } catch (Exception e) {
            return null;
        }
    }

    /*
     * Get only variable names from the name space.
     * Filter out any bsh internal names.
     */
    public static String[] getVariableNames(NameSpace ns) {
        if (ns == null)
            return new String[0];
        return Stream.of(ns.getVariableNames())
                .filter(name->!name.matches("_?bsh.*"))
                .toArray(String[]::new);
    }

    /*
     * Convenience method helper to get method names from namespace
     */
    public static String[] getMethodNames(NameSpace ns) {
        if (ns == null)
            return new String[0];
        return ns.getMethodNames();
    }

    /*
     * Get method from class static namespace
     */
    public static BshMethod getMethod(Class<?> type, String name, Class<?>[] sig) {
        return getMethod(getThisNS(type), name, sig);
    }

    /*
     * Get method from object instance namespace
     */
    public static BshMethod getMethod(Object object, String name, Class<?>[] sig) {
        return getMethod(getThisNS(object), name, sig);
    }

    /*
     * Get declared method from namespace
     */
    public static BshMethod getMethod(NameSpace ns, String name, Class<?>[] sig) {
        return getMethod(ns, name, sig, true);
    }

    /*
     * Get method from namespace
     */
    public static BshMethod getMethod(NameSpace ns, String name, Class<?>[] sig, boolean declaredOnly) {
        if (null == ns)
            return null;
        try {
            return ns.getMethod(name, sig, declaredOnly);
        } catch (Exception e) {
            return null;
        }
    }

    /*
     * Get method from either class static or object instance namespaces
     */
    public static BshMethod getDeclaredMethod(Class<?> type, String name, Class<?>[] sig) {
        if (!isGeneratedClass(type))
            return null;
        BshMethod meth = getMethod(type, name, sig);
        if (null == meth && !type.isInterface())
            return getMethod(getNewInstance(type), name, sig);
        return meth;
    }

    /*
     * Get all methods from class static namespace
     */
    public static BshMethod[] getMethods(Class<?> type) {
        return getMethods(getThisNS(type));
    }

    /*
     * Get all methods from object instance namespace
     */
    public static BshMethod[] getMethods(Object object) {
        return getMethods(getThisNS(object));
    }

    /*
     * Get all methods from namespace
     */
    public static BshMethod[] getMethods(NameSpace ns) {
        if (ns == null)
            return new BshMethod[0];
        return ns.getMethods();
    }

    /*
     * Get all methods from both class static and object instance namespaces
     */
    public static BshMethod[] getDeclaredMethods(Class<?> type) {
        if (!isGeneratedClass(type))
            return new BshMethod[0];
        if (type.isInterface())
            return getMethods(type);
        return getMethods(getNewInstance(type));
    }

    /*
     * Get variable from class static namespace
     */
    public static Variable getVariable(Class<?> type, String name) {
        return getVariable(getThisNS(type), name);
    }

    /*
     * Get variable from object instance namespace
     */
    public static Variable getVariable(Object object, String name) {
        return getVariable(getThisNS(object), name);
    }

    /*
     * Get variable from namespace
     */
    public static Variable getVariable(NameSpace ns, String name) {
        if (null == ns)
            return null;
        try {
            return ns.getVariableImpl(name, false);
        } catch (Exception e) {
            return null;
        }
    }

    /*
     * Get variable from either class static or object instance namespaces
     */
    public static Variable getDeclaredVariable(Class<?> type, String name) {
        if (!isGeneratedClass(type))
            return null;
        Variable var = getVariable(type, name);
        if (null == var && !type.isInterface())
            return getVariable(getNewInstance(type), name);
        return var;
    }

    /*
     * Get all variables from class static namespace
     */
    public static Variable[] getVariables(Class<?> type) {
        return getVariables(getThisNS(type));
    }

    /*
     * Get all variables from object instance namespace
     */
    public static Variable[] getVariables(Object object) {
        return getVariables(getThisNS(object));
    }

    /*
     * Get all variables from namespace
     */
    public static Variable[] getVariables(NameSpace ns) {
        return getVariables(ns, getVariableNames(ns));
    }

    /*
     * Get named list of variables from namespace
     */
    public static Variable[] getVariables(NameSpace ns, String[] names) {
        if (null == ns || null == names)
            return new Variable[0];
        return Stream.of(names).map(name->getVariable(ns, name))
            .filter(Objects::nonNull).toArray(Variable[]::new);
    }

    /*
     * Get all variables from both class static and object instance namespaces
     */
    public static Variable[] getDeclaredVariables(Class<?> type) {
        if (!isGeneratedClass(type))
            return new Variable[0];
        if (type.isInterface())
            return getVariables(type);
        return getVariables(getNewInstance(type));
    }

    /*
     * Get class modifiers from static variable BSHCLASSMODIFIERS
     */
    public static Modifiers getClassModifiers(Class<?> type) {
        try {
            return (Modifiers)getVariable(type, BSHCLASSMODIFIERS.toString()).getValue();
        } catch (Exception e) {
            return new Modifiers(type.isInterface() ? Modifiers.INTERFACE : Modifiers.CLASS);
        }
    }

    /** Stands in for a class that cannot be constructed, so a failure is
     * remembered rather than retried through reflection every time. */
    private static final Object UNCONSTRUCTABLE = new Object();

    /** Held strongly: dropping a value would reconstruct, re-running a
     * scripted class's instance initializer. An entry therefore pins its own
     * key class until the cache is cleared. */
    private static final Map<Class<?>,Object> instanceCache = new WeakHashMap<>();

    /*
     * Class new instance or null, wrap exception handling and
     * instance cache.
     */
    public static Object getNewInstance(Class<?> type) {
        synchronized (instanceCache) {
            Object cached = instanceCache.get(type);
            if (UNCONSTRUCTABLE == cached)
                return null;
            if (null != cached)
                return cached;
        }
        Object instance;
        try {
            instance = type.getConstructor().newInstance();
        } catch ( IllegalArgumentException | ReflectiveOperationException | SecurityException e) {
            instance = null;
        }
        synchronized (instanceCache) {
            // callers of getDeclared* must all see the same instance's
            // namespace, so a racing caller's instance wins over this one
            Object cached = instanceCache.get(type);
            if (null != cached && UNCONSTRUCTABLE != cached)
                return cached;
            if (null == instance) {
                if (null == cached)
                    instanceCache.put(type, UNCONSTRUCTABLE);
                return null;
            }
            // a construction that worked replaces a racing caller's failure
            instanceCache.put(type, instance);
        }
        return instance;
    }

    /** Clear the shared instance cache under its monitor. */
    static void clearInstanceCache() {
        synchronized (instanceCache) {
            instanceCache.clear();
        }
    }

    static boolean isPrivate(Member member) {
        return Modifier.isPrivate(member.getModifiers());
    }

    static boolean isPrivate(Class<?> clazz) {
        return Modifier.isPrivate(clazz.getModifiers());
    }

    static boolean isPublic(Member member) {
        return Modifier.isPublic(member.getModifiers());
    }

    static boolean isPublic(Class<?> clazz) {
        return Modifier.isPublic(clazz.getModifiers());
    }

    public static boolean isStatic(Member member) {
        return Modifier.isStatic(member.getModifiers());
    }

    public static boolean isStatic(Class<?> clazz) {
        return Modifier.isStatic(clazz.getModifiers());
    }

    public static boolean hasModifier(String name, int modifiers) {
        return Modifier.toString(modifiers).contains(name);
    }

    public static boolean isPackageScope(Class<?> clazz) {
        return DEFAULT_PACKAGE.matcher(clazz.getName()).matches();
    }

    public static boolean isPackageAccessible(Class<?> clazz) {
        return haveAccessibility()
                || !PACKAGE_ACCESS.matcher(clazz.getName()).matches();
    }

    /** Manually create enum values array without using enum.values().
     * @param enm enum class to query
     * @return array of enum values */
    @SuppressWarnings("unchecked")
    static <T> T[] getEnumConstants(Class<T> enm) {
        return Stream.of(enm.getFields())
                .filter(Field::isEnumConstant)
                .map(f -> {
            try {
                return f.get(null);
            } catch (Exception e) {
                return null;
            }
        })
        .filter(Objects::nonNull)
        .toArray(len -> (T[]) Array.newInstance(enm, len));
    }

    /** Find the type of an object. */
    public static Class<?> getType(Object arg) {
        return Types.getType(arg);
    }

}
