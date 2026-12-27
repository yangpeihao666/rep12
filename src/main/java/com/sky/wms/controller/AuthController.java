package com.sky.wms.controller;

import com.sky.wms.common.Result;
import com.sky.wms.service.AuthService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 登录：POST /api/auth/login {username,password} -> {token,username,role,displayName}。 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;
    public AuthController(AuthService authService) { this.authService = authService; }

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody Map<String, Object> input) {
        return Result.success(authService.login(input));
    }
}
