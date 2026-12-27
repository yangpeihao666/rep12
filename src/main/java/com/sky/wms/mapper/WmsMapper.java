package com.sky.wms.mapper;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * 仓储作业注解式 Mapper（单接口聚合各表 CRUD，同 TMS/HR 口径；本文件由表定义生成，勿手改字段）。
 * 行以 Map<String,Object> 返回，列别名即 API camelCase 字段名；日期存字符串 yyyy-MM-dd[ HH:mm:ss]。
 * demo profile 时由 InMemoryWmsMapper 内存实现（注解被忽略），服务层不变；id 统一 seq_wms_id。
 * 列表全表返回、服务层过滤聚合（演示规模；生产应按仓/状态/日期加 WHERE 与索引）。
 */
public interface WmsMapper {

    @Select("SELECT seq_wms_id.NEXTVAL FROM DUAL")
    long nextId();


    @Select("SELECT id AS \"id\", username AS \"username\", password_hash AS \"passwordHash\", display_name AS \"displayName\", role AS \"role\", status AS \"status\" FROM wms_user ORDER BY id")
    List<Map<String, Object>> listUser();
    @Insert("INSERT INTO wms_user (id, username, password_hash, display_name, role, status) VALUES (#{m.id}, #{m.username}, #{m.passwordHash}, #{m.displayName}, #{m.role}, #{m.status})")
    int insertUser(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_user SET username=#{m.username}, password_hash=#{m.passwordHash}, display_name=#{m.displayName}, role=#{m.role}, status=#{m.status} WHERE id=#{m.id}")
    int updateUser(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_user WHERE id=#{id}")
    int deleteUser(@Param("id") long id);


    @Select("SELECT id AS \"id\", code AS \"code\", warehouse AS \"warehouse\", zone AS \"zone\", aisle AS \"aisle\", rack AS \"rack\", level_no AS \"levelNo\", position_no AS \"positionNo\", capacity_qty AS \"capacityQty\", load_kg AS \"loadKg\", used_qty AS \"usedQty\", status AS \"status\", abc_class AS \"abcClass\", turnover_zone AS \"turnoverZone\", pos_x AS \"posX\", pos_y AS \"posY\" FROM wms_location ORDER BY id")
    List<Map<String, Object>> listLocation();
    @Insert("INSERT INTO wms_location (id, code, warehouse, zone, aisle, rack, level_no, position_no, capacity_qty, load_kg, used_qty, status, abc_class, turnover_zone, pos_x, pos_y) VALUES (#{m.id}, #{m.code}, #{m.warehouse}, #{m.zone}, #{m.aisle}, #{m.rack}, #{m.levelNo}, #{m.positionNo}, #{m.capacityQty}, #{m.loadKg}, #{m.usedQty}, #{m.status}, #{m.abcClass}, #{m.turnoverZone}, #{m.posX}, #{m.posY})")
    int insertLocation(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_location SET code=#{m.code}, warehouse=#{m.warehouse}, zone=#{m.zone}, aisle=#{m.aisle}, rack=#{m.rack}, level_no=#{m.levelNo}, position_no=#{m.positionNo}, capacity_qty=#{m.capacityQty}, load_kg=#{m.loadKg}, used_qty=#{m.usedQty}, status=#{m.status}, abc_class=#{m.abcClass}, turnover_zone=#{m.turnoverZone}, pos_x=#{m.posX}, pos_y=#{m.posY} WHERE id=#{m.id}")
    int updateLocation(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_location WHERE id=#{id}")
    int deleteLocation(@Param("id") long id);


    @Select("SELECT id AS \"id\", code AS \"code\", type AS \"type\", status AS \"status\", location_code AS \"locationCode\", sku_code AS \"skuCode\", qty AS \"qty\" FROM wms_container ORDER BY id")
    List<Map<String, Object>> listContainer();
    @Insert("INSERT INTO wms_container (id, code, type, status, location_code, sku_code, qty) VALUES (#{m.id}, #{m.code}, #{m.type}, #{m.status}, #{m.locationCode}, #{m.skuCode}, #{m.qty})")
    int insertContainer(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_container SET code=#{m.code}, type=#{m.type}, status=#{m.status}, location_code=#{m.locationCode}, sku_code=#{m.skuCode}, qty=#{m.qty} WHERE id=#{m.id}")
    int updateContainer(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_container WHERE id=#{id}")
    int deleteContainer(@Param("id") long id);


    @Select("SELECT id AS \"id\", sku_code AS \"skuCode\", sku_name AS \"skuName\", batch_no AS \"batchNo\", expiry_date AS \"expiryDate\", location_code AS \"locationCode\", zone AS \"zone\", qty AS \"qty\", frozen_qty AS \"frozenQty\", abc_class AS \"abcClass\", temp_zone AS \"tempZone\" FROM wms_stock ORDER BY id")
    List<Map<String, Object>> listStock();
    @Insert("INSERT INTO wms_stock (id, sku_code, sku_name, batch_no, expiry_date, location_code, zone, qty, frozen_qty, abc_class, temp_zone) VALUES (#{m.id}, #{m.skuCode}, #{m.skuName}, #{m.batchNo}, #{m.expiryDate}, #{m.locationCode}, #{m.zone}, #{m.qty}, #{m.frozenQty}, #{m.abcClass}, #{m.tempZone})")
    int insertStock(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_stock SET sku_code=#{m.skuCode}, sku_name=#{m.skuName}, batch_no=#{m.batchNo}, expiry_date=#{m.expiryDate}, location_code=#{m.locationCode}, zone=#{m.zone}, qty=#{m.qty}, frozen_qty=#{m.frozenQty}, abc_class=#{m.abcClass}, temp_zone=#{m.tempZone} WHERE id=#{m.id}")
    int updateStock(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_stock WHERE id=#{id}")
    int deleteStock(@Param("id") long id);


    @Select("SELECT id AS \"id\", code AS \"code\", source_type AS \"sourceType\", source_ref AS \"sourceRef\", supplier AS \"supplier\", supplier_code AS \"supplierCode\", po_number AS \"poNumber\", expected_arrival_date AS \"expectedArrivalDate\", warehouse_code AS \"warehouseCode\", status AS \"status\", cross_dock AS \"crossDock\", created_at AS \"createdAt\", received_at AS \"receivedAt\" FROM wms_inbound_order ORDER BY id")
    List<Map<String, Object>> listInboundOrder();
    @Insert("INSERT INTO wms_inbound_order (id, code, source_type, source_ref, supplier, supplier_code, po_number, expected_arrival_date, warehouse_code, status, cross_dock, created_at, received_at) VALUES (#{m.id}, #{m.code}, #{m.sourceType}, #{m.sourceRef}, #{m.supplier}, #{m.supplierCode}, #{m.poNumber}, #{m.expectedArrivalDate}, #{m.warehouseCode}, #{m.status}, #{m.crossDock}, #{m.createdAt}, #{m.receivedAt})")
    int insertInboundOrder(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_inbound_order SET code=#{m.code}, source_type=#{m.sourceType}, source_ref=#{m.sourceRef}, supplier=#{m.supplier}, supplier_code=#{m.supplierCode}, po_number=#{m.poNumber}, expected_arrival_date=#{m.expectedArrivalDate}, warehouse_code=#{m.warehouseCode}, status=#{m.status}, cross_dock=#{m.crossDock}, created_at=#{m.createdAt}, received_at=#{m.receivedAt} WHERE id=#{m.id}")
    int updateInboundOrder(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_inbound_order WHERE id=#{id}")
    int deleteInboundOrder(@Param("id") long id);


    @Select("SELECT id AS \"id\", order_id AS \"orderId\", sku_code AS \"skuCode\", sku_name AS \"skuName\", qty AS \"qty\", received_qty AS \"receivedQty\", batch_no AS \"batchNo\", expiry_date AS \"expiryDate\", temp_zone AS \"tempZone\", qc_status AS \"qcStatus\", recommended_location AS \"recommendedLocation\", putaway_qty AS \"putawayQty\", abc_class AS \"abcClass\" FROM wms_inbound_line ORDER BY id")
    List<Map<String, Object>> listInboundLine();
    @Insert("INSERT INTO wms_inbound_line (id, order_id, sku_code, sku_name, qty, received_qty, batch_no, expiry_date, temp_zone, qc_status, recommended_location, putaway_qty, abc_class) VALUES (#{m.id}, #{m.orderId}, #{m.skuCode}, #{m.skuName}, #{m.qty}, #{m.receivedQty}, #{m.batchNo}, #{m.expiryDate}, #{m.tempZone}, #{m.qcStatus}, #{m.recommendedLocation}, #{m.putawayQty}, #{m.abcClass})")
    int insertInboundLine(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_inbound_line SET order_id=#{m.orderId}, sku_code=#{m.skuCode}, sku_name=#{m.skuName}, qty=#{m.qty}, received_qty=#{m.receivedQty}, batch_no=#{m.batchNo}, expiry_date=#{m.expiryDate}, temp_zone=#{m.tempZone}, qc_status=#{m.qcStatus}, recommended_location=#{m.recommendedLocation}, putaway_qty=#{m.putawayQty}, abc_class=#{m.abcClass} WHERE id=#{m.id}")
    int updateInboundLine(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_inbound_line WHERE id=#{id}")
    int deleteInboundLine(@Param("id") long id);


    @Select("SELECT id AS \"id\", code AS \"code\", store_code AS \"storeCode\", store_name AS \"storeName\", route_code AS \"routeCode\", time_slot AS \"timeSlot\", source_ref AS \"sourceRef\", requisition_number AS \"requisitionNumber\", delivery_date AS \"deliveryDate\", status AS \"status\", wave_id AS \"waveId\", created_at AS \"createdAt\", packed_at AS \"packedAt\", handed_over_at AS \"handedOverAt\" FROM wms_outbound_order ORDER BY id")
    List<Map<String, Object>> listOutboundOrder();
    @Insert("INSERT INTO wms_outbound_order (id, code, store_code, store_name, route_code, time_slot, source_ref, requisition_number, delivery_date, status, wave_id, created_at, packed_at, handed_over_at) VALUES (#{m.id}, #{m.code}, #{m.storeCode}, #{m.storeName}, #{m.routeCode}, #{m.timeSlot}, #{m.sourceRef}, #{m.requisitionNumber}, #{m.deliveryDate}, #{m.status}, #{m.waveId}, #{m.createdAt}, #{m.packedAt}, #{m.handedOverAt})")
    int insertOutboundOrder(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_outbound_order SET code=#{m.code}, store_code=#{m.storeCode}, store_name=#{m.storeName}, route_code=#{m.routeCode}, time_slot=#{m.timeSlot}, source_ref=#{m.sourceRef}, requisition_number=#{m.requisitionNumber}, delivery_date=#{m.deliveryDate}, status=#{m.status}, wave_id=#{m.waveId}, created_at=#{m.createdAt}, packed_at=#{m.packedAt}, handed_over_at=#{m.handedOverAt} WHERE id=#{m.id}")
    int updateOutboundOrder(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_outbound_order WHERE id=#{id}")
    int deleteOutboundOrder(@Param("id") long id);


    @Select("SELECT id AS \"id\", order_id AS \"orderId\", sku_code AS \"skuCode\", sku_name AS \"skuName\", qty AS \"qty\", picked_qty AS \"pickedQty\", pick_type AS \"pickType\", temp_zone AS \"tempZone\" FROM wms_outbound_line ORDER BY id")
    List<Map<String, Object>> listOutboundLine();
    @Insert("INSERT INTO wms_outbound_line (id, order_id, sku_code, sku_name, qty, picked_qty, pick_type, temp_zone) VALUES (#{m.id}, #{m.orderId}, #{m.skuCode}, #{m.skuName}, #{m.qty}, #{m.pickedQty}, #{m.pickType}, #{m.tempZone})")
    int insertOutboundLine(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_outbound_line SET order_id=#{m.orderId}, sku_code=#{m.skuCode}, sku_name=#{m.skuName}, qty=#{m.qty}, picked_qty=#{m.pickedQty}, pick_type=#{m.pickType}, temp_zone=#{m.tempZone} WHERE id=#{m.id}")
    int updateOutboundLine(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_outbound_line WHERE id=#{id}")
    int deleteOutboundLine(@Param("id") long id);


    @Select("SELECT id AS \"id\", code AS \"code\", route_code AS \"routeCode\", time_slot AS \"timeSlot\", status AS \"status\", order_count AS \"orderCount\", task_count AS \"taskCount\", created_at AS \"createdAt\", released_at AS \"releasedAt\", completed_at AS \"completedAt\" FROM wms_wave ORDER BY id")
    List<Map<String, Object>> listWave();
    @Insert("INSERT INTO wms_wave (id, code, route_code, time_slot, status, order_count, task_count, created_at, released_at, completed_at) VALUES (#{m.id}, #{m.code}, #{m.routeCode}, #{m.timeSlot}, #{m.status}, #{m.orderCount}, #{m.taskCount}, #{m.createdAt}, #{m.releasedAt}, #{m.completedAt})")
    int insertWave(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_wave SET code=#{m.code}, route_code=#{m.routeCode}, time_slot=#{m.timeSlot}, status=#{m.status}, order_count=#{m.orderCount}, task_count=#{m.taskCount}, created_at=#{m.createdAt}, released_at=#{m.releasedAt}, completed_at=#{m.completedAt} WHERE id=#{m.id}")
    int updateWave(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_wave WHERE id=#{id}")
    int deleteWave(@Param("id") long id);


    @Select("SELECT id AS \"id\", code AS \"code\", type AS \"type\", status AS \"status\", sku_code AS \"skuCode\", sku_name AS \"skuName\", qty AS \"qty\", done_qty AS \"doneQty\", from_location AS \"fromLocation\", to_location AS \"toLocation\", batch_no AS \"batchNo\", expiry_date AS \"expiryDate\", ref_type AS \"refType\", ref_id AS \"refId\", assignee AS \"assignee\", path_seq AS \"pathSeq\", scan_code AS \"scanCode\", created_at AS \"createdAt\", done_at AS \"doneAt\", remark AS \"remark\" FROM wms_task ORDER BY id")
    List<Map<String, Object>> listTask();
    @Insert("INSERT INTO wms_task (id, code, type, status, sku_code, sku_name, qty, done_qty, from_location, to_location, batch_no, expiry_date, ref_type, ref_id, assignee, path_seq, scan_code, created_at, done_at, remark) VALUES (#{m.id}, #{m.code}, #{m.type}, #{m.status}, #{m.skuCode}, #{m.skuName}, #{m.qty}, #{m.doneQty}, #{m.fromLocation}, #{m.toLocation}, #{m.batchNo}, #{m.expiryDate}, #{m.refType}, #{m.refId}, #{m.assignee}, #{m.pathSeq}, #{m.scanCode}, #{m.createdAt}, #{m.doneAt}, #{m.remark})")
    int insertTask(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_task SET code=#{m.code}, type=#{m.type}, status=#{m.status}, sku_code=#{m.skuCode}, sku_name=#{m.skuName}, qty=#{m.qty}, done_qty=#{m.doneQty}, from_location=#{m.fromLocation}, to_location=#{m.toLocation}, batch_no=#{m.batchNo}, expiry_date=#{m.expiryDate}, ref_type=#{m.refType}, ref_id=#{m.refId}, assignee=#{m.assignee}, path_seq=#{m.pathSeq}, scan_code=#{m.scanCode}, created_at=#{m.createdAt}, done_at=#{m.doneAt}, remark=#{m.remark} WHERE id=#{m.id}")
    int updateTask(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_task WHERE id=#{id}")
    int deleteTask(@Param("id") long id);


    @Select("SELECT id AS \"id\", code AS \"code\", type AS \"type\", status AS \"status\", scope_zone AS \"scopeZone\", created_at AS \"createdAt\", approved_by AS \"approvedBy\", approved_at AS \"approvedAt\" FROM wms_stocktake ORDER BY id")
    List<Map<String, Object>> listStocktake();
    @Insert("INSERT INTO wms_stocktake (id, code, type, status, scope_zone, created_at, approved_by, approved_at) VALUES (#{m.id}, #{m.code}, #{m.type}, #{m.status}, #{m.scopeZone}, #{m.createdAt}, #{m.approvedBy}, #{m.approvedAt})")
    int insertStocktake(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_stocktake SET code=#{m.code}, type=#{m.type}, status=#{m.status}, scope_zone=#{m.scopeZone}, created_at=#{m.createdAt}, approved_by=#{m.approvedBy}, approved_at=#{m.approvedAt} WHERE id=#{m.id}")
    int updateStocktake(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_stocktake WHERE id=#{id}")
    int deleteStocktake(@Param("id") long id);


    @Select("SELECT id AS \"id\", stocktake_id AS \"stocktakeId\", location_code AS \"locationCode\", sku_code AS \"skuCode\", batch_no AS \"batchNo\", book_qty AS \"bookQty\", counted_qty AS \"countedQty\", diff_qty AS \"diffQty\", status AS \"status\" FROM wms_stocktake_line ORDER BY id")
    List<Map<String, Object>> listStocktakeLine();
    @Insert("INSERT INTO wms_stocktake_line (id, stocktake_id, location_code, sku_code, batch_no, book_qty, counted_qty, diff_qty, status) VALUES (#{m.id}, #{m.stocktakeId}, #{m.locationCode}, #{m.skuCode}, #{m.batchNo}, #{m.bookQty}, #{m.countedQty}, #{m.diffQty}, #{m.status})")
    int insertStocktakeLine(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_stocktake_line SET stocktake_id=#{m.stocktakeId}, location_code=#{m.locationCode}, sku_code=#{m.skuCode}, batch_no=#{m.batchNo}, book_qty=#{m.bookQty}, counted_qty=#{m.countedQty}, diff_qty=#{m.diffQty}, status=#{m.status} WHERE id=#{m.id}")
    int updateStocktakeLine(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_stocktake_line WHERE id=#{id}")
    int deleteStocktakeLine(@Param("id") long id);


    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", aggregate_version AS \"aggregateVersion\", payload AS \"payload\", status AS \"status\", retry_count AS \"retryCount\", next_retry_at AS \"nextRetryAt\", last_error AS \"lastError\", created_at AS \"createdAt\", sent_at AS \"sentAt\" FROM wms_outbox ORDER BY id")
    List<Map<String, Object>> listOutbox();
    @Insert("INSERT INTO wms_outbox (id, event_id, topic, event_type, aggregate_id, aggregate_version, payload, status, retry_count, next_retry_at, last_error, created_at, sent_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.aggregateId}, #{m.aggregateVersion}, #{m.payload}, #{m.status}, #{m.retryCount}, #{m.nextRetryAt}, #{m.lastError}, #{m.createdAt}, #{m.sentAt})")
    int insertOutbox(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_outbox SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, aggregate_id=#{m.aggregateId}, aggregate_version=#{m.aggregateVersion}, payload=#{m.payload}, status=#{m.status}, retry_count=#{m.retryCount}, next_retry_at=#{m.nextRetryAt}, last_error=#{m.lastError}, created_at=#{m.createdAt}, sent_at=#{m.sentAt} WHERE id=#{m.id}")
    int updateOutbox(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_outbox WHERE id=#{id}")
    int deleteOutbox(@Param("id") long id);


    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", status AS \"status\", payload AS \"payload\", processed_at AS \"processedAt\" FROM wms_processed_event ORDER BY id")
    List<Map<String, Object>> listProcessedEvent();
    @Insert("INSERT INTO wms_processed_event (id, event_id, topic, event_type, aggregate_id, status, payload, processed_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.aggregateId}, #{m.status}, #{m.payload}, #{m.processedAt})")
    int insertProcessedEvent(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_processed_event SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, aggregate_id=#{m.aggregateId}, status=#{m.status}, payload=#{m.payload}, processed_at=#{m.processedAt} WHERE id=#{m.id}")
    int updateProcessedEvent(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_processed_event WHERE id=#{id}")
    int deleteProcessedEvent(@Param("id") long id);


    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload AS \"payload\", error AS \"error\", status AS \"status\", retry_count AS \"retryCount\", created_at AS \"createdAt\", updated_at AS \"updatedAt\", next_retry_at AS \"nextRetryAt\" FROM wms_exception_queue ORDER BY id")
    List<Map<String, Object>> listExceptionQueue();
    @Insert("INSERT INTO wms_exception_queue (id, event_id, topic, event_type, payload, error, status, retry_count, created_at, updated_at, next_retry_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.payload}, #{m.error}, #{m.status}, #{m.retryCount}, #{m.createdAt}, #{m.updatedAt}, #{m.nextRetryAt})")
    int insertExceptionQueue(@Param("m") Map<String, Object> m);
    @Update("UPDATE wms_exception_queue SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, payload=#{m.payload}, error=#{m.error}, status=#{m.status}, retry_count=#{m.retryCount}, created_at=#{m.createdAt}, updated_at=#{m.updatedAt}, next_retry_at=#{m.nextRetryAt} WHERE id=#{m.id}")
    int updateExceptionQueue(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM wms_exception_queue WHERE id=#{id}")
    int deleteExceptionQueue(@Param("id") long id);

}
