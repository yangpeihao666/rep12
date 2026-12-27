-- 八系统联动补强增量（存量库与新库在 schema.sql 之后执行一次；Oracle 方言）
-- 统一信封/退避死信/幂等登记状态/ASN 预告/出库来源关联

-- 入库单：ASN 预告（供应商/采购单/预计到货）与仓库编码
ALTER TABLE wms_inbound_order ADD (supplier_code VARCHAR2(64));
ALTER TABLE wms_inbound_order ADD (po_number VARCHAR2(64));
ALTER TABLE wms_inbound_order ADD (expected_arrival_date VARCHAR2(19));
ALTER TABLE wms_inbound_order ADD (warehouse_code VARCHAR2(64));
COMMENT ON COLUMN wms_inbound_order.status IS 'PREORDER(ASN预告)/PENDING/RECEIVED/PUTAWAYING/COMPLETED/CROSS_DOCK';

-- 出库单：订货来源关联（集货事件配送单关联键）
ALTER TABLE wms_outbound_order ADD (source_ref VARCHAR2(128));
ALTER TABLE wms_outbound_order ADD (requisition_number VARCHAR2(128));
ALTER TABLE wms_outbound_order ADD (delivery_date VARCHAR2(19));

-- Outbox：聚合键/版本（分区键=aggregate_id）/退避/死信原因
ALTER TABLE wms_outbox ADD (aggregate_id VARCHAR2(128));
ALTER TABLE wms_outbox ADD (aggregate_version NUMBER(19));
ALTER TABLE wms_outbox ADD (next_retry_at VARCHAR2(32));
ALTER TABLE wms_outbox ADD (last_error VARCHAR2(2000));
COMMENT ON COLUMN wms_outbox.status IS 'PENDING/SENT/FAILED/DEAD(死信待重放)';

-- 入站幂等登记：先登记唯一键再处理，状态机 PROCESSING/PROCESSED/FAILED/IGNORED
ALTER TABLE wms_processed_event ADD (aggregate_id VARCHAR2(128));
ALTER TABLE wms_processed_event ADD (status VARCHAR2(32) DEFAULT 'PROCESSED');
ALTER TABLE wms_processed_event ADD (payload CLOB);

-- 异常队列：自动重试退避
ALTER TABLE wms_exception_queue ADD (updated_at VARCHAR2(19));
ALTER TABLE wms_exception_queue ADD (next_retry_at VARCHAR2(32));
COMMENT ON COLUMN wms_exception_queue.status IS 'OPEN/RESOLVED';
