package org.example.session11_exercise01.config;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.baggage.propagation.W3CBaggagePropagator;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.TextMapPropagator;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Collection;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Khoi tao truc tiep OpenTelemetry SDK thay cho cau hinh mac dinh cua Spring Boot
 * de kiem soat Batch Span Processor (non-blocking + drop-on-overflow):
 *
 *   span ket thuc -> offer() vao hang doi BOUNDED (maxQueueSize)
 *                  -> thread background day batch moi scheduleDelay
 *                  -> OTLP HTTP export toi Langfuse (Authorization: Basic ...)
 *
 * Hang doi DAY => offer() that bai => SPAN BI DROP (khong bao gio block luong nghiep vu).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RikkeiPayTracingProperties.class)
public class OtelTracingConfig {

    private static final Logger log = LoggerFactory.getLogger(OtelTracingConfig.class);

    @Bean
    public OtlpHttpSpanExporter otlpHttpSpanExporter(RikkeiPayTracingProperties props) {
        RikkeiPayTracingProperties.Otlp otlp = props.otlp();
        OtlpHttpSpanExporter exporter = OtlpHttpSpanExporter.builder()
                .setEndpoint(otlp.endpoint())
                .addHeader("Authorization", otlp.authHeader())
                .setTimeout(otlp.connectTimeout() != null ? otlp.connectTimeout() : java.time.Duration.ofSeconds(10))
                .build();
        log.info("[RikkeiPay Tracing] OTLP exporter da tao -> endpoint='{}', Authorization=Basic ***, timeout={}s",
                otlp.endpoint(),
                otlp.connectTimeout() != null ? otlp.connectTimeout().toSeconds() : 10);
        return exporter;
    }

    @Bean
    public SpanProcessor batchSpanProcessor(OtlpHttpSpanExporter otlpHttpSpanExporter,
                                           RikkeiPayTracingProperties props) {
        RikkeiPayTracingProperties.Batch b = props.batchSpanProcessor();
        if (b.maxExportBatchSize() > b.maxQueueSize()) {
            throw new IllegalStateException(
                    "max-export-batch-size (" + b.maxExportBatchSize()
                            + ") phai <= max-queue-size (" + b.maxQueueSize() + ")");
        }
        SpanProcessor processor = BatchSpanProcessor.builder(new LoggingSpanExporter(otlpHttpSpanExporter))
                .setMaxQueueSize(b.maxQueueSize())                       // hang doi bounded trong RAM
                .setScheduleDelay(b.scheduleDelay())                     // chu ky day batch
                .setMaxExportBatchSize(b.maxExportBatchSize())           // kich thuoc moi dot
                .setExporterTimeout(b.exportTimeout())                   // timeout tung lan export
                .build();
        log.info("[RikkeiPay Tracing] BatchSpanProcessor NON-BLOCKING: maxQueueSize={}, scheduleDelay={}, "
                        + "maxExportBatchSize={}, exportTimeout={} | che do tran hang doi = DROP SPAN",
                b.maxQueueSize(), b.scheduleDelay(), b.maxExportBatchSize(), b.exportTimeout());
        return processor;
    }

    @Bean
    public SdkTracerProvider sdkTracerProvider(SpanProcessor batchSpanProcessor,
                                               RikkeiPayTracingProperties props) {
        Resource resource = Resource.getDefault().merge(Resource.builder()
                .put("service.name", props.serviceName() != null ? props.serviceName() : "rikkeipay-assistant")
                .put("service.namespace", "rikkeipay")
                .put("deployment.environment", "dev")
                .build());
        return SdkTracerProvider.builder()
                .setResource(resource)
                .addSpanProcessor(batchSpanProcessor)
                .setSampler(Sampler.parentBased(Sampler.alwaysOn())) // sampling.probability = 1.0
                .build();
    }

    @Bean
    public OpenTelemetry openTelemetry(SdkTracerProvider sdkTracerProvider) {
        log.info("[RikkeiPay Tracing] OpenTelemetry SDK khoi tao xong (propagators: W3C TraceContext + Baggage)");
        return OpenTelemetrySdk.builder()
                .setTracerProvider(sdkTracerProvider)
                .setPropagators(io.opentelemetry.context.ContextPropagators.create(
                        TextMapPropagator.composite(
                                W3CTraceContextPropagator.getInstance(),
                                W3CBaggagePropagator.getInstance())))
                .build();
    }

    /**
     * Trang tri quanh OTLP exporter de ghi log minh chung ket qua export:
     * thanh cong / that bai / so span bi drop. Khong lam thay doi hanh vi SDK.
     */
    static final class LoggingSpanExporter implements SpanExporter {

        private static final Logger logger = LoggerFactory.getLogger(LoggingSpanExporter.class);
        private static final AtomicLong totalExported = new AtomicLong();
        private static final AtomicLong totalFailed = new AtomicLong();

        private final SpanExporter delegate;

        LoggingSpanExporter(SpanExporter delegate) {
            this.delegate = delegate;
        }

        @Override
        public CompletableResultCode export(Collection<SpanData> spans) {
            int size = spans.size();
            long startNanos = System.nanoTime();
            CompletableResultCode result = delegate.export(spans);
            result.whenComplete(() -> {
                long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                if (result.isSuccess()) {
                    long total = totalExported.addAndGet(size);
                    logger.info("[OTLP->Langfuse] Export OK: {} spans trong {} ms (tong cong: {} spans)",
                            size, millis, total);
                } else {
                    long failed = totalFailed.addAndGet(size);
                    logger.warn("[OTLP->Langfuse] Export THAT BAI sau {} ms - {} span se duoc thu lai/boi bo "
                            + "theo retry cua SDK (tong lo cu: {}). UNG DUNG VAN CHAY BINH THUONG (non-blocking).",
                            millis, size, failed);
                }
            });
            return result;
        }

        @Override
        public CompletableResultCode flush() {
            return delegate.flush();
        }

        @Override
        public CompletableResultCode shutdown() {
            return delegate.shutdown();
        }
    }
}
