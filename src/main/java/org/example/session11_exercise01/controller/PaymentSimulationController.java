package org.example.session11_exercise01.controller;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Mo phong luong giao dich ngan hang RikkeiPay de sinh trace/span gui sang Langfuse.
 * Cac span con (validate -> debit -> notify) duoc tao bang OpenTelemetry API,
 * traceId tra ve client de doi chieu tren Langfuse UI.
 */
@RestController
@RequestMapping("/api/payments")
public class PaymentSimulationController {

    private final Tracer tracer;

    public PaymentSimulationController(OpenTelemetry openTelemetry) {
        this.tracer = openTelemetry.getTracer("rikkeipay-payment", "1.0.0");
    }

    @GetMapping("/{amount}")
    public Map<String, Object> processPayment(@PathVariable long amount) {
        String txId = "TX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        Span validate = tracer.spanBuilder("payment.validate")
                .setAttribute("tx.id", txId)
                .setAttribute("tx.amount", amount)
                .startSpan();
        try {
            simulateLatency(20);
        } finally {
            validate.end();
        }

        Span debit = tracer.spanBuilder("payment.debit-account")
                .setAttribute("tx.id", txId)
                .setAttribute("tx.channel", "mobile-app")
                .startSpan();
        try {
            simulateLatency(30);
        } finally {
            debit.end();
        }

        Span notify = tracer.spanBuilder("payment.notify-core-banking")
                .setAttribute("tx.id", txId)
                .startSpan();
        try {
            simulateLatency(10);
        } finally {
            notify.end();
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transactionId", txId);
        body.put("amount", amount);
        body.put("status", "SUCCESS");
        body.put("traceId", Span.current().getSpanContext().getTraceId());
        return body;
    }

    private static void simulateLatency(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
