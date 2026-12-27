package com.sky.wms.config;

import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.PasswordHasher;
import com.sky.wms.common.R;
import com.sky.wms.mapper.WmsMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 首次启动初始化管理员：仅当库中无 warehouse-admin 且 WMS_ADMIN_USERNAME/PASSWORD 都设置时创建。 */
@Slf4j
@Component
public class AdminBootstrap implements ApplicationRunner {
    private final WmsMapper mapper;
    private final WmsProperties properties;
    public AdminBootstrap(WmsMapper mapper, WmsProperties properties) {
        this.mapper = mapper; this.properties = properties;
    }
    @Override
    public void run(ApplicationArguments args) {
        String username = properties.getAdminBootstrap().getUsername();
        String password = properties.getAdminBootstrap().getPassword();
        if (username == null || username.trim().isEmpty()
                || password == null || password.isEmpty()) return;
        for (Map<String, Object> u : mapper.listUser()) {
            if (CurrentUser.ROLE_ADMIN.equals(R.str(u, "role"))) return;
        }
        mapper.insertUser(R.of("id", mapper.nextId(), "username", username.trim(),
                "passwordHash", PasswordHasher.hash(password),
                "displayName", "仓库管理员", "role", CurrentUser.ROLE_ADMIN, "status", "ENABLED"));
        log.info("已初始化 WMS 管理员账号 {}", username.trim());
    }
}
