package com.sky.wms.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 仓储作业系统自定义配置（application.yml 的 sky.wms.*），密钥只从环境变量注入。 */
@Data
@Component
@ConfigurationProperties(prefix = "sky.wms")
public class WmsProperties {
    private Jwt jwt = new Jwt();
    private Oidc oidc = new Oidc();
    private Kafka kafka = new Kafka();
    private Ops ops = new Ops();
    private AdminBootstrap adminBootstrap = new AdminBootstrap();

    @Data public static class Jwt {
        private String secret;
        private long ttlMillis = 7200000L;
    }
    @Data public static class Oidc {
        /** 默认关：关时只认本地 JWT；开启后与本地账密并行。 */
        private boolean enabled = false;
        /** Keycloak issuer，例 http://localhost:8180/auth/realms/sky-group；开启时必填。 */
        private String issuerUri;
        private String jwksUri;
        private String clientId = "wms";
        /** 期望 aud；为空不校验，配 audience mapper 后再收紧。 */
        private String audience;
    }
    @Data public static class Kafka {
        /** 默认关：关时不装配消费者，Outbox 只落库不发送。 */
        private boolean enabled = false;
        /** 出站 wms-events：PUTAWAY_COMPLETED/PICKING_COMPLETED/STOCKTAKE_DIFF/
         *  BATCH_FROZEN/BATCH_UNFROZEN/COLLECTION_COMPLETED。 */
        private String wmsTopic = "wms-events";
        /** 入站（八系统现有事件，不再用自创 inbound/outbound-events）：
         *  ERP inventory-events 的 PURCHASE_RECEIVED、MES production-events 的
         *  WORK_ORDER_COMPLETED 生成入库任务；订货 requisition-events 的
         *  REQUISITION_APPROVED 生成出库波次指令；ERP supplier-events 的
         *  ASN_CREATED 生成收货预告/预约。无关事件忽略不进异常。 */
        private String inventoryTopic = "inventory-events";
        private String productionTopic = "production-events";
        private String requisitionTopic = "requisition-events";
        private String supplierTopic = "supplier-events";
        /** 旧入站 topic（兼容保留，不再订阅）。 */
        private String inboundTopic = "inbound-events";
        private String outboundTopic = "outbound-events";
        /** Outbox 单批发布上限/死信阈值/退避基数与封顶（秒）。 */
        private int outboxBatchSize = 100;
        private int outboxMaxRetry = 8;
        private long outboxBackoffBaseSeconds = 10L;
        private long outboxBackoffCapSeconds = 600L;
        /** 集成异常自动重试批量上限与最大自动重试次数。 */
        private int exceptionRetryBatchSize = 50;
        private int exceptionMaxAutoRetry = 5;
    }
    @Data public static class Ops {
        /** 单波订单上限（同线路+时段超限拆波）。 */
        private int waveMaxOrders = 10;
        /** 效期预警提前天数。 */
        private int expiryWarnDays = 7;
        /** 整箱拣货阈值（件）：达到走整箱任务，否则拆零。 */
        private int wholeCaseThreshold = 24;
        /** 本仓编码（作业事件 warehouseCode，ERP 按仓库 code 映射）。 */
        private String warehouseCode = "WH-CENTRAL";
    }
    @Data public static class AdminBootstrap {
        private String username;
        private String password;
    }
}
