package com.kl.agent.engine;

import java.util.List;

import com.kl.agent.plan.PlanError;

/**
 * 计划未通过 PlanValidator 校验时抛出。
 */
public class InvalidPlanException extends RuntimeException {

    private final List<PlanError> errors;

    public InvalidPlanException(List<PlanError> errors) {
        super("计划校验失败: " + errors);
        this.errors = List.copyOf(errors);
    }

    public List<PlanError> errors() {
        return errors;
    }
}
