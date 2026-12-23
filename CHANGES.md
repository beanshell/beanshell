# BeanShell changelog


## 3.0.1 (in progress)

A try-with-resources statement now works as in Java. An exception while creating a resource, such as the `FileNotFoundException` from `try (r = new FileReader(path))`, goes to the statement's own `catch` and `finally`, and the resources already created are closed. Resources close in reverse order. An exception from `close()` after the block completes, or returns, is thrown, and further `close()` exceptions are suppressed on it. Resource variables are visible only inside the statement. Before, a resource that failed to open skipped the statement's `catch` and `finally` and left the earlier resources open, resources closed in declaration order, a `close()` exception was lost unless the block threw, the variables stayed defined after the statement, and a method that ran the same statement recursively closed the wrong resources. The `The resource type … does not implement java.lang.AutoCloseable` error is now also seen by the statement's own `catch`.

Writing into a map, list or `Map.Entry` that refuses the write now gives the collection's own exception, which a script can catch, as calling `put`, `set` or `setValue` does. This covers an unmodifiable map or list (`m["a"] = 1`, `m.a = 2`, `l[0] = 2`, `m["a"]++`), an immutable entry (`e.value = 2`, `e["k"] = 2`), a `TreeMap` key that isn't `Comparable` (`m[new Object()] = 2`, also when reading), and a list that rejects the element's type. Before, they ended the script with `unknown error` or `Assignment: null`. On a `Map.Entry[]`, assigning to a key that no entry has (`es["zz"] = 2`, `es.zz = 2`) now gives `No such property: zz`, as for a single entry, instead of `unknown error` or `internal Error: LHS type`; `es["k"] += 1` and `e["k"] += 1` on an existing key work; and a `null` element is skipped instead of ending the script.

A recursion that never ends now throws a `StackOverflowError` that a script can catch, and `finally` blocks run, as in Java. Uncaught, it and an `OutOfMemoryError` are reported at the statement that caused them, and `Interpreter.eval` throws a `TargetError` with the error as its target. Before, the error escaped the interpreter, even inside a `try`, and ended the host thread with a raw `java.lang.StackOverflowError`. A `catch` clause whose type can't be resolved, such as `catch (NoSuchType e)`, is also an error every time now; before, it caught every exception from the second time it ran.

Using `null` as an array, list, map or object now throws a `NullPointerException` that a script can catch, as in Java. This covers indexing null (`a[0]`, `a[0] = 1`, `m["k"]`), assigning a field of null (`p.x = 1`, `p.x += 1`, `o.a.b = 5`, `pts[0].x = 1`), a property of null (`p{"x"}`), a `null` array or list index (`a[n]` with `Integer n = null`), `throw null` and `synchronized (null)`. Before, most of these ended the script with an error no `catch` or `finally` could handle, such as `Not an array or List type`, `No such property: x` or `LHS evaluation: Null Pointer …`; a `null` index or `throw null` gave an `EvalException` with a misleading message, and `synchronized (null)` ran the block without locking anything. Reading a field of null or calling a method on it already threw a `NullPointerException`.

A lambda that doesn't fit where it's used now gives an `EvalException` that a script can catch, with the reason, such as `Cannot convert a 1-parameter lambda to java.lang.Runnable, whose single abstract method declares 0 parameter(s)`. This covers declarations, assignments and casts (`Runnable r = x -> x`, `r = x -> x`, `a.r = x -> x`, `(Runnable)(a -> a)`), and arguments to a Java method, a scripted class's method or constructor, an imported object's method or a property setter (`Optional.of(1).ifPresent(() -> 1)`, `new A(x -> x)`, `t.uncaughtExceptionHandler = x -> x`). Before, a declaration or assignment ended the script with an error no `catch` or `finally` could handle, and an argument reached the script as BeanShell's internal `bsh.UtilEvalError`, wrapped in a `TargetError`.

An operator applied to an operand it can't handle now throws an `EvalException` that a script can catch, and `finally` blocks run. This covers binary and unary operators and compound assignment, such as `null + 1`, `undefinedVar + 1`, `"a" - 1`, `true + 1`, `-"a"`, `1 << 1.5` and `s -= 1` on a `String`, and a `switch` label of the wrong type. Before, they ended the script with an `EvalError` that `catch` couldn't see, even `catch (Throwable e)`, as in BeanShell 2.x. The messages are unchanged. Operators that don't apply to a type, such as `true < false`, `1 && 2`, `1.5 & 2.5`, `!1` and `~1.5`, now say `bad operand types for binary operator "<"` or `bad operand type for unary operator "!"`, where they were reported as `internal Error` at the enclosing statement. A unary operator on a `null` number or `Character` wrapper, or `!` on a `null` `Boolean`, such as `Integer x = null; -x` or `x++`, now throws a `NullPointerException`, as in Java and as `x + 1` does; any other `null` gives an `EvalException`. `1 / 0` is still an `ArithmeticException` (#932).

## 3.0.0

A class whose method or constructor signature names a type that can't be found, such as `class C { NoSuchType m() { ... } }`, or a Java class whose signature names a class missing from the classpath, now fails where it's first used with a `NoClassDefFoundError` that a script can catch, and `eval()` callers get an `EvalError`. Before, the error ended the interpreter, skipping `catch` and `finally` blocks. Once the missing class is declared, the next use works (#926).

A property getter or setter that throws now hands the script its own exception, as calling it as a method does, so `try { b.name; } catch (IllegalStateException e)` catches it. This covers Java getters and setters (`b.name`, `b{"name"}`, `Boom.name`, `b.name = 1`), scripted getters and setters (`getName()` then `name`), and a bean initializer such as `Thread t = {priority=100}`. Before, a getter that threw gave `void`, so a comparison was silently `false`; a setter that threw was reported as `No such property`; and a scripted accessor's error couldn't be caught. Java code that calls `Reflect.getObjectProperty` or `Reflect.setObjectProperty` must now handle a `UtilEvalError` (#921).

`obj{"name"}` for a property that doesn't exist is now a `No such property: name` error that a script can catch. Before, it gave `null`, and in earlier 3.0 releases it ended the script with `java.lang.Error: HERE!`, `unknown error` or `internal Error`. A missing map key gives `void`, the same as `m.name`; a key whose value is `null` gives `null` (#922).

A `switch` on `null` now follows Java 21: it runs the `case null` label if there is one, and otherwise throws a `NullPointerException` that a script can catch. Before, it ended the script with `unknown error`, or, for an enum or when `default` came first, silently ran `default`; a script that relied on `default` catching `null` needs a `case null` label. `case null` also no longer crashes a `switch` on a value that isn't `null`. A compound assignment such as `x += 1` to a `null` variable now gives the error that `x + 1` gives, a `NullPointerException` for a number or `Character` wrapper type, or a `Boolean` with `&=`, `|=` or `^=`, and an `EvalException` otherwise, where it also ended the script with `unknown error`. A `switch` on an undefined value or a compound assignment to one throws an `EvalException` (#924).

A variable declared `Map.Entry`, and a cast to `Map.Entry`, now hold a single entry. `Map.Entry e = {"k"=1}` gave an `Entry[]`, so `e.getKey()` failed with "method not found"; it now gives that entry. Several entries, three or more keys and values, or an empty initializer, such as `Map.Entry e = {"a"=1, "b"=2}`, `(Entry) {"k", 1, "l", 2}` or `Entry e = {}`, now throw a `ClassCastException` where they silently gave an `Entry[]`. An untyped `new Entry {...}` and an `Entry[]` declaration still give an array. Where an argument is converted with the same rules, a one-entry array now gives its entry instead of a `ClassCastException`, as in a scripted constructor taking a `Map.Entry`, an element of an `Entry[]` initializer, or, on Java 9 or later, `Map.ofEntries(new Entry {"a"=1}, new Entry {"b"=2})`.

An array initializer element that can't be cast, such as `int[] a = {"x"}`, throws a `ClassCastException` again, as in BeanShell 2.x, so `catch (ClassCastException e)` catches it. Earlier 3.0 releases gave an `EvalException` with the message `Error in array initializer: ...`; a script that matched that message now gets the cast message itself, such as `Cannot cast String with value "x" to int`. A number that doesn't fit, such as `byte[] a = {300}`, gives the same `ClassCastException` as `byte b = 300`.

An exception or error inside an array index or array length expression, such as `a[boom()]`, `new int[boom()]` or `a[nosuch()]`, is now reported as itself. Before, it was reported as `Array index does not evaluate to an integer.`, which hid the real error. A value that isn't a number, such as `a["x"]`, still gives that message.

A compiled command (a Java class with a static `invoke(Interpreter, CallStack, ...)` method) that throws now hands the script its own exception, as a method call does. Before, it was reported as `Error in compiled command`, an error that a script couldn't catch. Uncaught, it's reported as `Error in compiled command <class name>` with the command's exception as the cause. Messages for a compiled command called with the wrong arguments no longer repeat `Error invoking compiled command` or contain a doubled `: :`.

A Java class's static initializer now runs when the class is first used, as in Java: when an instance is created, a static method is called, or a static field is read or written. It used to run as soon as a script named the class, even in a declaration such as `Boom b = null;`, `x instanceof Boom` or `Boom.class`. An initializer that throws now gives an `ExceptionInInitializerError` a script can catch, and later uses give a `NoClassDefFoundError`, as in Java. Before, the error escaped every `catch`, ended the script, and reached Java callers of `eval` as a raw `java.lang.Error` rather than an `EvalError`, or a `ScriptException` through JSR-223. A script that named a class only to run its initializer, for example to register something, must now use the class, or call `Class.forName("…")`. Unlike Java, which copies a constant such as `Boom.K` into the code that uses it, reading a constant still initializes the class (#928).

## 3.0.0 RC3

Fixed reading a `null` list element, map value or `Map.Entry` value with the list and map syntax (`l[0]`, `m["a"]`, `m.a`, `e.value`) giving a broken value. Comparing it with `null` or assigning it to an untyped variable ended the script with `unknown error` or `internal Error`, and passing it to a scripted method stopped the interpreter with `java.lang.Error: HERE!`. It reads as `null` now. In BeanShell 2.x `e.value == null` was `true`. Assigning to an entry's value, `e.value = 5`, also left a `bsh.Primitive` in the entry for Java code to find; it now stores the plain value. Java code that calls `Reflect.getObjectProperty` or `BshArray.getIndex` directly gets `Primitive.NULL` for such a value, not a Java `null` (#930).

Fixed calling a scripted method from Java with a `null` argument, through `This.invokeMethod(name, args)`, `NameSpace.invokeMethod` or the JSR-223 `invokeFunction` and `invokeMethod`, throwing `java.lang.Error: HERE!`. The method receives the `null` again, as in BeanShell 2.x (#925).

Fixed `instanceof` on an undefined value, such as `undefinedVar instanceof Object`, a missing variable of a scripted object or a method that returns nothing, ending the script with `unknown error` and a Java `NullPointerException` that no `catch` could see. It gives `false` again, as in BeanShell 2.x. `void instanceof bsh.Primitive` is still `true` (#920).

A field, property or enum constant that doesn't exist on a Java class, Java object or scripted class is an error again, as in Java and BeanShell 2.x. Earlier 3.0 releases gave `void`, so a misspelled name in a comparison went unnoticed: `TimeUnit.SECONDS == TimeUnit.FOO` and `arr.lenght == 3` were `false`, and `list.emtpy != true` was `true`. A missing map key, a missing variable of a scripted object such as `object()` or `this`, and an undefined variable still give `void`, so `m.key == void` and `x == void` work as before. Reading a field of a method's null result, such as `getNull().x`, now throws a `NullPointerException`, as reading it from a null variable does, where it gave `void` (#918).

After `import static C.*;`, a variable can have the same name as one of `C`'s instance fields, as in Java, where a static import brings in only static members. Before, `import static java.awt.GridBagConstraints.*; int anchor = NORTH;` failed with "Can't reach instance field: anchor from static context", an error no `catch` could see, and such a variable couldn't be declared, assigned or read in the scope that held the import (#929).

Fixed assigning to a final Java field, such as `Integer.MAX_VALUE = 1;`, reporting only `can't access field: java.lang.reflect.InvocationTargetException`. The error now names the reason, `IllegalAccessException: static final field has no write access`, as BeanShell 2.x did. Trying again after the field had been read gave a `NullPointerException` as the reason; it now gives the same error each time (#927).

An internal error that a `null` argument reaches a scripted method now ends the script with an evaluation error that names the method and the argument and asks for a bug report. Before, it was a bare `java.lang.Error: HERE!` that stopped the interpreter with a stack trace. The paths that reach it are bugs to be fixed on their own (#922, #925, #930, #931).

Fixed `print()` failing when its argument is a class name used as a value, such as `print(Integer)`, with `Cannot reach instance method: getClass() from static context`, or `t = Map.Entry; print(t)`. It now prints `Class Identifier: java.lang.Integer :bsh.ClassIdentifier`, the same as the interactive `show()` output. BeanShell 2.x printed `Class Identifier: java.lang.Integer`, without the type that 3.0 adds (#923).

Fixed a `byte` or `short` argument picking a Java method's `char` overload, so `byte b = 65; System.out.println(b);` printed `A` instead of 65, and a negative `byte` threw. It now picks the `int` overload, as Java and BeanShell 2.x do, so `Character.toUpperCase(b)` returns an `int`. A `byte` or `short` value is now passed to a `char` parameter only where an `int` value would be, so calls such as `"aaa".replace(b, c)` or a scripted method `g(char c)` called as `g(b)` no longer find the method; cast with `(char) b` (#916).

## 3.0.0 RC2

A lambda whose interface method returns an `int` now fails when its body produces a fractional number, so a `Comparator` written as `(a, b) -> a - b` throws when it compares doubles like 3.5 and 1.0; a whole value such as 2.0 is still accepted. Cast the result where a script relied on it being cut down: `(a, b) -> (int) (a - b)` (#911).

Assigning a number that doesn't fit its target type is now an error. Any numeric type, including `BigInteger` and `BigDecimal`, can still be assigned to any other when the value fits, but an out-of-range value no longer wraps around (`int i = 65601; byte b = i;` gave 65), a fraction is no longer dropped (`int x = 3.7;` gave 3), and NaN or infinity is rejected for every type except `float` and `double` (`int i = Double.NaN;` gave 0). A whole value such as `int x = 3.0;` is still accepted. Array indexes and sizes follow the same rule, so `a[1.7]` and `new int[2.5]` are errors where they used to mean 1 and 2. So do method and constructor arguments: `b.m(1.5)` for a method `m(int)` gave 1, where BeanShell 2.x found no such method. An explicit cast still truncates and wraps as Java does, and so does each element of an array cast: `(int) 3.7` is 3, `(byte) 300` is 44 and `(int[]) new double[] {1.5, 2.5}` is `{1, 2}`. BeanShell 2.x also truncated and wrapped all of these in a declaration, so `byte b = 300;` gave 44 and `int x = 3.7;` gave 3; add an explicit cast where a script relies on that (#911).

A `byte` widened to `int` keeps its sign again, as in Java and BeanShell 2.x: `byte b = -1; int i = b;` gives -1, and `Math.abs((byte) -1)` is 1. Earlier 3.0 releases read it as unsigned (255), but only when the target was `int` or `Integer`; use `b & 0xff` for the unsigned value. A `byte` still accepts 128 to 255, stored as the byte with the same bits, so `byte b = 0xff;` is -1 and `byte[] magic = {0xCA, 0xFE};` needs no casts (#911).

Compound assignment operators such as `+=` and `<<=` now narrow their result to the variable's type, as Java's implicit cast does: `byte c = 100; c += 200;` gives 44 and `int i = 2000000000; i += 2000000000;` gives -294967296, where both failed with an error no `catch` could see. `int i = 5; i += 2.5;` still gives 7. `++` and `--` follow the same rule. BeanShell 2.x rejected every compound assignment that needed narrowing, such as `i += 2.5` and `c += 1` (#911).

A failed assignment conversion now throws a `ClassCastException` that a script can catch, whether it is a declaration, a reassignment, an array element, a field, a method or constructor argument, or a method's return value. Before, only a declaration of the wrong type, such as `int i = "x";`, could be caught: a number that didn't fit, such as `byte b = 300;`, a failed reassignment, such as `i = "x";`, and a failed field store ended the script. Storing a number that doesn't fit into a numeric array, such as `bytes[0] = 300`, also throws `ClassCastException` now, instead of `ArrayStoreException`. In BeanShell 2.x a failed reassignment or return value couldn't be caught either (#911).


## 3.0.0 RC1

Fixed a lambda, anonymous class or scripted object (a method that returns `this`) created inside a loop seeing the last iteration's value instead of its own, for the for-each variable and for variables declared in the loop body. For example, `for (String s : new String[]{"a", "b", "c"}) list.add(new Callable() { public Object call() { return s; } });` gave objects that all returned `"c"`. Each iteration now gets its own scope, as in Java (#848).

Classes generated for anonymous subclasses (`new SomeClass() { ... }`) are now released once their instances are unreachable. Previously every evaluation kept its class, class loader and bytecode for the lifetime of the interpreter (#904). As a result, BeanShell's class manager no longer resolves the generated name of an anonymous class (such as `global$anon5`) back to the class. Generated names come from an evaluation counter and were never stable across runs or interpreters.

Values no longer convert silently between unrelated types, which restores the behaviour of Java and BeanShell 2.x. In 3.0 beta 1, any value could be used as a boolean ("truthiness"), strings were parsed as numbers, booleans counted as 1 and 0, and null became 0 or false for a primitive. So `(Boolean) "false"` was `true`, `if (0.5)` skipped its branch, `Math.sqrt("4")` returned 2.0 and `f(null)` passed 0 to `f(int)`. All of these are errors again: in conditions, casts, typed variables, method arguments, return values, fields and array indexes. That includes `int i = null;`, `(int) null` and unboxing a null `Integer`. An untyped array literal containing a null, such as `{1, 2, null}`, is now an `Integer[]` that keeps the null, where it used to be an `int[]` holding 0. Collection literals like `new List {1, null}` and casts to wrapper arrays like `(Integer[]) new Object[] {null}` keep their nulls too, and a wrapper field such as `Integer x;` in a scripted class starts out null rather than 0. The `&&` and `||` operators also require boolean operands again. As in earlier versions, an operand skipped by short-circuiting is never evaluated, so its type isn't checked: `false && "x"` is `false`, where Java would reject it at compile time. Widening between numbers, including to `BigInteger` and `BigDecimal`, works as before. The `?:` operator still treats empty strings, zero and null as false. String, array and list repeat (`"ab" * 3`) now needs an integer count (#759).

Fixed an exception whose cause chain loops back on itself, such as `a.initCause(b); b.initCause(a)`, making the error's `getMessage()` run out of memory. The loop is now shown as `[CIRCULAR REFERENCE: ...]`, the way Java's `printStackTrace()` does (#908).

`EvalError`/`TargetError`'s `getMessage()` text has changed: the old colon-delimited format (`Sourced file: X : TargetError : at Line: N : in file: X : ...`) is gone, and a `TargetError`'s default message is now `Uncaught Exception` instead of `TargetError`. The new format shows the failing statement's own location, the full script call chain ("Called from method/top level..."), a `Caused by:` line for every level of the cause chain (not just the first), the real cause's own Java stack trace where it's native code, and, when a catch/finally block throws a new exception wrapping one it caught, where that original exception was actually thrown ("Originally thrown..."). None of this changes the structured accessors (`getErrorLineNumber()`, `getErrorSourceFile()`, `getErrorText()`, `getCause()`, etc.) -- only code that parses `getMessage()`'s text directly needs updating. (#895)

Fixed a `NoClassDefFoundError` aborting a script on a case-insensitive file system, such as Windows, when a variable's name differs only in case from an imported class, like `topology` next to `Topology`. The name now resolves as the variable (#903).

A scripted method once again looks up the variables it doesn't declare where the method was declared, as in Java and BeanShell 2.x. In 3.0 beta 1 a method called from a block, loop body, lambda or child namespace looked in the caller's scope first, so a caller's local such as `count` could change what the method read or wrote, and a child namespace could shadow a host's `final` variable. One consequence, as in BeanShell 2.x: a method declared with `eval` inside a block no longer sees that block's local variables (#906).

Fixed calling an interface default method the script doesn't define, such as `Comparator.reversed()` or `Function.andThen()`, on a scripted object cast to the interface or an anonymous `new Comparator() { ... }`. It failed with a "Method ... not found" error instead of running the default; default methods of scripted interfaces called this way failed the same way.

The Maven groupId is now `io.github.beanshell` (was `org.beanshell`), so update your dependency to `io.github.beanshell:bsh`. The OSGi bundle symbolic name stays `org.beanshell.bsh` (#769).


## 3.0.0 beta 1

Work has resumed on the long-dormant 3.0 development line (`main`; the JAR targets Java 8 and is tested on Java 8 through 25) after a multi-year gap. Changes in this first beta:

Fixed reading a constant or any other field through a scripted interface overflowing the stack when the object isn't a scripted class, such as a scripted object cast to the interface, an anonymous `new Foo() { ... }`, or a Java class implementing it. For a Java class even calling its methods overflowed (#830).

Fixed a scripted interface's default method failing when it calls a method of the instance it runs on or uses `this`, and a scripted class instance failing to be assigned, cast or passed as a scripted interface it implements, as in `Foo f = new Impl();` (#832).

Fixed a script being able to disguise its own class as BeanShell's internal lambda-wrapper machinery by implementing the public `bsh.BshLambda.Wrapper` marker interface directly, which let a `final` scripted class be subclassed anyway and let a scripted interface's default method dodge the check that rejects it as an unsafe lambda-conversion target. The check now looks at which class loader actually defined the class, which a script can't fake (#850).

Fixed `SecurityGuard.canImplements` and `canExtends` not being checked for an anonymous class or interface body, a cast of a scripted object to an interface, `This.getInterface()`, or passing a scripted object where a Java method expects an interface — only a named `class X implements Y {}` and a lambda conversion were checked before. Casting a scripted object to `Runnable` or `Serializable` still can't be guarded, since `bsh.This` implements both directly (#835).

Documented BeanShell's threading contract in the README: one `Interpreter` per thread is supported; sharing one across threads, or sharing a scripted method or class between threads, is not (#881).

Fixed a scripted class's `static synchronized` method always throwing instead of running; it now locks on the class, matching how a real Java static synchronized method behaves (#879).

Fixed another deadlock in the same family as #829: calling a Java static method or constructor for the first time from a scripted class's static initializer could permanently block against another thread already running that same static initializer, when both needed the same cached method or constructor lookup (#877).

Fixed two problems sharing one cause: defining a scripted class permanently pinned its interpreter in memory even after every real reference to it was dropped, and two threads defining same-named scripted classes at the same time could corrupt each other's class loading, surfacing as spurious duplicate-class errors or a class that couldn't be found right after it was declared (#827).

Fixed a deadlock between two threads sharing an interpreter: one thread reading a scripted class's static field for the first time could permanently block against another thread already running that class's static initializer (#829).

Threads sharing one interpreter no longer corrupt its methods when they first use the same scripted command at the same time; a command is now loaded once, under a lock, and its top-level statements run while that lock is held. Evaluating scripts from several threads on one interpreter is still not thread-safe in general (#867, #881).

Fixed memory growing with every redefinition of a scripted class that has dependents and with every rejected class declaration: the internal state kept for classes that were never used is now released (#868). A `Class` object held from before a redefinition can no longer be used for the first time afterwards; existing instances and the current class are unaffected.

Redefining a scripted class now also regenerates classes that extend or implement one of another class's static nested types, such as `class Leaf extends Outer.Inner` (#697).

A scripted class that fails the final-method or strict abstract-method check is no longer left defined: a rejected redefinition keeps the previous class, and a rejected first definition is not declared. A method that only overloads a final superclass method is no longer rejected, and strict mode reports an unresolvable type in a method signature on first use rather than at the declaration.

Fixed concurrent `eval` calls on one interpreter interfering with each other, which caused spurious parse errors, `NullPointerException`s or wrong results.

A scripted class that extends or implements a type that isn't declared yet is now held pending, with a note on the error stream, and generated once the type is declared, in the package it was declared in, instead of failing for good. A misspelled supertype now shows up as a pending class rather than an error at its declaration (#696).

Redefining a scripted class or interface now regenerates the classes declared from it, so subclasses and implementors pick up the new definition. Enums are not regenerated, and redefining a superclass resets its subclasses' static state (#697).

Fixed expressions like `x < y > y;` and `x << b > b;` being misparsed as declarations (#838).

Fixed an untyped parameter in a scripted override of an abstract method throwing `AbstractMethodError` (#812).

Fixed an applicable varargs overload losing to an inapplicable fixed-arity one (#849).

Fixed a lambda body containing a ternary expression being treated as a constant when only one branch was (#845).

Fixed a scripted method called from inside a block, `if`/`for`/`while`/`try` body or lambda running in the caller's namespace and overwriting the caller's variables (#841).

Fixed `-9223372036854775808L` and the `int`/`short` minimum literals failing to parse (#842).

Fixed an explicit narrowing cast of an out-of-range value, such as `(short) -2147483648L`, throwing instead of truncating as Java does (#844).

Fixed a `try` statement with resources but no `catch` or `finally` failing to parse (#836).

Fixed `ParseException` losing its message for errors such as `private public int x = 1;`, and `getErrorLineNumber()` throwing `NullPointerException` (#839).

Fixed `do ; while (cond);` throwing `ArrayIndexOutOfBoundsException` (#837).

Added lambda expressions: `x -> ...`, `(a, b) -> ...` and `(Type a) -> ...`, usable as a functional-interface value without a cast; method references are not supported (#675). Lambdas capture variables by reference. Exceptions the target method allows propagate normally, and any other checked exception surfaces as `bsh.RuntimeEvalError`. Sealed interfaces and scripted interfaces with a scripted default method can't be targets, a lambda converted to a `Serializable` interface throws when deserialized, and `x -> {1,2,3}` needs parentheses around the body.

Fixed an out-of-bounds array or `List` index store, including `arr[i] += x` and `arr[i]++`, escaping as an `EvalError` that no `catch` could see; it now throws the ordinary `ArrayIndexOutOfBoundsException` or `IndexOutOfBoundsException` (#824).

The parser is now generated by JavaCC 8.1.0 instead of ParserGeneratorCC, so building from source needs JDK 8 or newer again. A lexical error is `bsh.TokenMgrError` again, and the `bsh.ParseException` constructor takes two additional arguments.

`Name.countParts`, `Name.isCompound`, `Name.prefix` and `Name.suffix` no longer throw `ArrayIndexOutOfBoundsException` for a name made only of dots.

Fixed caches shared by every interpreter in the JVM being updated without synchronization, which could hang a lookup or return the wrong state.

Fixed an anonymous subclass of a Java class with a multi-parameter constructor failing with `Typed variable: null was previously declared with type: int`.

Fixed an anonymous subclass of a class with a varargs constructor failing to match a constructor.

The `exec()` command now runs through `ProcessBuilder`: it prints the process's standard error as well as its standard output (#273), waits for it to exit before returning the status, and has a `String[]` form for arguments containing spaces (#683).

Annotations on class, method, field and parameter declarations (parsed and discarded), C-style array brackets on a method declarator (`int f()[] { ... }`) and a parenthesized class literal (`(String[].class)`) now parse (#814).

Fixed a field declared with the type of its own class, such as `class Node { Node next; }`, being dropped (#813).

A directory added to the class path now also contributes the archives it holds, so `addClassPath("file:/path/lib/")` picks up the JARs in `lib/` as `java -cp 'lib/*'` does (#646).

Fixed a class name that failed to resolve staying unresolved after `addClassPath()` added the archive containing it (#811).

Removed the built-in HTTP server (`server()`, `bsh.util.Httpd`, `bsh.util.Sessiond`), the `bsh.servlet` package and the remote console applets, none of which were authenticated (#496).

The result of a void method call may now be assigned to an untyped or `Object` variable, such as `x = voidMethod();`, instead of throwing (#775).

`bsh.SimpleNode` is now a public class, so embedding applications can name and cast to it (#730).

Fixed an inner class extending its own enclosing class, such as `class A { class B extends A {} }`, resolving to the wrong or no superclass (#698).

Added `Interpreter.setOutputFile(String)` to send an interpreter's own output and error streams to a file without touching `System.out` or `System.err` (#516).

Fixed debug mode enabled on one `Interpreter` staying enabled for later interpreters on the same pooled thread (#785).

The binary JAR now carries the ASM BSD-3-Clause license notice, and the bundled ASM library is updated to 9.10.1, which fixes scripted classes with many overloaded constructors failing with `Can't find default constructor` (#788).

Fixed intermittent wrong-variable lookups in nested blocks and loops, and restored weak and soft key behavior in the class-member and block-namespace caches (#659).

Passing a bare `null` to a Java varargs method or constructor now passes a null array, as compiled Java does, and a bare `null` argument matches array-typed overloads generally. This also holds for assignment expressions used as call arguments, bean property getters, ternary expressions and anonymous-class construction (#778).

Fixed a parse error when a method-call argument wrapped in extra parentheses contained an anonymous class declaring a method with a class return type (#423).

Scripts evaluated from deep call stacks no longer slow down in proportion to the stack depth (#551).

Fixed a scripted class whose subclass has the same simple name as its superclass, such as `a.b.A extends a.A`, throwing `NullPointerException` on an inherited method call (#383).

`JConsole.addHistory(String)` adds a line to the Swing console's command history (#405).

Pressing Enter after pasting a large block of code into the Swing console no longer freezes it (#585).

Tab completion in the Swing console no longer corrupts the command line when several completions are shown (#292).

Calling an overloaded method of a scripted class or enum with a variable declared as a reference type but holding `null` now selects the overload for the declared type, as compiled Java does (#150).

Fixed three defects in the `desktop()` command: a `NullPointerException` from an unregistered taskbar button, the context menu opening on any mouse press, and closing the desktop window ending the whole JVM (#416).

An error that escapes a `try` block is now reported at the line where it occurred instead of at the `try` statement (#726).

Fixed BeanShell calling a property accessor instead of a real method of the same name, such as `level(...)` running `setLevel(...)` (#780).

Float arithmetic now follows Java's numeric promotion: `+`, `-`, `*`, `/` and `%` on `float` operands return `Float` instead of widening to `double` (#767).

Fixed long string literals, identifiers or comments corrupting the parser's input buffer, causing `ArrayIndexOutOfBoundsException`, parse errors or wrong token contents (#734, #743).

Fixed numeric reference casts such as `(Number) Double.valueOf(1)` throwing `ClassCastException` (#725).

Fixed overload resolution matching array-typed parameters against scalar arguments in some declaration orders, a regression from BeanShell 2.0b5 (#731).

Unary operators (`++`, `--`, unary `+`/`-`, `~`) now accept boxed numeric and character wrapper types instead of throwing `EvalError` (#762).

Fixed BeanShell failing to start, or reporting the wrong version, when another JAR on the classpath also provided a root-level `version.properties` (#736, #783).


## 2.1.1

Fix src/bsh/util/AWTConsole.java breakage with newer Java versions

## 2.1.0

This release formalizes the merge of 2.0b6 with suitable backports from
the development (HEAD) version of BeanShell (3). Also included are
are some ALv2 contributions to the BeanShell2 fork that had not been
folded into BeanShell but are still applicable to this version. For
backwards compatibility purposes, the 2.x branch of BeanShell still
supports a minimum Java version of 1.6.

## 2.0 beta 6

### Security fix

This release fixes a remote code execution vulnerability that was identified in BeanShell by [Alvaro Muñoz](https://twitter.com/pwntester) and [Christian Schneider](https://twitter.com/cschneider4711). The BeanShell team would like to thank them for their help and contributions to this fix!

An application that includes BeanShell on the classpath may be vulnerable if another part of the application uses [Java serialization](https://docs.oracle.com/javase/tutorial/jndi/objects/serial.html) or [XStream](http://x-stream.github.io/) to deserialize data from an untrusted source.

A vulnerable application could be exploited for remote code execution, including executing arbitrary shell commands.

This update fixes the vulnerability in BeanShell, but it is worth noting that applications doing such deserialization might still be insecure through other libraries. It is recommended that application developers take further measures such as using a restricted class loader when deserializing. See notes on [Java serialization security](http://www.oracle.com/technetwork/java/seccodeguide-139067.html#8),  [XStream security](http://x-stream.github.io/security.html) and [How to secure deserialization from untrusted input without using encryption or sealing](http://www.ibm.com/developerworks/library/se-lookahead/).

A [CVE number](http://cve.mitre.org/cve/) will be requested.


## 2.0 beta 5

### Persistent Scriptable Classes! (Experimental Feature)

Using the system property `-DsaveClasses=<savedir>` you can instruct
BeanShell to write out persistent class files for class definitions found
in the script.  In this mode BeanShell will not execute code, but will
generate and store a class files for each class definition it finds.
These classes are the same as the ordinary runtime generated delegate
classes used internally by BeanShell but additionally have static
initializer code that allows them to bootstrap an instance of the BeanShell
interpreter to execute their scripted body if the class is used from
an external application.

Currently we are using a simple convention whereby a class `Foo.class`
expects to find its associated scripted class definition in a file
`Foo.bsh` in the same location as the class file.  Each stored class
must have a corresponding script definition.  The scripts itself may
contain any amount of BeanShell code beyond the class definition
and may refer to other scripted classes or saved classes.  However each
saved class will currently initialize its own interpreter instance.

So, for example, to create a class for the following scripted class
definition:

```java
    class Foo {
        Foo() { print("I'm being constructed!"); }
    }
```

you could place the script into a file `Foo.bsh` in the current directory
and execute:

```sh
    java -DsaveClasses=. bsh.Interpreter Foo.bsh
```

This will create the class `Foo.class`.  The Foo class may be used like any
ordinary Java class and invoked from ordinary Java code.  Upon being
loaded it will automatically create a BeanShell interpreter instance
to load and execute its corresponding `Foo.bsh` script file.  The script
is expected to correspond to the structure of the class: to initialize
static instance members and implement all static and instance methods
required by the class.  Beyond that, the script is free to change and
include additional script body outside the scripted class definition.

For example, we might later change the `Foo.bsh` script to the following:

```java
    welcomeMessage = "Hello World!";

    class Foo {
        Foo() { print( "I'm being constructed: "+ welcomeMessage ); }
    }
```

Here's another example showing loose code in the script:

```java
    //  Begin script Foo.bsh

    class Foo {
        public static void main( String [] args ) { }
    }

    message = "Hey";
    message += " you!";
    num = 2 * 2;
    message += " The answer is: "+num;

    // end script Foo.bsh
```

now we have a script that can be launched like any other Java class
via `java Foo`.  The loose script body is run upon class initialization.
Moving that text into the class body would cause it to be run on class
construction (instance creation... along with any constructor).


### Added JSR223 javax.script adapter engine implementation in a new bsh.engine package

This implementation of the spec supports pluggable ScriptContext.  Please
see the [TestBshScriptEngine.java](src/test/java/bsh/TestBshScriptEngine.java) file (and the spec) for a starting point
on how to use this.

BeanShell maintains all of its info on variables (type, modifiers,
etc.) and all of its internal state for a given ScriptContext via a
BeanShell NameSpace embedded in the context.  This  allows us to be
completely pluggable with respect to the spec, but still keep the full
interpreter state between evaluations.

### Added a new class, ExternalNameSpace to the distribution

This is a BeanShell namespace that knows how to externalize its variables
to a standard Map.  This class is, of necessity, dependent on JDK1.2+,
however there is no dependency in the core on this class, so you can
exclude it in the usual way.

- Fixed static import syntax.  It's now the same as Java 5:
    ```java
    import static Foo.*;
    ```
    (previously was `static import` ... )

### Static blocks in scripted classes are now working.

Added test case.


## 2.0 beta 4

- Source compiles under JDK 1.5

- Better defined classloading precedence:
    * in-script evaluated class (scripted class)
    * in-script added / modified classpath
    * optionally, external classloader
    * optionally, thread context classloader
    * plain `Class.forName()`
    * source class (.java file in classpath)

- Method selection code has been rewritten to move towards Java 5 rules.
This should correct a number of problems where inaccessible methods are
selected and also correct security problems in applets and other secure
environments.  Method selection should no longer call `getDeclaredMethods()`
unless accessibility is explicitly activated.  The same is true for
constructors and fields.

- Updated applet demos (http://beanshell.org/demo).  JConsole and desktop
now run in untrusted environment, with limitations.  Applets cannot
create classloaders, so BeanShell cannot script classes in the unsigned
environment.  These demos are very rough and need some work.

- The `show()` command now works in both interactive and non-interactive
modes.  This means that for experimentation, instead of doing things like:
  ```java
  print( myObject instanceof Blah );
  print( myObject.getFoo() );
  print( myObject.somethingElse() );
  ```
  .. now you can simply do:
  ```java
  show();
  myObject instanceof Blah;
  myObject.getFoo();
  myObject.somethingElse();
  ```
  This can be combined with the trace property `-Dtrace=true` (currently a
  static, interpreter wide flag) to display line by line execution and
  results.

- The `bsh.show` variable is gone and has been replaced with a property
on the interpreter.

- Fixed bug in `super.method()` resolution inside nested blocks.

- Added workaround for `load()` command to use the BshClassManager for
    deserializing classes.

- Fixed some cases where SecurityException could not be caught by scripts
  and handled.


## Changes in 2.0 beta 3

* String literals are now interned, as per JSL ch3 10.5.

## Changes in 2.0 beta 2

Added code to address the class redefinition problem.  BeanShell will now
use the bsh classloader to allow the classes to be reloaded as necessary.

Note: this only affects users who are utilizing the new BeanShell 2.0+
features to script classes and interfaces using the standard Java
class/interface syntax.  There is no problem with scripting interfaces
using bsh objects or the anonymous inner class style syntax that has always
been supported.


## Changes in 2.0 beta 1

With release 2.0 BeanShell supports the full Java syntax.
You can now script Java classes that serve as real Java types.
Scripted classes may extend ordinary Java classes, abstract classes, and
implement interfaces as usual.  Constructors and methods invoked on the
scripted classes are delegated to the BeanShell interpreter.  This
means that within scripted classes you may use the full power of
BeanShell scripting including commands, loose types, and other BeanShell
Java extensions such as method closures if you wish.

BeanShell will now attempt to load classes from ".java" source files in
the classpath if the compiled class is not found.

Current Limitations:

- In order to run a class file's main method with arguments from the
  command line the class containing your main method must be the last
  item in the file.  e.g. a .java file with the public class appearing
  last.

- Static final fields (constants) in interfaces are currently broken.

- Non-static inner classes are currently implemented in a non-standard
  way (using mix-ins) so mixing interpreted classes with their
  pre-compiled inner classes will not work properly in all cases.

- Inner classes are not properly "imported" in some cases. e.g. Class A
  contains one or more inner classes.  Class B extends class A and
  attempt to refer to those inner classes by their unqualified names.

- Static blocks in the class body are not yet implemented.

- If you have a source class at the wrong place in the classpath you
  may get a non-fatal error when bsh attempts to load the class again.


- JDK 1.5 style static class imports.
You can import the static methods and fields of a java Class into a
BeanShell namespace. e.g.

   ```java
   static import java.lang.Math.*;
   sqrt(4.0);
   ```

- Instance object imports (mix-ins) with the `importObject()` command.
You can import the methods and fields of a Java object instance into
a BeanShell namespace.  e.g.

  ```java
  Map map = new HashMap();
  importObject( map );
  put("foo", "bar");
  print( get("foo") ); // "bar"
  ```


## Changes in 1.3 beta 2

- Added reserved Java keywords.  Added: `strictfp`, `implements`,
  `extends`, `package`, and the new Java 1.5 keyword `enum`.  `strictfp`
  is now accepted as a modifier and ignored.  The rest are not supported
  (yet).

- Properties style auto-allocation of variables.
  ```java
  // foo is initially undefined
  foo.bar.gee = 42;
  print( foo.bar.gee ); // 42
  print( foo.bar ); //'this' reference (XThis) to Bsh object: auto: bar
  print( foo ); //'this' reference (XThis) to Bsh object: auto: foo
  ```

  When assigning to a compound name, undefined components being resolved
  relative to a scripted object (bsh `this` type reference) will be
  auto-allocated as scripted objects.

  This means that you can use BeanShell scripts just like properties
  files for initialization parameters.

- BeanShell `this` type references can now implement more than one
  interface.  Use `getInterface( Class[] )`.

- BshMethod `getReturnType()` now returns `Void.TYPE` for voids, rather than
  the (incorrect) wrapper value `Primitive.VOID`.

## Changes in 1.3 beta 1

- Class management Changes - class management is now on a per-Interpreter
    (per-global namespace) basis.  Multiple interpreter instances do not
    any longer by default share classpath or cached class information.
    (This will help in application server deployments).
    Added the method: Interpreter `getClassManager()`
    %% some minor incompatible changes in [NameSpace.java](src/main/java/bsh/NameSpace.java) api.
    The NameSpace constructor now requires a BshClassManager instance.

- Fixed bug where using `reloadClasses()` with no arguments (to reload
    the entire classpath) did not work properly when user classpath
    included components with relative paths.

- Scripts executed with the `run()` command (as opposed to `eval()` or
    `source()`) now have their own class manager and therefore classpath.
    Any namespace the is disconnected from its parent ( `pruned()` ) now
    creates a new class manager.  In the case of the `run()` command we
    inherit the old classpath explicitly.  This behavior **may evolve**
    to cover all cases of a namespace with no class manager or parent.
    **Note:** the test suite runs a bit slower now because each test is
    `run()` and starts with a clean class cache.  Note that creating
    variants on the `run()` behavior (e.g. the old behavior) is trivial...
    See `run.bsh`.

- The `bsh.system` object which is shared across Interpreter instances
    has been renamed `bsh.shared`.  For backwards compatibility it is
    still referenced as `bsh.system` as well.

- Implemented some experimental caching of class method resolution for
    performance.  When a method (overloaded or single) is resolved
    for a set of arguments, that method is cached based on the class,
    argument types, and method name.  In the test case of a loop simply
    calling a Java method on an object or class this results in about a
    40% speedup.

- Consolidated bsh scripted method dispatching code into [This.java](src/main/java/bsh/This.java).

- All scripted objects now implement the standard object protocol of
    `toString()`, `hashcode()` and `equals()`.  Scripted object behavior is now
    more consistent.
    %% One minor incompatible change: the `invoke()` meta-method no longer
    intercepts `toString()`, `hashcode()` or `equals()`.  If you wish to
    override these you must script them directly in the object.

- All normal error messages should now include line numbers and invocation
    text.  Removed the no context constructors for EvalError and
    TargetError.  Added checked parallel exceptions UtilEvalError and
    UtilTargetError for use in other areas.  Use UtilEvalError
    toEvalError( node, callstack ) to rethrow these as necessary.

- Added script stack trace to error messages (e.g. method a() called
    method b(), etc.).  EvalError and TargeError now require callstack.
    Added `getScriptStackTrace()` method to EvalError API.  `toString()`
    prints the script stack trace by default.

- Errors indicating bad return control or return type from method now
    point to the exactly location of the return.

- Removed deprecated get/setVariable methods...  optimized for common case
    in 1.2 branch so there should be no performance penalty for using
    set over setVariable.

- Remote client can now utilize bsh:// URLs to talk to embedded bsh server.

- Added "bsh" target to build.xml for running a script from the current
    build.  e.g. `ant -Dfile=foo.bsh bsh`

- Stopped squelching NoClassDefFound errors... This was the source of
much frustration where BeanShell would indicate that a class was not found
when it was really a dependent class that was missing.  We now catch
NoClassDefFoundError and add a message specifying which class was being
loaded when the missing class was encountered.

- Added catch block in `bshdoc.bsh` script to report the file it was
    processing when an error occurs.

- Fixed bug allowing `try { }` without `catch` or `finally`.

- Enhanced bsh shell script launcher to add a default bsh JAR if none
    is in the classpath (as determined by a simplistic name test).  Works
    on Cygwin and Unix.

- added `sourceRelative()` command, which sources the file relative to the
  caller's directory, not the working directory. (See the bshdoc for
  more explanation).

- Upgraded to JavaCC 3.0 available from:
  http://www.experimentalstuff.com/Technologies/JavaCC/index.html
  (Let's see, how many places have owned JavaCC now?  Sun Test, then
  Metamata, then WebGain, then Sun "experimental stuff"?  Sun has
  promised to open source this... I hope they follow through).
  Modified build.xml to use the new package name (no package) and to assume
  that the jar is in the classpath for now.

- Refactored and removed the ugly "LHS" part of the grammar.  This removed
  two ASTs which essentially duplicated the "straight" part of the grammar.
  There is still a bsh.LHS class (used as a wrapper for the target of an
  assignment expression) but it is now created based on context rather than
  via a special part of the grammar.  Perhaps no one but the author will
  care about this but this always bugged me.  This also fixes some corner
  cases in assignments that were broken (tests `fields1.bsh` `fields2.bsh`).

- Switched to BSF 2.3 package name by default.  BSF was donated from
  IBM to Jakarta and changed its package name with 2.3.  If you want to use
  an older release just grab the bsh-bsf-1.2x.jar and drop it in your
  classpath ahead of your bsh 1.3 dist.

- Enhanced array creation to support undefined array dimensions as in Java.
  e.g. `int [][][] foo = new int [3][][];`

- Enhanced array creation to support auto-casting in array initializers,
  e.g.  even though a primitive number is an int by default, the following
  work (as in Java):
  ```java
  long [] la = { 1, 2 };  float [] fa = { 1, 2 }; byte [] ba = { 1, 2 };
  ```
- Fixed import caching bugs.

- Fixed problems with the method resolution caching: added hashcode to
  [Primitive.java](src/main/java/bsh/Primitive.java), fixed null argument issue, separated caches into object
  and static, removed side-effect from resolveJavaMethod in Reflect.  Did
  some initial profiling.  Overall I'm seeing about a 50% speedup in code
  that does primarily method dispatching.

- Improved BshServlet - EvalErrors (and ParseExceptions) no longer spew the
  whole script again in the error message.  Inline evals now report the
  "file" name as an abbreviated portion of the script.  Errors in the
  servlet results show the offending line highlighted (html) red with four
  lines of context and line numbers.  Tweaked the template html just a bit.

- Removed deprecated overloaded `NameSpace.getImportedClasses()`

- Moved `Name.ClassIdentifier` to `bsh.ClassIdentifier` top level class.
  `ClassIdentifier` allows scripted methods to accept plain class names as
  arguments.  e.g.  `javap( java.lang.String )`;

- Enhanced error message for undefined argument to method - now prints the
  argument text instead of the method parameter name and position.

- Clarified the scoping of closures and blocks and fixed related bugs.
  This should now work as expected.  A `this` reference always refers to
  the nearest enclosing method or the root scope.  This is true even when
  the expression returning or assigning the `this` reference is inside one
  or more nested Java blocks. e.g.
    ```java
    myMethod() {
        if ( true ) { /* inside block */ } else { /* */ }
        { /* gratuitous block */ }
    }
    ```

  Returning or assigning `this` from inside `myMethod()` or inside any of
  the blocks all use the same `this` reference (myMethod).  You may
  refer to local, typed variables declared in the block `this.varname` as
  expected, but they are not visible outside of the block (as in Java).
  See `tests/this.bsh`.

  Methods defined inside a block are now set in the parent block, as
  is consistent now with everything else blocks do.

- Enhanced error message on missing or incorrect constructor.

- Switch statements should now work with all types.  Previously numeric
  switch statements only worked on the type int.  Now any numeric type or
  wrapper will serve as the switch value and auto-boxing/unboxing occur as
  elsewhere in BeanShell.  Switch statements also work with object types -
  e.g. you can switch on Strings, Dates, or any objects that test properly
  with `equals()`.  The only comparison that is not allowed is primitive to
  arbitrary (non wrapper) object type.  e.g. compare 2 to a "two".  This
  will cause a primitive / object mismatch error.

- Did some minor refactoring and cleanup in [Reflect.java](src/main/java/bsh/Reflect.java).

- Added enhanced for loop as per JDK 1.5.  (Belated thanks to Daniel Leuck
  for submitting his "each" statement long, long ago.)
  So you can now do things like:
    ```java
    List foo = getSomeList();

    for ( untypedElement : foo )
        print( untypedElement );

    for ( Object typedElement: foo )
        print( typedElement );

    int [] array = new int [] { 1, 2, 3 };

    for( i : array )
        print(i);

    for( char c : "a string" )
        print( c );
    ```
  Supported iterable types include all the obvious things.  See the new
  BshIterator API addition below for specifics.

- Added BshIterator interface and bsh CollectionManager.  BeanShell now
  supports a unified API for iteration over composite types including:

   JDK 1.1+ (no collections): Enumeration, arrays, Vector, String,
   StringBuffer
   JDK 1.2+ (w/collections): Collections, Iterator

  This was added to support the enhanced for loop above, but can also be
  used in BeanShell commands that wish to loop over composite objects to
  display them.  Usage e.g.:
    ```java
    cm = CollectionManager.getCollectionManager();
    if ( cm.isBshIterable( myObject ) )
    {
        BshIterator iterator = cm.getBshIterator( myObject );
        while ( iterator.hasNext() )
            i = iterator.next();
    }
    ```
  If this proves to be useful we could add additional syntactic magic
  later such as making all composite types implement the magic interface
  BshIterable, etc.

- Maps can now be used with the hashtable style accessor syntax.  e.g.
    ```java
    Map map = new HashMap();
    map{"foo"} = "bar":
    ```
  This is another feature of the new CollectionManager (1.1 compatibility
  is preserved).

- Fixed void initializer bug whereby a void value in an initializer was
  allowed.

- Refactored variable management a bit - all variables (both typed and
  untyped) are now wrapped in the wrapper `NameSpace.Variable`.  We could put
  a listener API on there if we wanted to "watch" variables.

- Implemented BeanShell 1.3 scoping changes and preserved backwards
  compatibility with the `-Doldscoping=true` switch.

- Variable assignments now search up the parent chain for the variable
  definition rather than defaulting to local scope.  Variable assignments
  will therefore find the nearest enclosing variable definition - as one
  would expect in Java.  Prior to BeanShell 1.3 this was only true when
  "strict Java" mode was enabled.

  So, for example, the following idiomatic things now work as expected:
    ```java
    incrementX() { x=x+1; }
    x=1;
    incrementX();
    assert( x == 2 ); // true!

    setFlag() { flag=true; }
    setFlag();
    assert( flag == true ); // true!
    ```
 - A typed variable declaration will define the variable as usual in Java.
  An untyped variable assignment - for which there is no definition in any
  enclosing scope - will end up as a global variable assignment. e.g.
    ```java
    int x = 1; // parent scope

    foo()
    {
        // foo scope
        x = 2; // x assigned in parent scope

        int y = 1;
        y = 2; // y assigned in foo scope

        z = 99; // z has no enclosing scope, assigned global
    }
    ```
 - An untyped variable can be made local in scope by assigning it with
  the qualifier `this` (as usual) or by using the new keyword `var` to
  explicitly declare it as an untyped variable.
    ```java
    foo()
    {
        // secret1 and secret2 are local to foo()
        this.secret1 = 42;
        var secret2 = 42;
    }
    ```
 - The qualifier `super` may be used, as in Java, to begin the search for a
  variable definition in the parent scope.
    ```java
    int y = 1; // parent scope
    foo()
    {
        int y = 2;
        super.y = 3; // y assigned in parent scope
    }
    ```
 - Object closures (scripted objects created by returning `this` from a
   method) may be assigned variables as usual:
    ```java
    foo() { return this; }
    foo=foo();
    foo.a=1;
    print( foo.a ); // 1
    print( a ); // ERROR 'a' undefined here
    ```
 - The old scoping rules have been preserved and can be switched on by
  setting the system property `oldscoping` to `true`.
  See `newscoping.bsh` in the test suite for more examples.
  Note: There is exactly *one* line of code in [NameSpace.java](src/main/java/bsh/NameSpace.java) that looks
  at the `Interpreter.LOCALSCOPING` flag to determine what to do.
  Everything else happens naturally.  So there should be no fear that we
  are accumulating legacy baggage.  On the contrary, BeanShell refactoring
  is making it more powerful and simpler.

  - Fixed bug in evaluation of operator-assignments with postfix in the
    RHS.  (Java behavior seems strange to me.) e.g.
    ```java
    i=1; i+=i++; // should be 2 apparently
    i=1; i+=i++ + i++; // should be 4 apparently
    ```
  - BeanShell now supports modifiers (e.g. public, private, static, etc.)
    on methods and typed variable declarations.  Basic sanity checks are
    done at parse time (e.g. you can't apply volatile to a method, mix
    public/private, etc.)  "final" is implemented for typed variables but
    other modifiers are currently ignored.

  - The "synchronized" modifier is now implemented for methods and
    synchronized blocks.  Synchronized blocks work as in Java.
    Synchronized methods lock their parent namespace's This reference, so
    for purposes of serialization (executing exclusively one one at a time)
    they work as in Java.
    ```java
    // The following synchronize on the same lock
    synchronized ( this ) { }     // block
    synchronized int foo () { }   // method foo
    synchronized int bar () { }   // method bar
    int gee() {
        synchronized( super ) { }  // inside gee()
    }
    ```
  - The "throws" clause on methods is now supported.  Throws clause names
    are validated to insure that they are known class types, however they
    are not enforced beyond that.

  - Field style object property access now supports `isFoo()` style getters
    for boolean properties. e.g.
    ```java
    Float flot = new Float(0f);
    print( flot.infinite ); // float.isInifinite()
    ```
  - Improved error message on attempting to access private/protected
    members without setAccessibility(true).  Error now shows non-public
    method and suggests turning on accessibility.

  - User defined command prompt in interactive mode.  The user may set the
    value for the prompt string using the variable `bsh.prompt` or by
    defining the scripted method (or command) `getBshPrompt()`.
    If the command or method `getBshPrompt()` is defined it will be called to
    get a string to display as the user prompt.  For example, one could
    define the following method to place the current working directory into
    their command prompt:
    ```java
    getBshPrompt() { return bsh.cwd + " % "; }
    ```
   The default `getBshPrompt()` command returns the value of the variable
   `bsh.prompt` if it is defined or the string "bsh % " if not.  If the
   `getBshPrompt()` method does not exist, throws an exception, or does not
   return a String, a default prompt of "bsh % " will be used.

  - Fixed JConsole backspace through prompt bug.

  - User Command Path - You may now import BeanShell scripted or compiled
    commands from any package path using the `importCommands()` method.
    You may use either "/" path or "." package notation.  e.g.
    ```java
    // equivalent
    importCommands("/bsh/commands")
    importCommands("bsh.commands")
    importCommands("/mypackage/commands")
    ```
 -  When searching for a command each path will be checked for first, a file
   named `'command'.bsh` and second a class file named `'command'.class`.

  - You may add to the BeanShell classpath using the `addClassPath()` or
   `setClassPath()` commands and then import them as usual.
    ```java
    addClassPath("mycommands.jar");
    importCommands("/mypackage/commands");
    ```
  - If a relative path style specifier is used then it is made into an
   absolute path by prepending "/".  Later imports take precedence over
   earlier ones.

  - Imported commands are scoped just like imported classes.

  - See news about the `invoke()` meta-method for information about how you
   could implement your own, arbitrary command loading.

  - The `getResource()` command now utilizes the BeanShell classpath. i.e.
    you can get resources from paths added with `addClassPath()`, etc.

  - The BshClassManager now contains the methods `getResource()` and
    `getResourceAsStream()`.

  - The `invoke()` meta-method is now allowed directly in scope, e.g.
    ```java
    invoke( String methodName, Object [] arguments ) { ... }

    // invoke() will be called to handle noSuchMethod()
    noSuchMethod("foo");
    ```
    Previously `invoke()` was only allowed when called through a `this` type
    reference, e.g. a scripted interface.

 - One could use this capability to implement arbitrary command loading
   capabilities.  You would simply have to handle wrapping/ unwrapping
   of primitive value argument and return types with `bsh.Primitive`.

  - Fixed bug in `bsh.util.Httpd` causing class format errors
  - Changed BshServlet redirect to a relative path rather than absolute URL


## Changes in 1.2b8

- Some Strict Java mode bugs fixed. %(Incompatible API Change)
    Strict Java mode now functions on a per-interpreter basis.  The
    static strictJava variable is gone (it was always labeled as
    experimental) and is replaced by the instance method Interpreter
    `setStrictJava()`.  Interpreter `set()` methods now work (untyped
    assignments using Interpreter `set()` is allowed and existing untyped
    variables can be assigned in scripts in either mode).
    +Added a test case.
    Most bsh commands still fail in strict Java mode for simple reasons.
    These will be cleaned up in a future release.

- Added check for return of value from void method.  Fixed a couple of
    places where we made this mistake.

- Added `dirname()` command

- Added "test" target to build file (runs `tests/RunAllTests.bsh`).  Modified
    `RunAllTests.bsh` to `cd()` to the directory containing the `RunAllTests.bsh`
    script before executing the tests.

- Certain return type errors now point to specific locations, rather
    than the method declaration.

- Fixed Interpreter `setErr()` bug

- Exceptions thrown from proxy interfaces are now unwrapped.
    If your script throws an exception (or causes one to be thrown) that is
    declared in the throws clause of your interface method then it will
    be thrown from the method as one would expect.


<h2>Changes in 1.2b7 </h2>
<pre>
    - Fixed bug where Interpreter was not closing Reader streams after
    sourcing files.
    - Updated JConsole to work with Java 1.4.1 (changed getText.length() calls
    to getDocument().getLength()).
</pre>

<h2>Changes in 1.2b6 </h2>
<pre>
    - Made bsh.Parser public and added a main() method allowing users to
    call the parser on files for simple validity checking.
    - Made a small addition to grammar to provide an option to retain
    formal (JavaDoc style) comments in the parse tree.
    - Fixed accessibility bug in finding fields
    - Fixed minor bugs in bsh.servlet.BshServlet
    - Fixed scoping on catch blocks such that untyped variables
    in the catch parameter do not leak out of the block. They now act as they
    would with a declared type in Java (local).
    - Fixed some thread safety bugs with try/catch blocks.
    - Fixed Interpreter serialization issue - reset streams
    - Fixed bug in accessibility affecting access to package
        hidden superclasses
    - Added bshdoc.bsh script and bshdoc.xsl stylesheet to the scripts dir.
    These can be used to support JavaDoc style documentation of bsh files
    and commands.
    - Exposed bsh.BshMethod and added a public invoke() method.
    - Added getMethod() method to namespace to enumerate methods
</pre>

<h2>Changes in 1.2b5 </h2>
<pre>
    - Fixed bug in using loosely typed vars as indexes to arrays.
</pre>

<h2>Changes in 1.2b43 </h2>
<pre>
    - Modified Interpreter so that it is serializable.  It is now possible
    to serialize the entire bsh instance.  The load() and save() commands
    however recognize when you are trying to save a bsh object (bsh.This)
    type and detach it from the parent namespace, so that saving a bsh object
    in this way doesn't drag along the whole interpreter  See This.bind()
    and This.unbind().
</pre>

<h2>Changes in 1.2b42 </h2>
<pre>
    - Fixed bug affecting scoping in blocks.  This was breaking the test
    harness in a way that caused it not to be caught before!
    - Added a special test for the test harness to catch this sort of thing
    in the future.
    - Fixed problem with classloading causing bsh extensions not to be found
    in some environments.
</pre>

<h2>Changes in 1.2b3 and 1.2b4 </h2>
<pre>
    - The class manager now uses the Thread "context classloader" to factory
    classes when available.  This allows bsh to be installed in the
    jre/lib/ext directory (previously user classes wouldn't be seen).  Yeah!
    This may also allow bsh to see user classpath in application servers
    like WebLogic, which include it in the core classpath.
    - added the clear() command to clear variables and methods from a namespace.
    - added setOut() and setErr() methods to Interpreter.
    - added new bsh.servlet package to the main distribution
    - added bsh.Remote launcher
</pre>

<h2>Changes in 1.2b2 and 1.2b3 </h2>

    - Fixed nasty bug in grammar, added test cases to expression.bsh
    Note: this bug was preventing the latest version of bsh from being used
    with WebLogic 6.1 (which uses bsh internally and was failing).
    - Handled the "single line comment with no terminating linefeed" issue.
    - Added getInterface() method to Interpreter.
    - Fixed issue with identity semantics for this in cast case, e.g.:
        ((ActionListener)this == (ActionListener)this) is now true.
    - cat() command will now print files, URLs, streams, and readers
    - Exceptions in native (compiled) user classes will now print with
        both the BeanShell script trace and native Java stack trace.
        Exceptions generated directly from scripts continue to show only the
        script trace (as that is all that is meaningful).
    - ParseException is now a subtype of EvalError... previously these were
        caught and the contents were moved to an EvalError.  This means that
        now the ParseEx implements the contract as far as getErrorLineNumber(),
        getErrorText(), and getErrorSourceFile()
    - In interactive mode, the last uncaught exception is now available in
        the variable $_e (like the $_ last result).
    - Improved the way that imported class names are cached in namespaces,
        reducing the number of caches created and improving performance.
    - Improved javap() command slightly
    - Modified This references so that you can invoke the methods: getClass()
        and invokeMethod() on them.


<h2>Changes in 1.2b1</h2>
<pre>
    - Added support for accessibility - Using a dynamically loaded extension
    (ReflectManager) bsh will use the accessibility API to allow access to
    private/protected fields, methods and non-public classes.
    - added the setAccessible() command to turn this behavior on/off
    (it is *off* by default in this release...  we may change that later.)
    - added the bsh.reflect package and ReflectManager to support the above.
    - Added support for IBM's Bean Scripting Framework (BSF).
    - Added a new jar with the BSF adapter class bsh.util.BeanShellBSFEngine.
    This is also included in the full dist (it's small).
</pre>

<h2>Changes in 1.1alpha19</h2>
<pre>
    - Added a somewhat experimental "strict java" mode.  When activated with
    setStrictJava(true) BeanShell will:
        1) require typed variable declarations, method arguments and
            return types
        2) modify the scoping of variables to look for the variable declaration
            first in the parent namespace, as in a java method inside a java
            class.  e.g. if you can write a method called incrementFoo() that
            will do the correct thing without referring to super.foo.

    -Added another form of the run() command that accepts an argument to be
        passed to the child context.
</pre>

<h2>Changes in 1.1alpha18</h2>
<pre>
    - Fixed a bug affecting static field access.
    - Added a static setClassLoader() method to Interpreter and BshClassManager.
        This allows an external classloader to be specified.
</pre>

<h2>Changes in 1.1alpha17</h2>
<pre>
    - Added simple mechanism to allow scripted commands/methods to accept
      class identifiers as arguments. e.g.:
        foo( java.lang.String );
      see Name.identifierToClass();
    - added which() command - shows class source
    - modified class browser to show class source when class is selected
    - Changed the type of the (very recently added) this.callstack reference
        from an array to the actual internal CallStack type.  You can use
        toArray() to get it as an array or get(depth).
    - added unset() method to interpreter.  Fixed bug in set(name, null);
</pre>

<h2>Changes in 1.1alpha16</h2>
<pre>
    Improved error reporting on errors during method invocation.
</pre>

<h2>Changes in 1.1alpha15</h2>
<pre>
    - Fixed server mode and re-added demo applets
</pre>

<h2>Changes in 1.1alpha14</h2>
<pre>
    - Important addition - nodes now remember the source file from which
    they were parsed...  This means that debug messages are much more useful
    now, especially with errors thrown from multiple files.
    - Re-worked classpath mapping user feedback mechanism (will support a GUI
    now).
    - Fixed general block scoping bugs.  Things should act like Java now.
    typed vars declared within blocks does not leak out.  e.g. { int i=2; }
    - Added getSourceFileInfo() command to return the name of the file or
    source from which the current interpreter is reading.
    (uses this.interpreter.getSourceFileInfo())
    - Added a parent ref to the interpreter for future use by the child
    eval interpreters.
    - Added new form of source() command that takes a URL.
    - Tentatively added new feature to get the text of a method invocation
    from within the method body...  may be useful along with this.caller.
    See namespace.getInovcationText() namespace.getInvocationLine().
</pre>
<h2>Changes in 1.1alpha13</h2>
<pre>
    - Removed core bsh package dependencies on 1.2.  bsh will now compile and
        run under 1.2  with some features limited.
    - Moved some console related functionality out of the core and into
        bsh.util.  There is a new bsh.util.GUIConsoleInterface.  NameCompletion
        is now in bsh.util and has been replaced with a more primitive
        supporting interface bsh.NameSource in the core.
</pre>
<h2>Changes in 1.1alpha13</h2>
<pre>
    - Moved all Name object construction into NameSpace.  This will support
    Name resolvers caching information in the future. e.g. bsh could
    know that a variable is final and optimize the resolution.  Or a long
    chain of names (java.lang.Integer.MAX_INTEGER) could be optimized.
    - .class on array types now working. e.g.  "int [][].class"
    - Fixed bugs in grammar which disallowed certain simple expressions
    unless they were parenthesized.
    - Fixed related case relating to expressions with assignment to a
    throw-away method invocation.
</pre>


<h2>Changes in 1.1alpha12</h2>
<pre>
    - Added "trace" option.
        java -Dtrace=true bsh.Interpreter or trace() command.
        turns on printing of each line before it is executed.  Note that
        this currently prints only top level lines as they are parsed and
        executed by the interpreter.  Trace skips over method executions
        (including bsh commands) etc.  We may enhance this in the future.
    - Fixed bugs in primitive handling:
        primitives smaller than int are now properly assigned in declarations:
            e.g.: byte b = 5;
        primitives are internally promoted to the correct type on assignment
        to a typed variable,
            e.g.:  long l = (byte)5;  // l is a long value internally
    - Cleanup in cast operation: re-factored the cast code into two types
        of cast operations.
    - Tightened up re-declaration of typed variables...  You can only redeclare
        a typed var with the same type, else you can an error.  Previously
        there was odd behavior where you could redeclare with an assignable
        type.
    - Fixed bugs in casting
    - Fixed the remaining known bugs in array initializers.  They should now
    work precisely as they do in Java.  See the test case for examples.
</pre>
<h2>Changes in 1.1alpha11</h2>
<pre>
    - Improved error reporting.  There should no longer be any errors that
        report "unknown location".  At minimum, any error should report the
        source file and line number.  Normally errors should report the text
        of the offending construct.
    - Cleanup in array handling
        - fixed bugs with null initializers, loose types, promotion
</pre>
<h2>Changes in 1.1alpha10</h2>
<pre>
    - Major internal change: added callstack.
        two new magic references:
            bsh.This this.caller
            NameSpace [] this.callstack
    - Some commands now behave correctly, some slight changes- see notes.

    - made change to ensure that pathToFile always returns canonical path
    this fixed bug in addClassPath
</pre>

<h2>Changes in 1.1alpha9</h2>
<pre>
    - Added a very nice ANT build file, yeah!
    - added a bit more synchronization in console
    - removed unnecessary file/cwd related code
    - removed unnecessary code and lib file supporting old java packages
        optimization

    - Redefined scoping behavior in for-init to act like java.  See notes
    elsewhere.
    - Added switch statement.
    - made sure Ctrl-d in interactive mode shuts down interpreter.
    - Fixed cleanup of weak references in bsh class manager
</pre>

<h2>Changes in 1.1alpha8</h2>
<pre>
    - import changes -
        - Defined order of precedence - in bsh ambiguous imports are compile
        time error.  In bsh (where imports are allowed at any time) the later
        import takes precedence.
        - fixed bug causing stack overflow

    - Internal restructuring - made Interpreter its own class rather than being
        auto-generated by JavaCC.  This allows us to generate decent JavaDoc
        without hundreds of parser methods.  Improved JavaDoc.

    - Fixed the precedence of name resolution to be consistent with Java.
        variables now always trump class name resolution.  This simplifies
        name resolution a bit and also makes things a bit faster.  However
        sometimes you have to use import now to get around a variable name
        hiding a qualified class name.

    - Performance improvement: empty loop test case four times faster
        overall appears as much as 30% faster
    - Fixed bugs in certain runtime exception handling
    - Fixed bug in static vs. dynamic overloaded method resolution
</pre>

<h2>Changes in 1.1alpha6</h2>
<pre>
    - Fixed grammar relating to Expression/BlockStatement parsing...  This was
    causing the bug with declaring a typed var with a fully qualified class
    name.  e.g. java.sql.Date date;

    - Fixed 'return' control problem...  return now works properly for
    interactive and non-interactive scripts.

    - Fixed CTRL-D bug - now exits properly in interactive mode.
</pre>

<h2>
<h2>Changes in 1.1alpha51</h2>
<pre>
    - Fixed bug causing debug code to call toString() for every method call on
    an object, whether debug was on or not.
</pre>
</h2>

<h2>Changes in 1.1alpha5</h2>
<pre>
    - License change only...  Added SPL Sun Public License agreement with
    dual licensing under the LGPL
</pre>

<h2>Changes in bsh1.1alpha3</h2>
<pre>
    - Added .field style properties access in addition to the {} style
    - Added anonymous inner class style allocation for interfaces
    - Class browser now reflects changes in class path
</pre>

<h2>Changes in bsh1.1alpha2</h2>
<pre>
    - Added namespace based name completion for console and classbrowser
        completes variables, classes, (coming... bsh methods)

    - Added import * capability to read full classpath.
    - Added overloading of bsh scripted methods
    - Added classpath extension and class reloading
        reloadClasses() reloadClasses(item)

    - improved the class browser - now has tree for packages and reflects
    the extended classpath , other improvements

    - Loose arguments in catch clauses now work.
    - deprecated getVariable/setVariable api.  Moving to get()/set()/eval();
    - internally removed BshVariable - it wasn't doing what it was historically
    intended for.  Replaced with a new bsh.system object which is shared
    across all interpreter instances
    - Added bsh.system.shutdownOnExit variable... set to false to prevent
    exit() command and desktop close from exiting the VM.
    - Loosened grammar to allow import statements in any block scope.
    e.g. you can now import within a bsh method and the import will be local
    to that method
    -Added javap() command...  accepts object, class, or string name and
    prints public fields, methods

    -Added -Doutfile=foo capture output to file (for Windows nightmare)
    - Cleaned up a lot of internal structure in NameSpace, etc.
    -Interpreter now implements ConsoleInterface
</pre>

## Changes in bsh-1.01
<pre>
    - Modified parse exceptions to print more tersely...
    Removed the "Was expecting one of..." text *except* when debug is on.
    - Fixed the for statement forinit scope bug.
    - Got rid of remaining deprecation (using Readers vs. InputStreams)
    - Fixed top level expression bug #111342
    - Fixed problems with compiling bsh under limited JDK verions (1.1, 1.2).
      We now have factories insulating the core from all extended version
      capabilities (e.g. proxy mechanism stuff, accessibility TBD)
    - Modified browseClass() command to accept string class name,
        class instance, or arbitrary object
    - Modified search for constructors to accommodate package and private
        access.
    - Added close button to class browser.
</pre>

<h2>Changes in bsh-1.0</h2>
<em>Not necessarily in order of importance</em>
<p>
<ul>

<li>Added generalized support for scripts implementing interfaces (e.g.
arbitrary event listeners).
This uses the important new JDK1.3 reflection proxy mechanism to manufacture
a proxy interface at run time.  No code generation is necessary!
<ul>
    <li>Added support to the cast operation to use the new mechanism.
    <li>Added support for automatic conversion to interface on method selection.
    e.g. if you attempt to pass a bsh scripted object as a method argument
    where the method signature calls for an interface an automatic cast to
    the appropriate interface type will be attempted.
    <li>Added a magic method invoke(method,args) which can be used to
    handle method invocations on undefined interface methods in bsh objects.
    This takes the place of "dummy" adapters; allowing a script to ignore one
    or more methods of an interface that it is implementing.
    <em>Note: one special case - direct invocations within scope
    (e.g. command invocations) are not currently sent to invoke.</em>
</ul>

<li> Added startup file (.rc file) support.
Bsh will source the file "user.home"/.bshrc upon startup.
This defaults to C:\Windows under win98 and $HOME under Unix.
(can the home be set with an env var under Win?  "home" doesn't seem to do it).

<li>Added arguments to file invocation on command line.
e.g.
<pre>
    java bsh.Interpreter MyClass foo bar
</pre>
Args are accessible through the root bsh object:  String [] bsh.args

<li>Enhancements to JConsole submitted by Daniel Leuck;
Added color and image support, fixed several bugs.

<li>Added support for inner classes.  This should all work as expected, but
it's new so let me know if you find weirdness.
<ul>
    <li>Added support for inner classes to import statement.
</ul>

<li>Changed the way eval()/source() handle script errors.  Instead of
returning the error object as a value it is now wrapped up with some context
and rethrown as an EvalError.  So you can simply catch the error with a normal
try/catch block if you want to.  Previously errors in sourced/eval'd files
were being squelched.  This was bad.  Note: exceptions generated by the
script or through code called by the script are thrown as TargetErrors (a
subclass of EvalError) which can also be caught and examined.


<li>Improved error reporting in many areas.
Fixed really annoying error reporting bug that squelched target error
info in sourced files (and commands).

<li>Improved bsh cast operation so that it throws standard ClassCastException
for invalid cast.  You can now guard against them with the ordinary try/catch
in a bsh script.

<li>Modified the command line portion of the grammar to accept arbitrary
expressions. e.g. you can type ``5*2;'' or ``foo instanceof Foo;'' on the
command line now without any enclosing parens.
(Of course you won't see anything unless you're using the show() option).

<li>Removed the old AWT version of the GUI console.  If you need it you can
get it on the web site separately.  I may reconsider this.

<li>Removed the console() command which was primarily for the old AWT console.

<li>Modified the browseClass() command to take an object instead of a string
class name.  Now you can simple say browseClass( someObject ) and pop up
the class browser to the correct place.  Special hack: If the specified object
is a Class it will use the class.  This will all probably be replaced by
a general browse() method for the upcoming object inspector.

<li>Changed the return type of the frame() command to allow it to return an
internal frame when desktop is active.  Frame will now do the correct thing
whether the desktop is up or not.

<li>Rebuilt the distribution with JavaCC / JJTree version 1.1.
Haven't notice any difference yet.

<li>Fixed the 'for' scoping bug - See docs on for scoping for clarification.
Previously variables declared within the for-init section were leaking out
into the outer namespace.

<li>Fixed a bug in which tokenizer errors would cause the interpreter to hang
or exit.  They are now handled like other parsing errors.  In the future we
may want to break them out so that they can be handled separately from
EvalError.

<li>Added missing += form of string concatenation.

<li>Incorporated a patch and test suite case from Roger Bolsius that corrects
some of the package / hidden reflected class access.  Previously the code did
not handle the more difficult cases.

<li>Incorporated a patch from Mike Woolley which works around JDK bug 4071281
(EOF problem) under Windows JDK v1.1.

<li>Fixed most of the bugs in server mode.  Run the server pair (httpd /
sessiond) using the server( port ) command.  Then you can telnet to port+1
or attach your web browser to port.  Note that the web browser must support
swing to run the remote JConsole.  We could supply the AWTConsole back for
compatibility with old browsers...  but I'd like to move on.

<li>Internal trivia - changed the prefix of the names of all of the parser
node classes from AST to BSH.

<li>Fixed a bug which caused ClassCastException during (ironically) a bsh
cast operation.

<li>Improved the test harness slightly and added a number of new files to the
test suite for all of the new features.  Please send more test cases for
the test suite!

<li>Internal change: Simplified the code that determines array base types.

<li> Fixed bug where special characters on input (e.g. control character ^D)
would cause the tokenizer to loop on errors.  Non printable chars are now
skipped as white space.

<li>Added the missing do-while statement

<li>Internal: Tightened up the code a bit by combining the BSH node conditional
evaluation into one place.

<li>Fixed some race conditions in the JConsole.
Fixed multi-writer console problems.

<li>Fixed order of evaluation bugs: classes now always first, then bsh vars.
Note: this may not always be desirable.  e.g. if you have a class named
"x" in your path (violating the common naming conventions) then you can't
use a variable of name 'x' in your scripts.  Conversely though, it prevents
one from doing "Integer = 5;" and shadowing the java.lang.Integer class
with a variable name.  Any thoughts on this?

<li>Corrected handling of the bsh root object.

<li>Added a menu item to console to redirect stdin/stdout/stderr.
If you close the console they are restored to the original System.in,out,err.

</ul>
