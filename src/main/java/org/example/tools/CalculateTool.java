package org.example.tools;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import static org.example.model.StringConstants.*;

import java.util.List;
import java.util.Map;

/**
 * Example tool that evaluates a basic arithmetic expression.
 */
public final class CalculateTool implements AgentTool {

    public static final String EXPRESSION = "expression";

    private static String formatResult(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value)) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    @Override
    public Tool toolDefinition() {
        return Tool.builder()
                .name("calculate")
                .description("Evaluate a basic arithmetic expression (+, -, *, /, parentheses) and return the numeric result.")
                .inputSchema(Tool.InputSchema.builder()
                        .putAdditionalProperty(TYPE, JsonValue.from(TYPE_OBJECT))
                        .putAdditionalProperty(PROPERTIES, JsonValue.from(Map.of(
                                EXPRESSION, Map.of(
                                        TYPE, TYPE_STRING,
                                        DESCRIPTION, "Arithmetic expression, e.g. '(12 + 8) / 4'"
                                )
                        )))
                        .putAdditionalProperty(REQUIRED, JsonValue.from(List.of(EXPRESSION)))
                        .build())
                .build();
    }

    @Override
    public String execute(JsonNode input) {
        String expr = input.path(EXPRESSION).asText("");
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
