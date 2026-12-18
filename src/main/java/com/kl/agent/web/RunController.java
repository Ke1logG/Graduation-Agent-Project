package com.kl.agent.web;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.kl.agent.engine.RunDetail;
import com.kl.agent.engine.WorkflowRunService;

import jakarta.validation.Valid;

/**
 * 运行创建与查询接口。
 */
@RestController
@RequestMapping("/api/runs")
public class RunController {

    private final WorkflowRunService runService;

    public RunController(WorkflowRunService runService) {
        this.runService = runService;
    }

    /**
     * 创建并同步执行一次运行，创建成功（201 Created + Location 头 + 响应体）
     */
    @PostMapping
    public ResponseEntity<CreateRunResponse> create(
            @Valid @RequestBody CreateRunRequest request) {
        RunDetail detail = runService.execute(request.goal(), request.plan());
        return ResponseEntity
                .created(URI.create("/api/runs/" + detail.runId()))
                .body(new CreateRunResponse(detail.runId(), detail.status()));
    }

    /**
     * 只提交任务目标：先由 LLM 生成计划，再校验并同步执行。
     */
    @PostMapping("/from-goal")
    public ResponseEntity<CreateRunResponse> createFromGoal(
            @Valid @RequestBody CreateGoalRunRequest request) {
        RunDetail detail = runService.executeFromGoal(request.goal());
        return ResponseEntity
                .created(URI.create("/api/runs/" + detail.runId()))
                .body(new CreateRunResponse(detail.runId(), detail.status()));
    }

    /**
     * 查询运行详情；不存在时返回 404。
     */
    @GetMapping("/{runId}")
    public ResponseEntity<RunDetail> get(@PathVariable String runId) {
        return runService.findRun(runId)
                .map(ResponseEntity::ok)//如果 findRun 有值，.map(ResponseEntity::ok) 会把 RunDetail 包进一个状态码 200 OK 的 ResponseEntity<RunDetail>
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
