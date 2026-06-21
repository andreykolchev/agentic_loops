package org.example.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Example tool that evaluates a basic arithmetic expression.
 *
 * Uses a small hand-rolled recursive-descent parser 
 * Demonstrates an "expected failure" path: invalid input doesn't throw out
 * of execute() — it returns a description of the problem so Claude can
 * retry or adjust, which is the same shape a production tool (DB lookup,
 * API call) should use.
 */
public final class CalculateTool implements AgentTool {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return "calculate";
    }

    @Override
    public String description() {
        return "Evaluate a basic arithmetic expression (+, -, *, /, parentheses) and return the numeric result.";
    }

    @Override
    public JsonNode inputSchema() {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        ObjectNode properties = schema.putObject("properties");
        ObjectNode expression = properties.putObject("expression");
        expression.put("type", "string");
        expression.put("description", "Arithmetic expression, e.g. '(12 + 8) / 4'");

        schema.putArray("required").add("expression");
        return schema;
    }

    @Override
    public String execute(JsonNode input) {
        String expr = input.path("expression").asText("");
        if (expr.isBlank()) {
            // Expected failure: tell Claude what went wrong, don't throw.
            return "{\"error\": \"empty expression provided\"}";
        }
        try {
            double result = new ExpressionParser(expr).parse();
            return String.format("{\"expression\": \"%s\", \"result\": %s}",
                    expr.replace("\"", "'"), formatResult(result));
        } catch (Exception e) {
            // Still an "expected" failure from Claude's point of view —
            // bad expression syntax, not a system error.
            return String.format("{\"error\": \"could not evaluate expression: %s\"}",
                    e.getMessage() == null ? "invalid syntax" : e.getMessage().replace("\"", "'"));
        }
    }

    private static String formatResult(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value)) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    /**
     * Minimal recursive-descent parser for +, -, *, /, unary minus, and
     * parentheses over decimal numbers. Intentionally tiny — swap for a
     * proper library (e.g. exp4j) if you need more operators or functions.
     */
    private static final class ExpressionParser {
        private final String src;
        private int pos;

        ExpressionParser(String src) {
            this.src = src;
        }

        double parse() {
            double result = parseExpression();
            skipWhitespace();
            if (pos != src.length()) {
                throw new IllegalArgumentException("unexpected character at position " + pos);
            }
            return result;
        }

        private double parseExpression() {
            double value = parseTerm();
            while (true) {
                skipWhitespace();
                if (peek() == '+') {
                    pos++;
                    value += parseTerm();
                } else if (peek() == '-') {
                    pos++;
                    value -= parseTerm();
                } else {
                    return value;
                }
            }
        }

        private double parseTerm() {
            double value = parseFactor();
            while (true) {
                skipWhitespace();
                if (peek() == '*') {
                    pos++;
                    value *= parseFactor();
                } else if (peek() == '/') {
                    pos++;
                    double divisor = parseFactor();
                    if (divisor == 0) {
                        throw new ArithmeticException("division by zero");
                    }
                    value /= divisor;
                } else {
                    return value;
                }
            }
        }

        private double parseFactor() {
            skipWhitespace();
            if (peek() == '-') {
                pos++;
                return -parseFactor();
            }
            if (peek() == '+') {
                pos++;
                return parseFactor();
            }
            if (peek() == '(') {
                pos++;
                double value = parseExpression();
                skipWhitespace();
                if (peek() != ')') {
                    throw new IllegalArgumentException("expected ')' at position " + pos);
                }
                pos++;
                return value;
            }
            return parseNumber();
        }

        private double parseNumber() {
            skipWhitespace();
            int start = pos;
            while (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.')) {
                pos++;
            }
            if (start == pos) {
                throw new IllegalArgumentException("expected number at position " + pos);
            }
            return Double.parseDouble(src.substring(start, pos));
        }

        private void skipWhitespace() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private char peek() {
            return pos < src.length() ? src.charAt(pos) : '\0';
        }
    }
}
