-- =====================================================================
-- 餐饮集团仓储作业 WMS 建库脚本（Oracle 19c+/21c，兼容 XE/Free）
-- 定位：仓内作业域（库位/批次位置/入库上架/波次拣货/盘点/效期冻结）；
-- 库存账与成本归 ERP（消费 wms-events 记账/冻结），出仓配送归 TMS
-- （集货完成 COLLECTION_COMPLETED 契约声明，见 docs/设计说明.md §8）。
-- 用法：以应用用户连接后整脚本执行。id 统一取 seq_wms_id（种子占用 1..999）。
-- 表名/列名与后端注解 Mapper（WmsMapper）对齐；日期存字符串
-- yyyy-MM-dd[ HH:mm:ss]（与 Mapper 口径一致）。演示账号见种子段注释，
-- 上线前必须改密或删除。
-- =====================================================================
CREATE SEQUENCE seq_wms_id START WITH 1000 INCREMENT BY 1 NOCACHE;

-- 系统用户：role=ADMIN 仓储管理员/OPERATOR 作业员/VIEWER 只读
CREATE TABLE wms_user (
    id NUMBER(19) NOT NULL,
    username VARCHAR2(128),
    password_hash VARCHAR2(255),
    display_name VARCHAR2(128),
    role VARCHAR2(32),
    status NUMBER(10),
    CONSTRAINT pk_wms_user PRIMARY KEY (id),
    CONSTRAINT uk_wms_user UNIQUE (username)
);
COMMENT ON TABLE wms_user IS '系统用户 role=ADMIN/OPERATOR/VIEWER，OIDC 有效角色=本地与令牌交集';

-- 库位：编码 温区前缀+巷道-货架-层-位，如 A01-03-2-1/C01-01-1-1/F01-01-1-1
CREATE TABLE wms_location (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(64),
    warehouse VARCHAR2(64),
    zone VARCHAR2(32),
    aisle VARCHAR2(16),
    rack VARCHAR2(16),
    level_no NUMBER(10),
    position_no NUMBER(10),
    capacity_qty NUMBER(18,4),
    load_kg NUMBER(18,4),
    used_qty NUMBER(18,4),
    status VARCHAR2(32),
    abc_class VARCHAR2(8),
    turnover_zone VARCHAR2(16),
    pos_x NUMBER(18,4),
    pos_y NUMBER(18,4),
    CONSTRAINT pk_wms_location PRIMARY KEY (id),
    CONSTRAINT uk_wms_location UNIQUE (code)
);
COMMENT ON TABLE wms_location IS '库位 温区AMBIENT/CHILLED/FROZEN abc_class=A/B/C turnover_zone=FAST/SLOW pos_x/pos_y路径坐标';

-- 容器（托盘/周转箱/箱标）
CREATE TABLE wms_container (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(64),
    type VARCHAR2(32),
    status VARCHAR2(32),
    location_code VARCHAR2(64),
    sku_code VARCHAR2(64),
    qty NUMBER(18,4),
    CONSTRAINT pk_wms_container PRIMARY KEY (id),
    CONSTRAINT uk_wms_container UNIQUE (code)
);
COMMENT ON TABLE wms_container IS '容器 托盘/周转箱，集货箱标核对用';

-- 批次位置：同一批次可分布多库位；可用量=qty-frozen_qty
-- sku_code 映射 ERP 物料 external_item_code（回退物料 code）
CREATE TABLE wms_stock (
    id NUMBER(19) NOT NULL,
    sku_code VARCHAR2(64),
    sku_name VARCHAR2(256),
    batch_no VARCHAR2(64),
    expiry_date VARCHAR2(19),
    location_code VARCHAR2(64),
    zone VARCHAR2(32),
    qty NUMBER(18,4),
    frozen_qty NUMBER(18,4),
    abc_class VARCHAR2(8),
    temp_zone VARCHAR2(16),
    CONSTRAINT pk_wms_stock PRIMARY KEY (id)
);
CREATE INDEX idx_wms_stock_sku_batch ON wms_stock (sku_code, batch_no);
CREATE INDEX idx_wms_stock_location ON wms_stock (location_code);
CREATE INDEX idx_wms_stock_expiry ON wms_stock (expiry_date);
COMMENT ON TABLE wms_stock IS '批次位置 FEFO按expiry_date升序分配，过期/冻结量不可分配';

-- 入库单：PENDING->RECEIVED->PUTAWAYING->COMPLETED，越库 CROSS_DOCK
CREATE TABLE wms_inbound_order (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(64),
    source_type VARCHAR2(32),
    source_ref VARCHAR2(128),
    supplier VARCHAR2(256),
    status VARCHAR2(32),
    cross_dock NUMBER(1),
    created_at VARCHAR2(19),
    received_at VARCHAR2(19),
    CONSTRAINT pk_wms_inbound_order PRIMARY KEY (id),
    CONSTRAINT uk_wms_inbound_order UNIQUE (code)
);
COMMENT ON TABLE wms_inbound_order IS '入库单 source_type=PURCHASE/MES/TRANSFER/RETURN cross_dock=1越库直转集货';

CREATE TABLE wms_inbound_line (
    id NUMBER(19) NOT NULL,
    order_id NUMBER(19),
    sku_code VARCHAR2(64),
    sku_name VARCHAR2(256),
    qty NUMBER(18,4),
    received_qty NUMBER(18,4),
    batch_no VARCHAR2(64),
    expiry_date VARCHAR2(19),
    temp_zone VARCHAR2(16),
    qc_status VARCHAR2(32),
    recommended_location VARCHAR2(64),
    putaway_qty NUMBER(18,4),
    abc_class VARCHAR2(8),
    CONSTRAINT pk_wms_inbound_line PRIMARY KEY (id)
);
CREATE INDEX idx_wms_inbound_line_order ON wms_inbound_line (order_id);
COMMENT ON TABLE wms_inbound_line IS '入库明细 qc_status质检结果 recommended_location上架推荐库位';

-- 出库单：PENDING->WAVED->PICKING->PICKED->PACKED->HANDED_OVER
CREATE TABLE wms_outbound_order (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(64),
    store_code VARCHAR2(64),
    store_name VARCHAR2(256),
    route_code VARCHAR2(64),
    time_slot VARCHAR2(32),
    status VARCHAR2(32),
    wave_id NUMBER(19),
    created_at VARCHAR2(19),
    packed_at VARCHAR2(19),
    handed_over_at VARCHAR2(19),
    CONSTRAINT pk_wms_outbound_order PRIMARY KEY (id),
    CONSTRAINT uk_wms_outbound_order UNIQUE (code)
);
COMMENT ON TABLE wms_outbound_order IS '出库单 route_code+time_slot波次分组键 store_code对齐订货门店编码';

CREATE TABLE wms_outbound_line (
    id NUMBER(19) NOT NULL,
    order_id NUMBER(19),
    sku_code VARCHAR2(64),
    sku_name VARCHAR2(256),
    qty NUMBER(18,4),
    picked_qty NUMBER(18,4),
    pick_type VARCHAR2(32),
    temp_zone VARCHAR2(16),
    CONSTRAINT pk_wms_outbound_line PRIMARY KEY (id)
);
CREATE INDEX idx_wms_outbound_line_order ON wms_outbound_line (order_id);
COMMENT ON TABLE wms_outbound_line IS '出库明细 pick_type=整箱/拆零';

-- 波次：CREATED->RELEASED->PICKING->COMPLETED
CREATE TABLE wms_wave (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(64),
    route_code VARCHAR2(64),
    time_slot VARCHAR2(32),
    status VARCHAR2(32),
    order_count NUMBER(10),
    task_count NUMBER(10),
    created_at VARCHAR2(19),
    released_at VARCHAR2(19),
    completed_at VARCHAR2(19),
    CONSTRAINT pk_wms_wave PRIMARY KEY (id),
    CONSTRAINT uk_wms_wave UNIQUE (code)
);
COMMENT ON TABLE wms_wave IS '波次 同线路同时段组波，单波订单数上限WMS_WAVE_MAX_ORDERS';

-- 作业任务：PUTAWAY 上架/PICK 拣货/MOVE 移库/REPLENISH 补货等
-- PENDING->IN_PROGRESS->DONE/SHORTAGE，path_seq 为拣货路径顺序
CREATE TABLE wms_task (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(64),
    type VARCHAR2(32),
    status VARCHAR2(32),
    sku_code VARCHAR2(64),
    sku_name VARCHAR2(256),
    qty NUMBER(18,4),
    done_qty NUMBER(18,4),
    from_location VARCHAR2(64),
    to_location VARCHAR2(64),
    batch_no VARCHAR2(64),
    expiry_date VARCHAR2(19),
    ref_type VARCHAR2(32),
    ref_id NUMBER(19),
    assignee VARCHAR2(128),
    path_seq NUMBER(10),
    scan_code VARCHAR2(128),
    created_at VARCHAR2(19),
    done_at VARCHAR2(19),
    remark VARCHAR2(512),
    CONSTRAINT pk_wms_task PRIMARY KEY (id),
    CONSTRAINT uk_wms_task UNIQUE (code)
);
CREATE INDEX idx_wms_task_status ON wms_task (status, type);
COMMENT ON TABLE wms_task IS '作业任务 SHORTAGE缺货待补货/调整 scan_code扫码校验';

-- 盘点单：CREATED->COUNTING->PENDING_APPROVAL->APPROVED/REJECTED
CREATE TABLE wms_stocktake (
    id NUMBER(19) NOT NULL,
    code VARCHAR2(64),
    type VARCHAR2(32),
    status VARCHAR2(32),
    scope_zone VARCHAR2(32),
    created_at VARCHAR2(19),
    approved_by VARCHAR2(128),
    approved_at VARCHAR2(19),
    CONSTRAINT pk_wms_stocktake PRIMARY KEY (id),
    CONSTRAINT uk_wms_stocktake UNIQUE (code)
);
COMMENT ON TABLE wms_stocktake IS '盘点单 type=全仓/分区/循环，审批通过才发STOCKTAKE_DIFF调账';

CREATE TABLE wms_stocktake_line (
    id NUMBER(19) NOT NULL,
    stocktake_id NUMBER(19),
    location_code VARCHAR2(64),
    sku_code VARCHAR2(64),
    batch_no VARCHAR2(64),
    book_qty NUMBER(18,4),
    counted_qty NUMBER(18,4),
    diff_qty NUMBER(18,4),
    status VARCHAR2(32),
    CONSTRAINT pk_wms_stocktake_line PRIMARY KEY (id)
);
CREATE INDEX idx_wms_stocktake_line_order ON wms_stocktake_line (stocktake_id);
COMMENT ON TABLE wms_stocktake_line IS '盘点明细 diff_qty=counted_qty-book_qty 带符号';

-- Outbox 发件箱：wms-events 先落表再发布（PUTAWAY_COMPLETED/
-- PICKING_COMPLETED/STOCKTAKE_DIFF/BATCH_FROZEN/COLLECTION_COMPLETED）
CREATE TABLE wms_outbox (
    id NUMBER(19) NOT NULL,
    event_id VARCHAR2(128),
    topic VARCHAR2(128),
    event_type VARCHAR2(64),
    payload CLOB,
    status VARCHAR2(32),
    retry_count NUMBER(10),
    created_at VARCHAR2(19),
    sent_at VARCHAR2(19),
    CONSTRAINT pk_wms_outbox PRIMARY KEY (id),
    CONSTRAINT uk_wms_outbox_event UNIQUE (event_id)
);
CREATE INDEX idx_wms_outbox_status ON wms_outbox (status);
COMMENT ON TABLE wms_outbox IS 'Outbox发件箱 status=PENDING/SENT/FAILED 下游按event_id幂等';

-- 入站事件幂等登记
CREATE TABLE wms_processed_event (
    id NUMBER(19) NOT NULL,
    event_id VARCHAR2(128),
    topic VARCHAR2(128),
    event_type VARCHAR2(64),
    processed_at VARCHAR2(19),
    CONSTRAINT pk_wms_processed_event PRIMARY KEY (id),
    CONSTRAINT uk_wms_processed_event UNIQUE (event_id)
);
COMMENT ON TABLE wms_processed_event IS '入站事件幂等登记 event_id唯一约束防重复处理';

-- 集成异常队列：失败事件可重试重放，不静默丢弃
CREATE TABLE wms_exception_queue (
    id NUMBER(19) NOT NULL,
    event_id VARCHAR2(128),
    topic VARCHAR2(128),
    event_type VARCHAR2(64),
    payload CLOB,
    error VARCHAR2(2000),
    status VARCHAR2(32),
    retry_count NUMBER(10),
    created_at VARCHAR2(19),
    CONSTRAINT pk_wms_exception_queue PRIMARY KEY (id)
);
CREATE INDEX idx_wms_exception_status ON wms_exception_queue (status);
COMMENT ON TABLE wms_exception_queue IS '集成异常队列 status=OPEN/RESOLVED 补齐映射/库存后重试';

-- =====================================================================
-- 种子要点（演示数据；完整相对日期种子见 demo profile DemoSeed，
-- Oracle 模式按需执行本段，上线前删除演示用户并改密）
-- =====================================================================
-- 演示用户 admin/operator/viewer 口令 Wms@123456（PBKDF2 哈希由应用
-- 种子/管理员初始化写入，此处不写明文哈希；首次启动可用
-- WMS_ADMIN_USERNAME/WMS_ADMIN_PASSWORD 初始化管理员）。
-- 统一登录演示须预置同名本地档案：warehouse.admin(ADMIN)/
-- operator(OPERATOR)/executive(VIEWER，待 OIDC 映射补 executive-readonly)。

-- 库位种子要点：三温区各若干，编码与坐标供上架推荐/路径优化演示
INSERT INTO wms_location (id, code, warehouse, zone, aisle, rack, level_no, position_no, capacity_qty, load_kg, used_qty, status, abc_class, turnover_zone, pos_x, pos_y)
VALUES (1, 'A01-01-1-1', 'WH-CENTRAL', 'AMBIENT', '01', '01', 1, 1, 500, 1000, 0, 'AVAILABLE', 'A', 'FAST', 10, 10);
INSERT INTO wms_location (id, code, warehouse, zone, aisle, rack, level_no, position_no, capacity_qty, load_kg, used_qty, status, abc_class, turnover_zone, pos_x, pos_y)
VALUES (2, 'A01-01-1-2', 'WH-CENTRAL', 'AMBIENT', '01', '01', 1, 2, 500, 1000, 0, 'AVAILABLE', 'A', 'FAST', 10, 20);
INSERT INTO wms_location (id, code, warehouse, zone, aisle, rack, level_no, position_no, capacity_qty, load_kg, used_qty, status, abc_class, turnover_zone, pos_x, pos_y)
VALUES (3, 'C01-01-1-1', 'WH-CENTRAL', 'CHILLED', '01', '01', 1, 1, 300, 500, 0, 'AVAILABLE', 'A', 'FAST', 30, 10);
INSERT INTO wms_location (id, code, warehouse, zone, aisle, rack, level_no, position_no, capacity_qty, load_kg, used_qty, status, abc_class, turnover_zone, pos_x, pos_y)
VALUES (4, 'F01-01-1-1', 'WH-CENTRAL', 'FROZEN', '01', '01', 1, 1, 300, 800, 0, 'AVAILABLE', 'A', 'FAST', 50, 10);

-- 批次位置种子要点：expiry_date 用相对日期（执行时替换），含临期/过期样本
-- INSERT INTO wms_stock (id, sku_code, sku_name, batch_no, expiry_date, location_code, zone, qty, frozen_qty, abc_class, temp_zone)
-- VALUES (11, 'SKU-RICE', '东北大米10kg', 'B<生产日>', '<到期日+160天>', 'A01-01-1-1', 'AMBIENT', 120, 0, 'A', 'AMBIENT');
-- INSERT INTO wms_stock (...) VALUES (12, 'SKU-MILK', '鲜牛奶1L', ..., '<到期日+3天>', 'C01-01-1-1', 'CHILLED', 100, 0, 'A', 'CHILLED'); -- 临期预警样本
-- INSERT INTO wms_stock (...) VALUES (13, 'SKU-DUMPLING', '速冻水饺', ..., '<到期日-1天>', 'F01-01-1-1', 'FROZEN', 30, 0, 'C', 'FROZEN'); -- 过期冻结样本
-- 注意：sku_code 须与 ERP external_item_code 对齐后跨系统事件才记账，
-- 未对齐时 ERP 进 ITEM_NOT_MAPPED 异常队列（见设计说明遗留）。

COMMIT;
