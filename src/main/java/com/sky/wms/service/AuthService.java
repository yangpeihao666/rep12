package com.sky.wms.service;

import com.sky.wms.common.BizException;
import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.PasswordHasher;
import com.sky.wms.common.R;
import com.sky.wms.config.JwtUtil;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Service;

import java.util.Map;

/** 本地账密登录：PBKDF2 校验 -> 本地 JWT。OIDC 并行入口在 AuthInterceptor。 */
@Service
public class AuthService {
    private final WmsMapper mapper;
    private final JwtUtil jwtUtil;
    public AuthService(WmsMapper mapper, JwtUtil jwtUtil) {
        this.mapper = mapper; this.jwtUtil = jwtUtil;
    }

    public Map<String, Object> login(Map<String, Object> input) {
        String username = R.requireText(input, "username", "用户名");
        String password = R.requireText(input, "password", "密码");
        Map<String, Object> user = null;
        for (Map<String, Object> u : mapper.listUser()) {
            if (username.equals(R.str(u, "username"))) { user = u; break; }
        }
        if (user == null || !PasswordHasher.matches(password, R.str(user, "passwordHash"))) {
            throw new BizException("用户名或密码错误");
        }
        if (!"ENABLED".equals(R.str(user, "status"))) throw new BizException("账号已停用");
        CurrentUser cu = new CurrentUser(R.lng(user, "id"), username,
                R.str(user, "displayName"), R.str(user, "role"));
        return R.of("token", jwtUtil.createToken(cu), "username", username,
                "role", cu.getRole(), "displayName", cu.getDisplayName());
    }
}
