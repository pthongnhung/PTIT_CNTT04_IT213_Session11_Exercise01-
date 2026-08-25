package org.example.session11_exercise01.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Cau hinh OTel exporter -> Langfuse, doc tu application.yml nhom
 * "rikkeipay.observability". Chua tham so Batch Span Processor phong thu chong nghe.
 */
@ConfigurationProperties(prefix = "rikkeipay.observability")
public record RikkeiPayTracingProperties(
        String serviceName,
        Otlp otlp,
        Batch batchSpanProcessor) {

    public record Otlp(
            String endpoint,
            String authHeader,
            Duration connectTimeout) {
    }

    /**
     * @param maxQueueSize        kich thuoc hang doi RAM (so span toi da)
     * @param scheduleDelay       khoang trieu giua hai dot export batch
     * @param maxExportBatchSize  so luong span moi dot export
     * @param exportTimeout       timeout cho mot lan export
     */
    public record Batch(
            int maxQueueSize,
            Duration scheduleDelay,
            int maxExportBatchSize,
            Duration exportTimeout) {
    }
}
