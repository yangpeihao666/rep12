-- 餐饮集团仓储作业 WMS Oracle 建表（prod 用；demo profile 走内存仓储不需执行）。
-- 日期列存 VARCHAR2 字符串 yyyy-MM-dd[ HH:mm:ss]，与 Map 行契约直对（同 TMS 口径）。
-- 演示账号 admin/operator/viewer 口令 Wms@123456 上线必改：种子只在 demo 内存仓储，
-- prod 首次管理员走 WMS_ADMIN_USERNAME/WMS_ADMIN_PASSWORD 环境变量初始化（AdminBootstrap）。
CREATE SEQUENCE seq_wms_id START WITH 1000 INCREMENT BY 1;

CREATE TABLE wms_user (
    id NUMBER(19) PRIMARY KEY,
    username VARCHAR2(128),
    password_hash VARCHAR2(512),
    display_name VARCHAR2(128),
    role VARCHAR2(128),
    status VARCHAR2(128)
);
CREATE TABLE wms_location (
    id NUMBER(19) PRIMARY KEY,
    code VARCHAR2(128),
    warehouse VARCHAR2(128),
    zone VARCHAR2(128),
    aisle NUMBER(19),
    rack NUMBER(19),
    level_no NUMBER(19),
    position_no NUMBER(19),
    capacity_qty NUMBER(19),
    load_kg NUMBER(19),
    used_qty NUMBER(19),
    status VARCHAR2(128),
    abc_class VARCHAR2(128),
    turnover_zone VARCHAR2(128),
    pos_x NUMBER(19),
    pos_y NUMBER(19)
);
CREATE TABLE wms_container (
    id NUMBER(19) PRIMARY KEY,
    code VARCHAR2(128),
    type VARCHAR2(128),
    status VARCHAR2(128),
    location_code VARCHAR2(128),
    sku_code VARCHAR2(128),
    qty NUMBER(19)
);
CREATE TABLE wms_stock (
    id NUMBER(19) PRIMARY KEY,
    sku_code VARCHAR2(128),
    sku_name VARCHAR2(128),
    batch_no VARCHAR2(128),
    expiry_date VARCHAR2(32),
    location_code VARCHAR2(128),
    zone VARCHAR2(128),
    qty NUMBER(19),
    frozen_qty NUMBER(19),
    abc_class VARCHAR2(128),
    temp_zone VARCHAR2(128)
);
CREATE TABLE wms_inbound_order (
    id NUMBER(19) PRIMARY KEY,
    code VARCHAR2(128),
    source_type VARCHAR2(128),
    source_ref VARCHAR2(128),
    supplier VARCHAR2(128),
    status VARCHAR2(128),
    cross_dock NUMBER(19),
    created_at VARCHAR2(32),
    received_at VARCHAR2(32)
);
CREATE TABLE wms_inbound_line (
    id NUMBER(19) PRIMARY KEY,
    order_id NUMBER(19),
    sku_code VARCHAR2(128),
    sku_name VARCHAR2(128),
    qty NUMBER(19),
    received_qty NUMBER(19),
    batch_no VARCHAR2(128),
    expiry_date VARCHAR2(32),
    temp_zone VARCHAR2(128),
    qc_status VARCHAR2(128),
    recommended_location VARCHAR2(128),
    putaway_qty NUMBER(19),
    abc_class VARCHAR2(128)
);
CREATE TABLE wms_outbound_order (
    id NUMBER(19) PRIMARY KEY,
    code VARCHAR2(128),
    store_code VARCHAR2(128),
    store_name VARCHAR2(128),
    route_code VARCHAR2(128),
    time_slot VARCHAR2(128),
    status VARCHAR2(128),
    wave_id NUMBER(19),
    created_at VARCHAR2(32),
    packed_at VARCHAR2(32),
    handed_over_at VARCHAR2(32)
);
CREATE TABLE wms_outbound_line (
    id NUMBER(19) PRIMARY KEY,
    order_id NUMBER(19),
    sku_code VARCHAR2(128),
    sku_name VARCHAR2(128),
    qty NUMBER(19),
    picked_qty NUMBER(19),
    pick_type VARCHAR2(128),
    temp_zone VARCHAR2(128)
);
CREATE TABLE wms_wave (
    id NUMBER(19) PRIMARY KEY,
    code VARCHAR2(128),
    route_code VARCHAR2(128),
    time_slot VARCHAR2(128),
    status VARCHAR2(128),
    order_count NUMBER(19),
    task_count NUMBER(19),
    created_at VARCHAR2(32),
    released_at VARCHAR2(32),
    completed_at VARCHAR2(32)
);
CREATE TABLE wms_task (
    id NUMBER(19) PRIMARY KEY,
    code VARCHAR2(128),
    type VARCHAR2(128),
    status VARCHAR2(128),
    sku_code VARCHAR2(128),
    sku_name VARCHAR2(128),
    qty NUMBER(19),
    done_qty NUMBER(19),
    from_location VARCHAR2(128),
    to_location VARCHAR2(128),
    batch_no VARCHAR2(128),
    expiry_date VARCHAR2(32),
    ref_type VARCHAR2(128),
    ref_id NUMBER(19),
    assignee VARCHAR2(128),
    path_seq NUMBER(19),
    scan_code VARCHAR2(128),
    created_at VARCHAR2(32),
    done_at VARCHAR2(32),
    remark VARCHAR2(512)
);
CREATE TABLE wms_stocktake (
    id NUMBER(19) PRIMARY KEY,
    code VARCHAR2(128),
    type VARCHAR2(128),
    status VARCHAR2(128),
    scope_zone VARCHAR2(128),
    created_at VARCHAR2(32),
    approved_by VARCHAR2(128),
    approved_at VARCHAR2(32)
);
CREATE TABLE wms_stocktake_line (
    id NUMBER(19) PRIMARY KEY,
    stocktake_id NUMBER(19),
    location_code VARCHAR2(128),
    sku_code VARCHAR2(128),
    batch_no VARCHAR2(128),
    book_qty NUMBER(19),
    counted_qty NUMBER(19),
    diff_qty NUMBER(19),
    status VARCHAR2(128)
);
CREATE TABLE wms_outbox (
    id NUMBER(19) PRIMARY KEY,
    event_id VARCHAR2(128),
    topic VARCHAR2(128),
    event_type VARCHAR2(128),
    payload CLOB,
    status VARCHAR2(128),
    retry_count NUMBER(19),
    created_at VARCHAR2(32),
    sent_at VARCHAR2(32)
);
CREATE TABLE wms_processed_event (
    id NUMBER(19) PRIMARY KEY,
    event_id VARCHAR2(128),
    topic VARCHAR2(128),
    event_type VARCHAR2(128),
    processed_at VARCHAR2(32)
);
CREATE TABLE wms_exception_queue (
    id NUMBER(19) PRIMARY KEY,
    event_id VARCHAR2(128),
    topic VARCHAR2(128),
    event_type VARCHAR2(128),
    payload CLOB,
    error VARCHAR2(1024),
    status VARCHAR2(128),
    retry_count NUMBER(19),
    created_at VARCHAR2(32)
);
CREATE UNIQUE INDEX uk_wms_user_name ON wms_user(username);
CREATE UNIQUE INDEX uk_wms_location_code ON wms_location(code);
CREATE UNIQUE INDEX uk_wms_outbox_event ON wms_outbox(event_id);
CREATE UNIQUE INDEX uk_wms_processed_event ON wms_processed_event(event_id);
CREATE INDEX idx_wms_stock_sku ON wms_stock(sku_code, expiry_date);
CREATE INDEX idx_wms_task_status ON wms_task(status, type);
