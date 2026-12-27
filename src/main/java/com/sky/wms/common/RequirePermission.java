package com.sky.wms.common;

import java.lang.annotation.*;

/** 接口权限标注：AuthInterceptor 按 Permissions 矩阵后端强制校验，无权限 403。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequirePermission {
    String value();
}
