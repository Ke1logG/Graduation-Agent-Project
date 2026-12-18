package com.kl.agent.engine;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

/**
 * 使用 JdbcClient 持久化 workflow_run / step_run。
 *
 * <p>P1 只写最终步骤状态，不写 RUNNING、lease 或 heartbeat；这些留给 P3。</p>
 */
public final class JdbcRunRepository implements RunRepository {

    private static final String INSERT_RUN = """
            INSERT INTO workflow_run
                (run_id, trace_id, prompt, mode, planner_mode, status, plan_json)
            VALUES (?, ?, ?, 'LIVE', ?, ?, ?)
            """;

    private static final String MARK_EXECUTING = """
            UPDATE workflow_run
            SET status = 'EXECUTING',
                plan_json = ?
            WHERE run_id = ?
            """;

    private static final String INSERT_STEP = """
            INSERT INTO step_run
                (run_id, step_id, seq, tool_name, args_json, depends_on_json,
                 status, attempt_count, idempotency_key)
            VALUES (?, ?, ?, ?, ?, ?, 'PENDING', 0, ?)
            """;

    private static final String UPDATE_STEP = """
            UPDATE step_run
            SET status = ?,
                output_json = ?,
                error_class = ?,
                error_message = ?,
                latency_ms = ?,
                finished_at = CURRENT_TIMESTAMP(3)
            WHERE run_id = ? AND step_id = ?
            """;

    private static final String FINISH_RUN = """
            UPDATE workflow_run
            SET status = ?,
                final_output = ?,
                error_message = ?,
                finished_at = CURRENT_TIMESTAMP(3)
            WHERE run_id = ?
            """;

    private static final String SELECT_RUN = """
            SELECT run_id, trace_id, prompt, planner_mode, status,
                   plan_json, final_output, error_message, created_at, finished_at
            FROM workflow_run
            WHERE run_id = ?
            """;

    private static final String SELECT_STEPS = """
            SELECT step_id, seq, tool_name, args_json, depends_on_json,
                   status, output_json, error_class, error_message, latency_ms
            FROM step_run
            WHERE run_id = ?
            ORDER BY seq
            """;

    private final JdbcClient jdbcClient;
    private final ObjectMapper objectMapper;

    public JdbcRunRepository(JdbcClient jdbcClient, ObjectMapper objectMapper) {
        this.jdbcClient = Objects.requireNonNull(jdbcClient, "jdbcClient");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public void createRun(RunStart run) {
        jdbcClient.sql(INSERT_RUN)
                .param(run.runId())
                .param(run.traceId())
                .param(run.prompt())
                .param(run.plannerMode())
                .param(run.status().name())
                .param(toJson(run.plan()))
                .update();
    }

    @Override
    public void markExecuting(String runId, PlanSpec plan) {
        if (plan == null) {
            throw new IllegalArgumentException("plan 不能为空");
        }
        int updated = jdbcClient.sql(MARK_EXECUTING)
                .param(toJson(plan))
                .param(runId)
                .update();
        if (updated == 0) {
            throw new IllegalArgumentException("run 不存在: " + runId);
        }
    }

    @Override
    public void insertPlanSteps(String runId, PlanSpec plan) {
        int seq = 1;
        for (StepSpec step : plan.steps()) {
            jdbcClient.sql(INSERT_STEP)
                    .param(runId)
                    .param(step.id())
                    .param(seq++)
                    .param(step.tool())
                    .param(toJson(step.args()))
                    .param(toJson(step.dependsOn()))
                    .param(runId + ":" + step.id())
                    .update();
        }
    }

    @Override
    public void updateStepResult(String runId, StepResult result) {
        int updated = jdbcClient.sql(UPDATE_STEP)
                .param(toPersistedStatus(result.status()).name())
                .param(toJson(result.output()))
                .param(result.errorType() == null ? null : result.errorType().name())
                .param(result.errorMessage())
                .param(result.latencyMs())
                .param(runId)
                .param(result.stepId())
                .update();
        if (updated == 0) {
            throw new IllegalArgumentException(
                    "step 不存在: " + runId + "/" + result.stepId());
        }
    }

    @Override
    public void finishRun(String runId,
                          RunStatus status,
                          Object finalOutput,
                          String errorMessage) {
        int updated = jdbcClient.sql(FINISH_RUN)
                .param(status.name())
                .param(toJson(finalOutput))
                .param(errorMessage)
                .param(runId)
                .update();
        if (updated == 0) {
            throw new IllegalArgumentException("run 不存在: " + runId);
        }
    }

    @Override
    public Optional<RunDetail> findRun(String runId) {
        List<Map<String, Object>> rows = jdbcClient.sql(SELECT_RUN)
                .param(runId)
                .query()
                .listOfRows();
        if (rows.isEmpty()) {
            return Optional.empty();
        }

        Map<String, Object> row = rows.get(0);
        List<StepTrace> steps = jdbcClient.sql(SELECT_STEPS)
                .param(runId)
                .query()
                .listOfRows()
                .stream()
                .map(this::toStepTrace)
                .toList();

        return Optional.of(new RunDetail(
                text(row.get("run_id")),
                text(row.get("trace_id")),
                text(row.get("prompt")),
                text(row.get("planner_mode")),
                RunStatus.valueOf(text(row.get("status"))),
                read(row.get("plan_json"), PlanSpec.class),
                read(row.get("final_output"), Object.class),
                text(row.get("error_message")),
                toLocalDateTime(row.get("created_at")),
                toLocalDateTime(row.get("finished_at")),
                steps
        ));
    }

    private StepTrace toStepTrace(Map<String, Object> row) {
        return new StepTrace(
                text(row.get("step_id")),
                ((Number) row.get("seq")).intValue(),
                text(row.get("tool_name")),
                readMap(row.get("args_json")),
                readList(row.get("depends_on_json")),
                StepRunStatus.valueOf(text(row.get("status"))),
                read(row.get("output_json"), Object.class),
                text(row.get("error_class")),
                text(row.get("error_message")),
                row.get("latency_ms") == null
                        ? 0
                        : ((Number) row.get("latency_ms")).longValue()
        );
    }

    private static StepRunStatus toPersistedStatus(StepStatus status) {
        return switch (status) {
            case SUCCEEDED -> StepRunStatus.SUCCEEDED;
            case FAILED -> StepRunStatus.FAILED_FINAL;
            case SKIPPED -> StepRunStatus.SKIPPED;
        };
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException e) {
            throw new IllegalStateException("JSON 序列化失败", e);
        }
    }

    private <T> T read(Object value, Class<T> type) {
        String json = jsonText(value);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JacksonException e) {
            throw new IllegalStateException("JSON 解析失败", e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readMap(Object value) {
        Map<String, Object> map = read(value, Map.class);
        return map == null ? Map.of() : map;
    }

    @SuppressWarnings("unchecked")
    private List<String> readList(Object value) {
        List<String> list = read(value, List.class);
        return list == null ? List.of() : list;
    }

    private static String jsonText(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return value.toString();
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static LocalDateTime toLocalDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof String text) {
            return LocalDateTime.parse(text);
        }
        return null;
    }
}
