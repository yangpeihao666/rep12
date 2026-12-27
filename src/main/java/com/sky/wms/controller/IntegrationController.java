package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.config.WmsProperties;
import com.sky.wms.service.IntegrationService;
import com.sky.wms.service.OutboxService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 集成：模拟入口/异常重试管理员，Outbox/异常列表只读。 */
@RestController
@RequestMapping("/api/integration")
public class IntegrationController {
    private final IntegrationService integrationService;
    private final OutboxService outboxService;
    private final WmsProperties properties;
    public IntegrationController(IntegrationService integrationService,
                                 OutboxService outboxService, WmsProperties properties) {
        this.integrationService = integrationService;
        this.outboxService = outboxService;
        this.properties = properties;
    }

    @PostMapping("/simulate")
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> simulate(@RequestBody Map<String, Object> input) {
        return Result.success(integrationService.simulate(input));
    }

    @GetMapping("/outbox")
    @RequirePermission(Permissions.READ)
    public Result<List<Map<String, Object>>> outbox() {
        return Result.success(integrationService.outbox());
    }

    @GetMapping("/exceptions")
    @RequirePermission(Permissions.READ)
    public Result<List<Map<String, Object>>> exceptions() {
        return Result.success(integrationService.exceptions());
    }

    /** 积压健康：发件箱/异常计数、最老积压时长、死信数与健康判定。 */
    @GetMapping("/health/backlog")
    @RequirePermission(Permissions.READ)
    public Result<Map<String, Object>> backlogHealth() {
        return Result.success(outboxService.backlogHealth());
    }

    /** 死信/失败 Outbox 重放：回 PENDING 由发布器下一轮发送。 */
    @PostMapping("/outbox/{id}/replay")
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> replayOutbox(@PathVariable long id) {
        return Result.success(com.sky.wms.common.R.of("id", id,
                "replayed", outboxService.replay(id)));
    }

    /** 手动触发异常自动重试一轮（定时任务每 5 分钟自动跑）。 */
    @PostMapping("/exceptions/auto-retry")
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> autoRetryExceptions() {
        return Result.success(integrationService.autoRetryExceptions(
                properties.getKafka().getExceptionRetryBatchSize(),
                properties.getKafka().getExceptionMaxAutoRetry(),
                properties.getKafka().getOutboxBackoffBaseSeconds(),
                properties.getKafka().getOutboxBackoffCapSeconds()));
    }

    @PostMapping("/exceptions/{id}/retry")
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> retry(@PathVariable long id) {
        return Result.success(integrationService.retryException(id));
    }
}
