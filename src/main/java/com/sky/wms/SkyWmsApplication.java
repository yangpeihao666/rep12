package com.sky.wms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 餐饮集团仓储作业 WMS 启动类（端口 8087）。
 * 定位：管库位与作业——库位主数据/入库上架/波次拣货复核打包集货/移库补货盘点/效期 FEFO/绩效；
 * 不管库存账成本（ERP）、不管配送（TMS，集货完成发 COLLECTION_COMPLETED 交接）、
 * 不管订货需求（订货系统 outbound-events 入站生成出库单）。
 * demo profile 时 MyBatis 不装配，WmsMapper 由内存仓储实现（见 InMemoryWmsMapper）。
 */
@SpringBootApplication
@EnableScheduling // Outbox 发布器需要定时任务
public class SkyWmsApplication {
    public static void main(String[] args) {
        SpringApplication.run(SkyWmsApplication.class, args);
    }
}
