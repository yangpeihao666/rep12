package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.service.WaveService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 波次：组波/下发/完成（复核打包集货）为管理员职责，列表只读。 */
@RestController
@RequestMapping("/api/waves")
public class WaveController {
    private final WaveService waveService;
    public WaveController(WaveService waveService) { this.waveService = waveService; }

    @GetMapping
    @RequirePermission(Permissions.READ)
    public Result<List<Map<String, Object>>> list() {
        return Result.success(waveService.listWaves());
    }

    @PostMapping("/generate")
    @RequirePermission(Permissions.ADMIN)
    public Result<List<Map<String, Object>>> generate() {
        return Result.success(waveService.generate());
    }

    @PostMapping("/{id}/release")
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> release(@PathVariable long id) {
        return Result.success(waveService.release(id));
    }

    @PostMapping("/{id}/complete")
    @RequirePermission(Permissions.ADMIN)
    public Result<Map<String, Object>> complete(@PathVariable long id,
                                                @RequestBody(required = false) Map<String, Object> input) {
        return Result.success(waveService.complete(id, input));
    }
}
