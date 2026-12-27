package com.sky.wms.integration;

import com.sky.wms.config.WmsProperties;
import com.sky.wms.service.IntegrationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 集成异常自动重试：每 5 分钟扫 OPEN 异常（批量/上限/退避可配），
 * 补齐主数据后自愈；超上限留人工，避免毒丸无限重放。
 */
@Slf4j
@Component
public class ExceptionRetryJob {
    private final IntegrationService integrationService;
    private final WmsProperties properties;

    public ExceptionRetryJob(IntegrationService integrationService,
                             WmsProperties properties) {
        this.integrationService = integrationService;
        this.properties = properties;
    }

    @Scheduled(fixedDelay = 300000)
    public void autoRetry() {
        try {
            Map<String, Object> summary = integrationService.autoRetryExceptions(
                    properties.getKafka().getExceptionRetryBatchSize(),
                    properties.getKafka().getExceptionMaxAutoRetry(),
                    properties.getKafka().getOutboxBackoffBaseSeconds(),
                    properties.getKafka().getOutboxBackoffCapSeconds());
            if (((Number) summary.get("attempted")).intValue() > 0) {
                log.info("集成异常自动重试：{}", summary);
            }
        } catch (RuntimeException e) {
            log.warn("集成异常自动重试失败：{}", e.getMessage());
        }
    }
}
