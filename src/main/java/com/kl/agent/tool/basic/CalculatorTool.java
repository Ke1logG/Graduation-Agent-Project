package com.kl.agent.tool.basic;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Map;
import java.util.Objects;

import com.kl.agent.tool.Tool;

/**
 * 四则运算工具：支持 + - * /、括号和一元正负号。
 *
 * <p>使用递归下降解析和 BigDecimal，不依赖 JDK 已移除的 ScriptEngine。</p>
 */
public final class CalculatorTool implements Tool {

    private static final MathContext DIVISION_CONTEXT = MathContext.DECIMAL128;

    @Override
    public String name() {
        return "calculator";
    }

    @Override
    public Object execute(Map<String, Object> args) {
        String expression = requireString(args, "expression");
        BigDecimal value = new Parser(expression).parse();
        return Map.of(
                "expression", expression,
                "value", value
        );
    }

    private static String requireString(Map<String, Object> args, String name) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(name + " 必须是非空字符串");
        }
        return text;
    }

    /**
     * 递归下降解析器：表达式 → 项 → 因子。
     */
    private static final class Parser {

        private final String input;
        private int position;

        private Parser(String input) {
            this.input = input;
        }

        private BigDecimal parse() {
            BigDecimal value = expression();
            skipWhitespace();
            if (position != input.length()) {
                throw error("存在无法识别的字符");
            }
            return value;
        }

        private BigDecimal expression() {
            BigDecimal value = term();
            while (true) {
                if (consume('+')) {
                    value = value.add(term());
                } else if (consume('-')) {
                    value = value.subtract(term());
                } else {
                    return value;
                }
            }
        }

        private BigDecimal term() {
            BigDecimal value = factor();
            while (true) {
                if (consume('*')) {
                    value = value.multiply(factor());
                } else if (consume('/')) {
                    BigDecimal divisor = factor();
                    if (divisor.signum() == 0) {
                        throw new IllegalArgumentException("除数不能为 0");
                    }
                    value = value.divide(divisor, DIVISION_CONTEXT);
                } else {
                    return value;
                }
            }
        }

        private BigDecimal factor() {
            skipWhitespace();
            if (consume('+')) {
                return factor();
            }
            if (consume('-')) {
                return factor().negate();
            }
            if (consume('(')) {
                BigDecimal value = expression();
                if (!consume(')')) {
                    throw error("缺少右括号");
                }
                return value;
            }
            return number();
        }

        private BigDecimal number() {
            skipWhitespace();
            int start = position;
            boolean dotSeen = false;
            while (position < input.length()) {
                char ch = input.charAt(position);
                if (Character.isDigit(ch)) {
                    position++;
                } else if (ch == '.' && !dotSeen) {
                    dotSeen = true;
                    position++;
                } else {
                    break;
                }
            }

            if (start == position) {
                throw error("期望数字");
            }

            String text = input.substring(start, position);
            try {
                return new BigDecimal(text);
            } catch (NumberFormatException e) {
                throw error("非法数字: " + text);
            }
        }

        private boolean consume(char expected) {
            skipWhitespace();
            if (position < input.length() && input.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }

        private void skipWhitespace() {
            while (position < input.length()
                    && Character.isWhitespace(input.charAt(position))) {
                position++;
            }
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(
                    message + "，位置 " + position + "，表达式: " + input);
        }
    }
}
