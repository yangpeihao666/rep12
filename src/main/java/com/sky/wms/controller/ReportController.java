package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.service.ReportService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 效期预警/绩效/门户待办（只读）。 */
@RestController
@RequestMapping("/api")
public class ReportController {
    private final ReportService reportService;
    public ReportController(ReportService reportService) { this.reportService = reportService; }

    @GetMapping("/alerts/expiry")
    @RequirePermission(Permissions.READ)
    public Result<List<Map<String, Object>>> expiryAlerts() {
        return Result.success(reportService.expiryAlerts());
    }

    @GetMapping("/performance")
    @RequirePermission(Permissions.READ)
    public Result<Map<String, Object>> performance() {
        return Result.success(reportService.performance());
    }

    /** 门户待办契约是顶层 {system,total,items}，不套 Result 信封（与七系统统一）。 */
    @GetMapping("/portal/todos")
    @RequirePermission(Permissions.READ)
    public Map<String, Object> portalTodos() {
        List<Map<String, Object>> items = reportService.portalTodos();
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("system", "wms");
        body.put("total", items.size());
        body.put("items", items);
        return body;
    }
}
