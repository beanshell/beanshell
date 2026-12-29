package bsh;

import java.math.BigDecimal;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public strictfp class DoubleArithmeticTest {

    private static final String[] OPERATORS = { "+", "-", "*", "/", "%" };

    @Test
    public void negative_multiplication_preserves_rounding_and_zero_sign() throws Exception {
        Interpreter interpreter = new Interpreter();
        assertDouble(-0.1 * 3, interpreter.eval("-0.1 * 3;"));
        assertDouble(-1.1 * 1.1, interpreter.eval("-1.1 * 1.1;"));
        assertDouble(-1.1 * -1.1, interpreter.eval("-1.1 * -1.1;"));
        assertDouble(-1d * 0d, interpreter.eval("-1d * 0d;"));
        double value = -1.1;
        value *= 1.1;
        assertDouble(value, interpreter.eval("double value = -1.1; value *= 1.1; value;"));
    }

    @Test
    public void infinite_operands_follow_java() throws Exception {
        Interpreter interpreter = new Interpreter();
        double inf = Double.POSITIVE_INFINITY;
        interpreter.set("inf", inf);
        assertDouble(inf, interpreter.eval("inf + 1;"));
        assertDouble(inf, interpreter.eval("inf - 1;"));
        assertDouble(-inf, interpreter.eval("1 - inf;"));
        assertDouble(-inf, interpreter.eval("-2 * inf;"));
        assertDouble(inf, interpreter.eval("inf ** 2;"));
        assertDouble(Double.NaN, interpreter.eval("inf - inf;"));
        assertDouble(inf, interpreter.eval("double d = inf; d += 1; d;"));
    }

    @Test
    public void division_by_zero_is_infinite() throws Exception {
        Interpreter interpreter = new Interpreter();
        assertDouble(1d / 0, interpreter.eval("1d / 0;"));
        assertDouble(-1d / 0, interpreter.eval("-1d / 0;"));
        assertDouble(0d / 0, interpreter.eval("0d / 0;"));
    }

    @Test
    public void arithmetic_matches_java_at_double_boundaries() throws Exception {
        double[] values = { Double.NEGATIVE_INFINITY, -Double.MAX_VALUE, -16d, -1.1,
                -0.1, -Double.MIN_NORMAL, -Double.MIN_VALUE, -0d, 0d, Double.MIN_VALUE,
                Double.MIN_NORMAL, 0.1, 1.1, 16d, Double.MAX_VALUE,
                Double.POSITIVE_INFINITY, Double.NaN };
        for (boolean strict : new boolean[] { false, true }) {
            for (boolean boxed : new boolean[] { false, true }) {
                Interpreter interpreter = new Interpreter();
                interpreter.setStrictJava(strict);
                for (double lhs : values) {
                    for (double rhs : values) {
                        interpreter.set("lhs", boxed ? (Object) Double.valueOf(lhs)
                                : new Primitive(lhs));
                        interpreter.set("rhs", boxed ? (Object) Double.valueOf(rhs)
                                : new Primitive(rhs));
                        for (String operator : OPERATORS) {
                            Object result = interpreter.eval("lhs " + operator + " rhs;");
                            double expected = javaResult(lhs, rhs, operator);
                            if (isOverflow(lhs, rhs, expected) && !"/".equals(operator))
                                assertEquals(exactResult(lhs, rhs, operator), result);
                            else
                                assertDouble(expected, result);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void comparisons_match_java() throws Exception {
        double[] values = { Double.NEGATIVE_INFINITY, -1.1, -Double.MIN_VALUE, -0d, 0d,
                Double.MIN_VALUE, 1.1, Double.POSITIVE_INFINITY, Double.NaN };
        Interpreter interpreter = new Interpreter();
        for (double lhs : values) {
            for (double rhs : values) {
                interpreter.set("lhs", new Primitive(lhs));
                interpreter.set("rhs", new Primitive(rhs));
                assertComparisons(interpreter, lhs, rhs);
                interpreter.set("lhs", new Primitive((float) lhs));
                interpreter.set("rhs", new Primitive((float) rhs));
                assertComparisons(interpreter, (float) lhs, (float) rhs);
            }
        }
        assertEquals(true, interpreter.eval("-1.0 * 0 == 0;"));
    }

    private static void assertComparisons(Interpreter interpreter, double lhs, double rhs)
            throws Exception {
        String values = lhs + " and " + rhs;
        assertEquals(values, lhs < rhs, interpreter.eval("lhs < rhs;"));
        assertEquals(values, lhs > rhs, interpreter.eval("lhs > rhs;"));
        assertEquals(values, lhs <= rhs, interpreter.eval("lhs <= rhs;"));
        assertEquals(values, lhs >= rhs, interpreter.eval("lhs >= rhs;"));
        assertEquals(values, lhs == rhs, interpreter.eval("lhs == rhs;"));
        assertEquals(values, lhs != rhs, interpreter.eval("lhs != rhs;"));
    }

    @Test
    public void overflow_of_finite_operands_is_exact_whatever_the_sign() throws Exception {
        Interpreter interpreter = new Interpreter();
        BigDecimal product = new BigDecimal("1e400");
        for (String script : new String[] { "1e200 * 1e200;", "-1e200 * -1e200;" })
            assertEquals(0, product.compareTo((BigDecimal) interpreter.eval(script)));
        for (String script : new String[] { "-1e200 * 1e200;", "1e200 * -1e200;" })
            assertEquals(0, product.negate().compareTo((BigDecimal) interpreter.eval(script)));
    }

    private static boolean isOverflow(double lhs, double rhs, double result) {
        return Double.isInfinite(result) && !Double.isInfinite(lhs) && !Double.isInfinite(rhs);
    }

    private static BigDecimal exactResult(double lhs, double rhs, String operator) {
        BigDecimal left = BigDecimal.valueOf(lhs);
        BigDecimal right = BigDecimal.valueOf(rhs);
        switch (operator) {
            case "+": return left.add(right);
            case "-": return left.subtract(right);
            case "*": return left.multiply(right);
            default: throw new IllegalArgumentException(operator);
        }
    }

    private static double javaResult(double lhs, double rhs, String operator) {
        switch (operator) {
            case "+": return lhs + rhs;
            case "-": return lhs - rhs;
            case "*": return lhs * rhs;
            case "/": return lhs / rhs;
            case "%": return lhs % rhs;
            default: throw new IllegalArgumentException(operator);
        }
    }

    private static void assertDouble(double expected, Object actual) {
        assertEquals(Double.class, actual.getClass());
        assertEquals("" + expected, Double.doubleToLongBits(expected),
                Double.doubleToLongBits((Double) actual));
    }
}
