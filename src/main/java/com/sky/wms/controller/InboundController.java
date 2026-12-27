package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.service.InboundService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 入库：建单（管理员）/收货登记/生成上架任务（作业员可）。 */
@RestController
@RequestMapping("/api/inbound/orders")
public class InboundController {
    private final InboundService inboundService;
    public InboundController(InboundService inboundService) { this.inboundService = inboundService; }

    @GetMapping
    @RequirePermission(Permissions.READ)
    public Result<List<Map<String, Object>>> list() {
        return Result.success(inboundService.listOrders());
    }

    @PostMapping
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> input) {
        return Result.success(inboundService.createOrder(input));
    }

    @PostMapping("/{id}/receive")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> receive(@PathVariable long id,
                                               @RequestBody(required = false) Map<String, Object> input) {
        return Result.success(inboundService.receive(id, input));
    }

    @PostMapping("/{id}/putaway")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> putaway(@PathVariable long id,
                                               @RequestBody(required = false) Map<String, Object> input) {
        return Result.success(inboundService.putaway(id, input));
    }
}
