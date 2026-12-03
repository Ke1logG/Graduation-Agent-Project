package com.kl.agent.tool.basic;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class CalculatorToolTest {

    private final CalculatorTool tool = new CalculatorTool();

    /**
     * 测试1：乘除优先级和括号
     */
    @Test
    void evaluatesPrecedenceAndParentheses() {
        assertThat(value("1 + 2 * 3")).isEqualByComparingTo("7");
        assertThat(value("(1 + 2) * 3")).isEqualByComparingTo("9");
        assertThat(value("10 / 4")).isEqualByComparingTo("2.5");
    }

    /**
     * 测试2：一元正负号和嵌套括号
     */
    @Test
    void handlesUnarySignsAndNestedParentheses() {
        assertThat(value("-(2 + 3) * 4")).isEqualByComparingTo("-20");
        assertThat(value("--5 + 3")).isEqualByComparingTo("8");
        assertThat(value("((2 + 3) * (4 - 1))")).isEqualByComparingTo("15");
    }

    /**
     * 测试3：除零被拒绝
     */
    @Test
    void rejectsDivisionByZero() {
        assertThatThrownBy(() -> value("1 / 0"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("除数");
    }

    /**
     * 测试4：非法表达式被拒绝
     */
    @Test
    void rejectsMalformedExpressions() {
        assertThatThrownBy(() -> value("1 +"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> value("(1 + 2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("右括号");
        assertThatThrownBy(() -> value("1..2"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> value("abc"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * 测试5：空表达式被拒绝
     */
    @Test
    void requiresExpression() {
        assertThatThrownBy(() -> tool.execute(Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expression");
    }

    private BigDecimal value(String expression) {
        Map<?, ?> result = (Map<?, ?>) tool.execute(Map.of("expression", expression));
        return (BigDecimal) result.get("value");
    }
}
