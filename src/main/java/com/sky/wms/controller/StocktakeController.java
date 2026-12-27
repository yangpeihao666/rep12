package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.service.StocktakeService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 盘点：创建/审批管理员，实盘录入作业员，列表只读（盲盘隐藏账面）。 */
@RestController
@RequestMapping("/api/stocktakes")
public class StocktakeController {
    private final StocktakeService stocktakeService;
    public StocktakeController(StocktakeService stocktakeService) {
        this.stocktakeService = stocktakeService;
    }

    @GetMapping
    @RequirePermission(Permissions.READ)
    public Result<List<Map<String, Object>>> list() {
        return Result.success(stocktakeService.listStocktakes());
    }

    @PostMapping
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> create(
            @RequestBody(required = false) Map<String, Object> input) {
        return Result.success(stocktakeService.create(input));
    }

    @PostMapping("/{id}/count")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> count(@PathVariable long id,
                                             @RequestBody Map<String, Object> input) {
        return Result.success(stocktakeService.count(id, input));
    }

    @PostMapping("/{id}/approve")
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> approve(@PathVariable long id) {
        return Result.success(stocktakeService.approve(id));
    }
}
