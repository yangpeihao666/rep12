package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.service.IntegrationService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 集成：模拟入口/异常重试管理员，Outbox/异常列表只读。 */
@RestController
@RequestMapping("/api/integration")
public class IntegrationController {
    private final IntegrationService integrationService;
    public IntegrationController(IntegrationService integrationService) {
        this.integrationService = integrationService;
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

    @PostMapping("/exceptions/{id}/retry")
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> retry(@PathVariable long id) {
        return Result.success(integrationService.retryException(id));
    }
}
