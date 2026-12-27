package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.service.InventoryService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 移库/补货/冻结/解冻（作业员可，viewer 只读不可调）。 */
@RestController
@RequestMapping("/api/inventory")
public class InventoryController {
    private final InventoryService inventoryService;
    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @PostMapping("/move")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> move(@RequestBody Map<String, Object> input) {
        return Result.success(inventoryService.move(input));
    }

    @PostMapping("/replenish")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> replenish(@RequestBody Map<String, Object> input) {
        return Result.success(inventoryService.replenish(input));
    }

    @PostMapping("/freeze")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> freeze(@RequestBody Map<String, Object> input) {
        return Result.success(inventoryService.freeze(input));
    }

    @PostMapping("/unfreeze")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> unfreeze(@RequestBody Map<String, Object> input) {
        return Result.success(inventoryService.unfreeze(input));
    }
}
