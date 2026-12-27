package com.sky.wms.common;

/** 业务异常：校验/状态机/权限类失败统一抛此，GlobalExceptionHandler 转信封 code=0。 */
public class BizException extends RuntimeException {
    public BizException(String msg) { super(msg); }
}
