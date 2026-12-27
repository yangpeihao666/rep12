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
        /** 出站 wms-events：PUTAWAY_COMPLETED/PICKING_COMPLETED/STOCKTAKE_DIFF/BATCH_FROZEN/COLLECTION_COMPLETED。 */
        private String wmsTopic = "wms-events";
        /** 入站 inbound-events：ERP 采购到货 / MES 完工入库指令 -> 入库单。 */
        private String inboundTopic = "inbound-events";
        /** 入站 outbound-events：订货出库指令 -> 出库单（待组波）。 */
        private String outboundTopic = "outbound-events";
    }
    @Data public static class Ops {
        /** 单波订单上限（同线路+时段超限拆波）。 */
        private int waveMaxOrders = 10;
        /** 效期预警提前天数。 */
        private int expiryWarnDays = 7;
        /** 整箱拣货阈值（件）：达到走整箱任务，否则拆零。 */
        private int wholeCaseThreshold = 24;
    }
    @Data public static class AdminBootstrap {
        private String username;
        private String password;
    }
}
