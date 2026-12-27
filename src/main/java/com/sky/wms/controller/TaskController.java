package com.sky.wms.controller;

import com.sky.wms.common.Permissions;
import com.sky.wms.common.RequirePermission;
import com.sky.wms.common.Result;
import com.sky.wms.service.TaskService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 作业任务：列表（只读）/扫码确认/缺货登记（作业员可）。 */
@RestController
@RequestMapping("/api/tasks")
public class TaskController {
    private final TaskService taskService;
    public TaskController(TaskService taskService) { this.taskService = taskService; }

    @GetMapping
    @RequirePermission(Permissions.READ)
    public Result<List<Map<String, Object>>> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status) {
        return Result.success(taskService.listTasks(type, status));
    }

    @PostMapping("/{id}/confirm")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> confirm(@PathVariable long id,
                                               @RequestBody(required = false) Map<String, Object> input) {
        return Result.success(taskService.confirm(id, input));
    }

    @PostMapping("/{id}/shortage")
    @RequirePermission(Permissions.OPERATE)
    public Result<Map<String, Object>> shortage(@PathVariable long id,
                                                @RequestBody(required = false) Map<String, Object> input) {
        return Result.success(taskService.shortage(id, input));
    }
}
