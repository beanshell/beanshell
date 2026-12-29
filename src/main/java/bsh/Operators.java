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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

class Operators implements ParserConstants {

    private static final List<Integer> OVERFLOW_OPS
        = Arrays.asList(PLUS, MINUS, STAR, POWER);
    private static final List<Integer> COMPARABLE_OPS
        = Arrays.asList(LT, LTX, GT, GTX, EQ, LE, LEX, GE, GEX, NE);

    /** Constructor private no instance required. */
    private Operators() {}

    /** Binary operations on arbitrary objects.
     * @param lhs left hand side value
     * @param rhs right hand side value
     * @param kind operator type
     * @return operator applied value
     * @throws UtilEvalError evaluation error */
    @SuppressWarnings("unchecked")
    public static Object arbitraryObjectsBinaryOperation(Object lhs, Object rhs, int kind)
            throws UtilEvalError {
        if ( kind == EQ )
            return (lhs == rhs) ? Primitive.TRUE : Primitive.FALSE;
        if ( kind == NE )
            return (lhs != rhs) ? Primitive.TRUE : Primitive.FALSE;

        if ( lhs == Primitive.VOID || rhs == Primitive.VOID )
            throw new UtilEvalException(
                "illegal use of undefined variable, class, or"
                    + " 'void' literal");

        if (kind == SPACESHIP) {
            int comp = 0; // used to ensure only -1, 0, and 1 is returned.
            if (lhs instanceof Comparable || rhs instanceof Comparable)
                comp = Comparator.nullsFirst( // nullsFirst Comparable Comparator
                    Comparator.<Comparable<Object>>naturalOrder())
                        .compare((Comparable<Object>)Primitive.unwrap(lhs),
                            (Comparable<Object>)Primitive.unwrap(rhs));
            else
                comp = Comparator.nullsFirst( // nullsFirst toString Comparator
                    Comparator.comparing(Object::toString))
                    .compare(Primitive.unwrap(lhs), Primitive.unwrap(rhs));
            return Primitive.wrap(comp < 0 ? -1 : comp > 0 ? 1 : 0, Integer.TYPE);
        }

        if ( kind == PLUS ) {
            // String concatenation operation
            if ( lhs instanceof String || rhs instanceof String )
                return BSHLiteral.internStrings
                    ? (String.valueOf(lhs) + String.valueOf(rhs)).intern()
                    : String.valueOf(lhs) + String.valueOf(rhs);
            // array concatenation operation
            if ( lhs.getClass().isArray() && rhs instanceof List )
                rhs = ((List<?>) rhs).toArray();
            if ( lhs.getClass().isArray()
                    && rhs.getClass().isArray() )
                return BshArray.concat(lhs, rhs);
            // list concatenation operation
            if ( lhs instanceof List && rhs.getClass().isArray() )
                rhs = Types.castObject(rhs, List.class, Types.CAST);
            if ( lhs instanceof List && rhs instanceof List )
                return BshArray.concat(
                        (List<?>) lhs, (List<?>) rhs);
        }
        if ( kind == STAR ) {
            // array repeat operation
            if ( lhs.getClass().isArray() )
                return BshArray.repeat(lhs,
                    repeatCount(rhs));
            if ( rhs.getClass().isArray() )
                return BshArray.repeat(rhs,
                    repeatCount(lhs));
            // List repeat operation
            if ( lhs instanceof List )
                return BshArray.repeat((List<Object>) lhs,
                    repeatCount(rhs));
            if ( rhs instanceof List )
                return BshArray.repeat((List<Object>) rhs,
                    repeatCount(lhs));
            try {
                // String repeat operation
                if ( lhs instanceof String )
                    return BSHLiteral.internStrings
                        ? new String(new char[repeatCount(rhs)])
                            .replace("\0", String.valueOf(lhs)).intern()
                        : new String(new char[repeatCount(rhs)])
                            .replace("\0", String.valueOf(lhs));
                if ( rhs instanceof String )
                    return BSHLiteral.internStrings
                        ? new String(new char[repeatCount(lhs)])
                            .replace("\0", String.valueOf(rhs)).intern()
                        : new String(new char[repeatCount(lhs)])
                            .replace("\0", String.valueOf(rhs));
            } catch (NegativeArraySizeException e) {
                throw new UtilEvalException("Negative repeat operand: "+e.getMessage(), e);
            }
        }

        if ( lhs instanceof String || rhs instanceof String )
            throw new UtilEvalException(
                "Use of non + operator with String" );
        if ( lhs.getClass().isArray() || rhs.getClass().isArray()
               || lhs instanceof List || rhs instanceof List)
            throw new UtilEvalException(
                "Use of invalid operator " + SimpleNode.tokenImage(kind)
                    + " with array or List type" );
        if ( lhs == Primitive.NULL || rhs == Primitive.NULL )
            throw new UtilEvalException(
                "illegal use of null value or 'null' literal");

        throw new UtilEvalException("Operator: " + SimpleNode.tokenImage(kind)
                    + " inappropriate for objects");
    }

    /** Validate the count operand of a repeat operation.
     * @param count the count operand
     * @return the count as an int
     * @throws UtilEvalError if count is not an integral number */
    private static int repeatCount(Object count) throws UtilEvalError {
        Object value = Primitive.unwrap(count);
        if ( value instanceof Integer || value instanceof Long || value instanceof Short
                || value instanceof Byte || value instanceof Character
                || value instanceof BigInteger )
            return (int) Primitive.castWrapper(Integer.TYPE, value);
        throw new UtilEvalException("Repeat count must be an integral number, found: "
            + StringUtil.typeValueString(count));
    }

    /**
    Perform a binary operation on two Primitives or wrapper types.
    If both original args were Primitives return a Primitive result
    else it was mixed (wrapper/primitive) return the wrapper type.
    The exception is for boolean operations where we will return the
    primitive type either way.
    */
    public static Object binaryOperation(Object obj1, Object obj2, int kind)
            throws UtilEvalError {

        // Unwrap primitives
        Object lhs = Primitive.unwrap(obj1);
        Object rhs = Primitive.unwrap(obj2);

        if ( Types.isNumeric(lhs) && Types.isNumeric(rhs)) {
            Object[] operands = promotePrimitives(lhs, rhs);
            lhs = operands[0];
            rhs = operands[1];
        }

        if ( lhs.getClass() != rhs.getClass() )
            throw new UtilEvalException("Type mismatch in operator.  "
                    + lhs.getClass() + " cannot be used with " + rhs.getClass());

        Object result;
        try {
            result = binaryOperationImpl( lhs, rhs, kind );
        } catch (ArithmeticException e) {
            throw new UtilTargetError("Arithemetic Exception in binary op", e);
        }

        if ( result instanceof Boolean )
            return ((Boolean) result).booleanValue() ? Primitive.TRUE : Primitive.FALSE;

        // If both original args were Primitives return a Primitive result
        // else it was mixed (wrapper/primitive) return the wrapper type
        // Exception is for boolean result, return the primitive
        if ( obj1 instanceof Primitive && obj2 instanceof Primitive )
            if ( Types.isFloatingpoint(result) && lhs.getClass() == BigDecimal.class )
                return Primitive.wrap(result, result.getClass());
            else
                return Primitive.shrinkWrap(result);

        return Primitive.shrinkWrap(result).getValue();
    }

    @SuppressWarnings("unchecked")
    static <T> Object binaryOperationImpl( T lhs, T rhs, int kind )
        throws UtilEvalError
    {
        if (kind == SPACESHIP) // compares two non null numbers
            return ((Comparable<T>)lhs).compareTo(rhs);
        if (lhs instanceof Boolean)
            return booleanBinaryOperation( (Boolean) lhs, (Boolean) rhs, kind );
        if (COMPARABLE_OPS.contains(kind)) {
            if (lhs instanceof Double || lhs instanceof Float)
                return doubleBinaryBooleanOperations(
                    ((Number) lhs).doubleValue(), ((Number) rhs).doubleValue(), kind);
            return comparableBinaryBooleanOperations((Comparable<T>) lhs, rhs, kind);
        }
        if (lhs instanceof BigInteger)
            return bigIntegerBinaryOperation( (BigInteger) lhs, (BigInteger) rhs, kind );
        if (lhs instanceof BigDecimal)
            return bigDecimalBinaryOperation( (BigDecimal) lhs, (BigDecimal) rhs, kind );
        if (lhs instanceof Float)
            return floatBinaryOperation( (Float) lhs, (Float) rhs, kind );
        if (Types.isFloatingpoint(lhs))
            return doubleBinaryOperation( (Double) lhs, (Double) rhs, kind );
        if (lhs instanceof Number)
            return longBinaryOperation( (Long) lhs, (Long) rhs, kind );
        throw new UtilEvalException("Invalid types in binary operator" );
    }

    static Boolean booleanBinaryOperation(Boolean B1, Boolean B2, int kind)
        throws UtilEvalError
    {
        boolean lhs = B1.booleanValue();
        boolean rhs = B2.booleanValue();

        switch(kind)
        {
            case EQ:
                return lhs == rhs;

            case NE:
                return lhs != rhs;

            case BOOL_OR:
            case BOOL_ORX:
                // already evaluated lhs TRUE
                // see BSHBinaryExpression
                return false || rhs;

            case BOOL_AND:
            case BOOL_ANDX:
                // already evaluated lhs FALSE
                // see BSHBinaryExpression
                return true && rhs;

            case BIT_AND:
            case BIT_ANDX:
                return lhs & rhs;

            case BIT_OR:
            case BIT_ORX:
                return lhs | rhs;

            case XOR:
            case XORX:
                return lhs ^ rhs;

        }
        throw new UtilEvalException("bad operand types for binary operator "
            + SimpleNode.tokenImage(kind));
    }

    // Unlike compareTo, Java's operators treat -0.0 and 0.0 as equal, and NaN as
    // unequal to everything. Widening a float to double is exact.
    private static Boolean doubleBinaryBooleanOperations(double lhs, double rhs, int kind) {
        switch(kind)
        {
            // boolean
            case LT:
            case LTX:
                return lhs < rhs;

            case GT:
            case GTX:
                return lhs > rhs;

            case LE:
            case LEX:
                return lhs <= rhs;

            case GE:
            case GEX:
                return lhs >= rhs;

            case NE:
                return lhs != rhs;

            case EQ:
            default:
                return lhs == rhs;
        }
    }

    static <T> Boolean comparableBinaryBooleanOperations(Comparable<T> lhs, T rhs, int kind) {
        switch(kind)
        {
            // boolean
            case LT:
            case LTX:
                return lhs.compareTo(rhs) < 0;

            case GT:
            case GTX:
                return lhs.compareTo(rhs) > 0;

            case LE:
            case LEX:
                return lhs.compareTo(rhs) <= 0;

            case GE:
            case GEX:
                return lhs.compareTo(rhs) >= 0;

            case NE:
                return lhs.compareTo(rhs) != 0;

            case EQ:
            default:
                return lhs.compareTo(rhs) == 0;
        }
    }

    // returns Object covering both Long and Boolean return types
    static Object longBinaryOperation(long lhs, long rhs, int kind)
        throws UtilEvalError
    {
        switch(kind)
        {
            // arithmetic
            case PLUS:
                if ( lhs > 0 && (Long.MAX_VALUE - lhs) < rhs )
                    break;
                return lhs + rhs;

            case MINUS:
                if ( lhs < 0 && (Long.MIN_VALUE - lhs) > -rhs )
                    break;
                return lhs - rhs;

            case STAR:
                if ( lhs != 0 && Long.MAX_VALUE / lhs < rhs )
                    break;
                return lhs * rhs;

            case SLASH:
                return lhs / rhs;

            case MOD:
            case MODX:
                return lhs % rhs;

            case POWER:
            case POWERX:
                double check = Math.pow(lhs, rhs);
                BigInteger bi = BigDecimal.valueOf(check).toBigInteger();
                if ( bi.compareTo(Primitive.LONG_MIN) >= 0 && bi.compareTo(Primitive.LONG_MAX) <= 0 )
                    return (long) check;
                break;

            // bitwise
            case LSHIFT:
            case LSHIFTX:
                return lhs << rhs;

            case RSIGNEDSHIFT:
            case RSIGNEDSHIFTX:
                return lhs >> rhs;

            case RUNSIGNEDSHIFT:
            case RUNSIGNEDSHIFTX:
                return lhs >>> rhs;

            case BIT_AND:
            case BIT_ANDX:
                return lhs & rhs;

            case BIT_OR:
            case BIT_ORX:
                return lhs | rhs;

            case XOR:
            case XORX:
                return lhs ^ rhs;

        }
        if ( OVERFLOW_OPS.contains(kind) )
            return bigIntegerBinaryOperation(BigInteger.valueOf(lhs), BigInteger.valueOf(rhs), kind);

        throw new UtilEvalException("bad operand types for binary operator "
            + SimpleNode.tokenImage(kind));
    }

    // returns Object covering both Integer and Boolean return types
    static Object bigIntegerBinaryOperation(BigInteger lhs, BigInteger rhs, int kind)
        throws UtilEvalError
    {

        switch(kind)
        {
            // arithmetic
            case PLUS:
                return lhs.add(rhs);

            case MINUS:
                return lhs.subtract(rhs);

            case STAR:
                return lhs.multiply(rhs);

            case SLASH:
                return lhs.divide(rhs);

            case MOD:
            case MODX:
                return lhs.mod(rhs);

            case POWER:
            case POWERX:
                return lhs.pow(rhs.intValue());

            // bitwise
            case LSHIFT:
            case LSHIFTX:
                return lhs.shiftLeft(rhs.intValue());

            case RSIGNEDSHIFT:
            case RSIGNEDSHIFTX:
                return lhs.shiftRight(rhs.intValue());

            case RUNSIGNEDSHIFT:
            case RUNSIGNEDSHIFTX:
                if ( lhs.signum() >= 0 )
                    return lhs.shiftRight(rhs.intValue());
                BigInteger opener = BigInteger.ONE.shiftLeft(lhs.toString(2).length() + 1);
                BigInteger opened = lhs.subtract(opener);
                BigInteger mask = opener.subtract(BigInteger.ONE).shiftRight(rhs.intValue() + 1);
                return opened.shiftRight(rhs.intValue()).and(mask);


            case BIT_AND:
            case BIT_ANDX:
                return lhs.and(rhs);

            case BIT_OR:
            case BIT_ORX:
                return lhs.or(rhs);

            case XOR:
            case XORX:
                return lhs.xor(rhs);

        }
        throw new UtilEvalException("bad operand types for binary operator "
            + SimpleNode.tokenImage(kind));
    }

    // Java arithmetic returns Float; the power extension uses Double/BigDecimal.
    static Object floatBinaryOperation(float lhs, float rhs, int kind)
            throws UtilEvalError
    {
        switch(kind)
        {
            // arithmetic
            case PLUS:
                return lhs + rhs;

            case MINUS:
                return lhs - rhs;

            case STAR:
                return lhs * rhs;

            case SLASH:
                return lhs / rhs;

            case MOD:
            case MODX:
                return lhs % rhs;

            case POWER:
            case POWERX:
                return doubleBinaryOperation(lhs, rhs, kind);

            // can't shift floating-point values
            case LSHIFT:
            case LSHIFTX:
            case RSIGNEDSHIFT:
            case RSIGNEDSHIFTX:
            case RUNSIGNEDSHIFT:
            case RUNSIGNEDSHIFTX:
                throw new UtilEvalException("Can't shift float values");

        }
        throw new UtilEvalException("bad operand types for binary operator "
            + SimpleNode.tokenImage(kind));
    }

    // True when finite operands gave a result too large for a double. An operand
    // that is already infinite is ordinary Java arithmetic, not an overflow.
    private static boolean isOverflow(double lhs, double rhs, double result)
    {
        return Double.isInfinite(result)
            && !Double.isInfinite(lhs) && !Double.isInfinite(rhs);
    }

    // returns Object covering both Double and BigDecimal return types
    static Object doubleBinaryOperation(double lhs, double rhs, int kind)
            throws UtilEvalError
    {
        switch(kind)
        {
            // arithmetic
            case PLUS:
                if ( isOverflow(lhs, rhs, lhs + rhs) )
                    break;
                return lhs + rhs;

            case MINUS:
                if ( isOverflow(lhs, rhs, lhs - rhs) )
                    break;
                return lhs - rhs;

            case STAR:
                if ( isOverflow(lhs, rhs, lhs * rhs) )
                    break;
                return lhs * rhs;

            case SLASH:
                return lhs / rhs;

            case MOD:
            case MODX:
                return lhs % rhs;

            case POWER:
            case POWERX:
                double check = Math.pow(lhs, rhs);
                if ( isOverflow(lhs, rhs, check) )
                    break;
                return check;

            // can't shift floating-point values
            case LSHIFT:
            case LSHIFTX:
            case RSIGNEDSHIFT:
            case RSIGNEDSHIFTX:
            case RUNSIGNEDSHIFT:
            case RUNSIGNEDSHIFTX:
                throw new UtilEvalException("Can't shift floatingpoint values");

        }
        if ( OVERFLOW_OPS.contains(kind) )
            return bigDecimalBinaryOperation(BigDecimal.valueOf(lhs), BigDecimal.valueOf(rhs), kind);

        throw new UtilEvalException("bad operand types for binary operator "
            + SimpleNode.tokenImage(kind));
    }

    // returns Object covering both Long and Boolean return types
    static Object bigDecimalBinaryOperation(BigDecimal lhs, BigDecimal rhs, int kind)
        throws UtilEvalError
    {
        switch(kind)
        {
            // arithmetic
            case PLUS:
                return lhs.add(rhs);

            case MINUS:
                return lhs.subtract(rhs);

            case STAR:
                return lhs.multiply(rhs);

            case SLASH:
                return lhs.divide(rhs);

            case MOD:
            case MODX:
                return lhs.remainder(rhs);

            case POWER:
            case POWERX:
                return lhs.pow(rhs.intValue());

            // can't shift floats
            case LSHIFT:
            case LSHIFTX:
            case RSIGNEDSHIFT:
            case RSIGNEDSHIFTX:
            case RUNSIGNEDSHIFT:
            case RUNSIGNEDSHIFTX:
                throw new UtilEvalException("Can't shift floatingpoint values");

        }
        throw new UtilEvalException("bad operand types for binary operator "
            + SimpleNode.tokenImage(kind));
    }

    /**
        Promote primitive wrapper type to Integer wrapper type
    */
    static Number promoteToInteger(Object wrapper )
    {
        if ( wrapper instanceof Character )
            return Integer.valueOf(((Character) wrapper).charValue());
        if ( wrapper instanceof Byte || wrapper instanceof Short )
            return Integer.valueOf(((Number) wrapper).intValue());

        return (Number) wrapper;
    }

    /**
        Promote the pair of primitives to the maximum type of the two.
        e.g. [int,long]->[long,long]
        @throws UtilTargetError when a NaN or infinity meets a BigDecimal
    */
    static Object[] promotePrimitives(Object lhs, Object rhs)
            throws UtilTargetError {
        Number lnum = promoteToInteger(lhs);
        Number rnum = promoteToInteger(rhs);

        if (lhs instanceof BigDecimal) {
            if (!(rhs instanceof BigDecimal))
                rhs = Primitive.castNumber(BigDecimal.class, rnum);
        } else if (rhs instanceof BigDecimal) {
            lhs = Primitive.castNumber(BigDecimal.class, lnum);
        } else if ((lhs instanceof Float || rhs instanceof Float)
                && !(lhs instanceof Double || rhs instanceof Double
                    || lhs instanceof BigInteger || rhs instanceof BigInteger)) {
            // Float with Java integral types uses float arithmetic. Preserve
            // the existing double promotion for the BigInteger extension.
            if (!(lhs instanceof Float))
                lhs = Float.valueOf(lnum.floatValue());
            if (!(rhs instanceof Float))
                rhs = Float.valueOf(rnum.floatValue());
        } else if (Types.isFloatingpoint(lhs) || Types.isFloatingpoint(rhs)) {
            if (!(lhs instanceof Double))
                lhs = Double.valueOf(lnum.doubleValue());
            if (!(rhs instanceof Double))
                rhs = Double.valueOf(rnum.doubleValue());
        } else if (lhs instanceof BigInteger) {
            if (!(rhs instanceof BigInteger))
                rhs = Primitive.castNumber(BigInteger.class, rnum);
        } else if (rhs instanceof BigInteger) {
            lhs = Primitive.castNumber(BigInteger.class, lnum);
        } else {
            if (!(lhs instanceof Long))
                lhs = Long.valueOf(lnum.longValue());
            if (!(rhs instanceof Long))
                rhs = Long.valueOf(rnum.longValue());
        }

        return new Object[] { lhs, rhs };
    }

    public static Primitive unaryOperation(Primitive val, int kind)
        throws UtilEvalError
    {
        if (val == Primitive.NULL)
            throw new UtilEvalException(
                "illegal use of null object or 'null' literal");
        if (val == Primitive.VOID)
            throw new UtilEvalException(
                "illegal use of undefined object or 'void' literal");

        Class<?> operandType = val.getType();

        if ( operandType == Boolean.TYPE )
            return booleanUnaryOperation((Boolean) val.getValue(), kind)
                ? Primitive.TRUE : Primitive.FALSE;

        Number operand = promoteToInteger(val.getValue());
        if(operand instanceof Integer)
        {
            int result = intUnaryOperation((Integer) operand, kind);

            // ++ and -- must be cast back the original type
            if(kind == INCR || kind == DECR)
            {
                if(operandType == Byte.TYPE)
                    return new Primitive((byte) result);
                if(operandType == Short.TYPE)
                    return new Primitive((short) result);
                if(operandType == Character.TYPE)
                    return new Primitive((char) result);
            }

            return new Primitive(result);
        }
        if(operand instanceof Long)
            return new Primitive(longUnaryOperation(operand.longValue(), kind));
        if(operand instanceof Float)
            return new Primitive(floatUnaryOperation(operand.floatValue(), kind));
        if(operand instanceof Double)
            return new Primitive(doubleUnaryOperation(operand.doubleValue(), kind));
        if(operand instanceof BigInteger)
            return new Primitive(bigIntegerUnaryOperation((BigInteger) operand, kind));
        if(operand instanceof BigDecimal)
            return new Primitive(bigDecimalUnaryOperation((BigDecimal) operand, kind));

        throw new InterpreterError(
            "An error occurred.  Please call technical support.");
    }

    static boolean booleanUnaryOperation(Boolean B, int kind)
        throws UtilEvalError
    {
        boolean operand = B.booleanValue();
        switch(kind)
        {
            case BANG:
                return !operand;
        }
        throw new UtilEvalException("Operator inappropriate for boolean");
    }

    static int intUnaryOperation(Integer I, int kind)
        throws UtilEvalError
    {
        int operand = I.intValue();

        switch(kind)
        {
            case PLUS:
                return operand;
            case MINUS:
                return -operand;
            case TILDE:
                return ~operand;
            case INCR:
                return operand + 1;
            case DECR:
                return operand - 1;
        }
        throw new UtilEvalException("bad operand type for unary operator "
            + SimpleNode.tokenImage(kind));
    }

    static BigInteger bigIntegerUnaryOperation(BigInteger operand, int kind)
        throws UtilEvalError
    {
        switch(kind)
        {
            case PLUS:
                return operand;
            case MINUS:
                return operand.negate();
            case TILDE:
                return operand.not();
            case INCR:
                return operand.add(BigInteger.ONE);
            case DECR:
                return operand.subtract(BigInteger.ONE);
        }
        throw new UtilEvalException("bad operand type for unary operator "
            + SimpleNode.tokenImage(kind));
    }

    static BigDecimal bigDecimalUnaryOperation(BigDecimal operand, int kind)
        throws UtilEvalError
    {
        switch(kind)
        {
            case PLUS:
                return operand;
            case MINUS:
                return operand.negate();
            case TILDE:
                return operand.signum() == 1 ? operand.negate() : operand;
            case INCR:
                return operand.add(BigDecimal.ONE);
            case DECR:
                return operand.subtract(BigDecimal.ONE);
        }
        throw new UtilEvalException("bad operand type for unary operator "
            + SimpleNode.tokenImage(kind));
    }

    static long longUnaryOperation(Long L, int kind)
        throws UtilEvalError
    {
        long operand = L.longValue();

        switch(kind)
        {
            case PLUS:
                return operand;
            case MINUS:
                return -operand;
            case TILDE:
                return ~operand;
            case INCR:
                return operand + 1;
            case DECR:
                return operand - 1;
        }
        throw new UtilEvalException("bad operand type for unary operator "
            + SimpleNode.tokenImage(kind));
    }

    static float floatUnaryOperation(Float F, int kind)
        throws UtilEvalError
    {
        float operand = F.floatValue();

        switch(kind)
        {
            case PLUS:
                return operand;
            case MINUS:
                return -operand;
            case INCR:
                return operand + 1;
            case DECR:
                return operand - 1;
        }
        throw new UtilEvalException("bad operand type for unary operator "
            + SimpleNode.tokenImage(kind));
    }

    static double doubleUnaryOperation(Double D, int kind)
        throws UtilEvalError
    {
        double operand = D.doubleValue();

        switch(kind)
        {
            case PLUS:
                return operand;
            case MINUS:
                return -operand;
            case INCR:
                return operand + 1;
            case DECR:
                return operand - 1;
        }
        throw new UtilEvalException("bad operand type for unary operator "
            + SimpleNode.tokenImage(kind));
    }
}
