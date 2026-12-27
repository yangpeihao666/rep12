package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.service.ReportService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 看板与库位主数据/热力图（只读，viewer 可看）。 */
@RestController
@RequestMapping("/api")
public class LocationController {
    private final ReportService reportService;
    public LocationController(ReportService reportService) { this.reportService = reportService; }

    @GetMapping("/dashboard")
    @RequirePermission(Permissions.READ)
    public Result<Map<String, Object>> dashboard() {
        return Result.success(reportService.dashboard());
    }

    @GetMapping("/locations")
    @RequirePermission(Permissions.READ)
    public Result<List<Map<String, Object>>> locations(
            @RequestParam(required = false) String zone,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        return Result.success(reportService.locations(zone, status, keyword));
    }

    @GetMapping("/locations/map")
    @RequirePermission(Permissions.READ)
    public Result<Map<String, Object>> locationMap() {
        return Result.success(reportService.locationMap());
    }
}
