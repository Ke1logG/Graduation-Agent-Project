package com.kl.agent.web;

import java.util.List;

/**
 * REST 错误响应。
 */
public record ApiError(
        String code,
        String message,
        List<?> details
) {
}
