package com.sky.wms.config;

import com.sky.wms.common.BizException;
import com.sky.wms.common.CurrentUser;
import com.sky.wms.common.R;
import com.sky.wms.mapper.WmsMapper;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * OIDC claims -> WMS 当前用户（不扩大权限，同 TMS/HR）：
 * preferred_username 必须在 WMS 建档（未建档拒绝，作业审计须落到人）；
 * 有效角色 = 本地角色与令牌映射角色取低。
 */
@Component
public class OidcUserMapper {
    private final WmsMapper mapper;
    public OidcUserMapper(WmsMapper mapper) { this.mapper = mapper; }

    public CurrentUser toCurrentUser(OidcClaims claims) {
        String username = claims.getPreferredUsername();
        if (username == null) throw new BizException("统一登录令牌缺少 preferred_username");
        Map<String, Object> local = null;
        for (Map<String, Object> u : mapper.listUser()) {
            if (username.equals(R.str(u, "username"))) { local = u; break; }
        }
        if (local == null) throw new BizException("用户未在 WMS 建档，请联系仓库管理员：" + username);
        String tokenRole = OidcRoleMapping.highestLocalRole(claims.getRoles());
        String effective = OidcRoleMapping.effectiveRole(R.str(local, "role"), tokenRole);
        if (effective == null) throw new BizException("统一登录令牌无 WMS 可用角色");
        String name = R.str(local, "displayName");
        return new CurrentUser(R.lng(local, "id"), username,
                name != null ? name : claims.getName(), effective);
    }
}
