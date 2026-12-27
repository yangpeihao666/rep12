package com.sky.wms.mapper;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * demo profile 内存仓储：无 Oracle 冒烟/前端联调，重启即重置为种子（见 DemoSeed）。
 * 与 MyBatis 注解 Mapper 同接口，服务层无感知；行复制进出，防外部引用改坏仓储。
 */
@Component
@Profile("demo")
public class InMemoryWmsMapper implements WmsMapper {

    private final Map<String, List<Map<String, Object>>> tables = new ConcurrentHashMap<>();
    private final AtomicLong idSeq = new AtomicLong(1000);

    public InMemoryWmsMapper() { DemoSeed.seed(this); }
    /** 单测用：不带种子。 */
    public InMemoryWmsMapper(boolean seed) { if (seed) DemoSeed.seed(this); }

    @Override public long nextId() { return idSeq.incrementAndGet(); }

    private List<Map<String, Object>> table(String name) {
        return tables.computeIfAbsent(name, k -> Collections.synchronizedList(new ArrayList<>()));
    }
    private List<Map<String, Object>> list(String name) {
        List<Map<String, Object>> out = new ArrayList<>();
        synchronized (table(name)) {
            for (Map<String, Object> r : table(name)) out.add(new LinkedHashMap<>(r));
        }
        out.sort(Comparator.comparingLong(r -> ((Number) r.get("id")).longValue()));
        return out;
    }
    private int insert(String name, Map<String, Object> m) {
        table(name).add(new LinkedHashMap<>(m));
        return 1;
    }
    private int update(String name, Map<String, Object> m) {
        synchronized (table(name)) {
            for (int i = 0; i < table(name).size(); i++) {
                if (Objects.equals(((Number) table(name).get(i).get("id")).longValue(),
                        ((Number) m.get("id")).longValue())) {
                    table(name).set(i, new LinkedHashMap<>(m));
                    return 1;
                }
            }
        }
        return 0;
    }
    private int delete(String name, long id) {
        synchronized (table(name)) {
            return table(name).removeIf(r -> ((Number) r.get("id")).longValue() == id) ? 1 : 0;
        }
    }

    @Override public List<Map<String, Object>> listUser() { return list("wms_user"); }
    @Override public int insertUser(Map<String, Object> m) { return insert("wms_user", m); }
    @Override public int updateUser(Map<String, Object> m) { return update("wms_user", m); }
    @Override public int deleteUser(long id) { return delete("wms_user", id); }

    @Override public List<Map<String, Object>> listLocation() { return list("wms_location"); }
    @Override public int insertLocation(Map<String, Object> m) { return insert("wms_location", m); }
    @Override public int updateLocation(Map<String, Object> m) { return update("wms_location", m); }
    @Override public int deleteLocation(long id) { return delete("wms_location", id); }

    @Override public List<Map<String, Object>> listContainer() { return list("wms_container"); }
    @Override public int insertContainer(Map<String, Object> m) { return insert("wms_container", m); }
    @Override public int updateContainer(Map<String, Object> m) { return update("wms_container", m); }
    @Override public int deleteContainer(long id) { return delete("wms_container", id); }

    @Override public List<Map<String, Object>> listStock() { return list("wms_stock"); }
    @Override public int insertStock(Map<String, Object> m) { return insert("wms_stock", m); }
    @Override public int updateStock(Map<String, Object> m) { return update("wms_stock", m); }
    @Override public int deleteStock(long id) { return delete("wms_stock", id); }

    @Override public List<Map<String, Object>> listInboundOrder() { return list("wms_inbound_order"); }
    @Override public int insertInboundOrder(Map<String, Object> m) { return insert("wms_inbound_order", m); }
    @Override public int updateInboundOrder(Map<String, Object> m) { return update("wms_inbound_order", m); }
    @Override public int deleteInboundOrder(long id) { return delete("wms_inbound_order", id); }

    @Override public List<Map<String, Object>> listInboundLine() { return list("wms_inbound_line"); }
    @Override public int insertInboundLine(Map<String, Object> m) { return insert("wms_inbound_line", m); }
    @Override public int updateInboundLine(Map<String, Object> m) { return update("wms_inbound_line", m); }
    @Override public int deleteInboundLine(long id) { return delete("wms_inbound_line", id); }

    @Override public List<Map<String, Object>> listOutboundOrder() { return list("wms_outbound_order"); }
    @Override public int insertOutboundOrder(Map<String, Object> m) { return insert("wms_outbound_order", m); }
    @Override public int updateOutboundOrder(Map<String, Object> m) { return update("wms_outbound_order", m); }
    @Override public int deleteOutboundOrder(long id) { return delete("wms_outbound_order", id); }

    @Override public List<Map<String, Object>> listOutboundLine() { return list("wms_outbound_line"); }
    @Override public int insertOutboundLine(Map<String, Object> m) { return insert("wms_outbound_line", m); }
    @Override public int updateOutboundLine(Map<String, Object> m) { return update("wms_outbound_line", m); }
    @Override public int deleteOutboundLine(long id) { return delete("wms_outbound_line", id); }

    @Override public List<Map<String, Object>> listWave() { return list("wms_wave"); }
    @Override public int insertWave(Map<String, Object> m) { return insert("wms_wave", m); }
    @Override public int updateWave(Map<String, Object> m) { return update("wms_wave", m); }
    @Override public int deleteWave(long id) { return delete("wms_wave", id); }

    @Override public List<Map<String, Object>> listTask() { return list("wms_task"); }
    @Override public int insertTask(Map<String, Object> m) { return insert("wms_task", m); }
    @Override public int updateTask(Map<String, Object> m) { return update("wms_task", m); }
    @Override public int deleteTask(long id) { return delete("wms_task", id); }

    @Override public List<Map<String, Object>> listStocktake() { return list("wms_stocktake"); }
    @Override public int insertStocktake(Map<String, Object> m) { return insert("wms_stocktake", m); }
    @Override public int updateStocktake(Map<String, Object> m) { return update("wms_stocktake", m); }
    @Override public int deleteStocktake(long id) { return delete("wms_stocktake", id); }

    @Override public List<Map<String, Object>> listStocktakeLine() { return list("wms_stocktake_line"); }
    @Override public int insertStocktakeLine(Map<String, Object> m) { return insert("wms_stocktake_line", m); }
    @Override public int updateStocktakeLine(Map<String, Object> m) { return update("wms_stocktake_line", m); }
    @Override public int deleteStocktakeLine(long id) { return delete("wms_stocktake_line", id); }

    @Override public List<Map<String, Object>> listOutbox() { return list("wms_outbox"); }
    @Override public int insertOutbox(Map<String, Object> m) { return insert("wms_outbox", m); }
    @Override public int updateOutbox(Map<String, Object> m) { return update("wms_outbox", m); }
    @Override public int deleteOutbox(long id) { return delete("wms_outbox", id); }

    @Override public List<Map<String, Object>> listProcessedEvent() { return list("wms_processed_event"); }
    @Override public int insertProcessedEvent(Map<String, Object> m) { return insert("wms_processed_event", m); }
    @Override public int updateProcessedEvent(Map<String, Object> m) { return update("wms_processed_event", m); }
    @Override public int deleteProcessedEvent(long id) { return delete("wms_processed_event", id); }

    @Override public List<Map<String, Object>> listExceptionQueue() { return list("wms_exception_queue"); }
    @Override public int insertExceptionQueue(Map<String, Object> m) { return insert("wms_exception_queue", m); }
    @Override public int updateExceptionQueue(Map<String, Object> m) { return update("wms_exception_queue", m); }
    @Override public int deleteExceptionQueue(long id) { return delete("wms_exception_queue", id); }

}
