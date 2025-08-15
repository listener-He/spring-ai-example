package cn.hehouhui.example.rag.config;

import io.micrometer.tracing.Tracer;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.exporter.zipkin.ZipkinSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.tracing.ConditionalOnEnabledTracing;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 链路追踪配置类
 * 配置OpenTelemetry和Zipkin进行分布式追踪
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Configuration
@ConditionalOnEnabledTracing
public class TracingConfiguration {

    @Value("${management.tracing.zipkin.endpoint:http://localhost:9411/api/v2/spans}")
    private String zipkinEndpoint;

    @Value("${spring.application.name:rag-application}")
    private String serviceName;

    /**
     * 配置Zipkin Span导出器
     */
    @Bean
    public ZipkinSpanExporter zipkinSpanExporter() {
        return ZipkinSpanExporter.builder()
                .setEndpoint(zipkinEndpoint)
                .build();
    }

    /**
     * 配置OpenTelemetry SDK
     */
    @Bean
    public OpenTelemetry openTelemetry(ZipkinSpanExporter zipkinSpanExporter) {
        return OpenTelemetrySdk.builder()
                .setTracerProvider(
                        SdkTracerProvider.builder()
                                .addSpanProcessor(BatchSpanProcessor.builder(zipkinSpanExporter).build())
                                .setResource(io.opentelemetry.sdk.resources.Resource.getDefault()
                                        .merge(io.opentelemetry.sdk.resources.Resource.builder()
                                                .put(io.opentelemetry.semconv.ResourceAttributes.SERVICE_NAME, serviceName)
                                                .build()))
                                .build())
                .setPropagators(ContextPropagators.create(
                        W3CTraceContextPropagator.getInstance()))
                .build();
    }

    /**
     * 自定义追踪拦截器，用于RAG操作的追踪
     */
    @Bean
    public RagTracingInterceptor ragTracingInterceptor(Tracer tracer) {
        return new RagTracingInterceptor(tracer);
    }

    /**
     * RAG追踪拦截器实现
     */
    public static class RagTracingInterceptor {
        private final Tracer tracer;

        public RagTracingInterceptor(Tracer tracer) {
            this.tracer = tracer;
        }

        /**
         * 追踪查询处理
         */
        public <T> T traceQuery(String operationName, java.util.function.Supplier<T> operation) {
            var span = tracer.nextSpan()
                    .name("rag." + operationName)
                    .tag("component", "rag")
                    .start();
            
            try (Tracer.SpanInScope ws = tracer.withSpan(span)) {
                return operation.get();
            } catch (Exception e) {
                span.tag("error", e.getMessage());
                throw e;
            } finally {
                span.end();
            }
        }

        /**
         * 追踪文档检索
         */
        public <T> T traceRetrieval(String query, java.util.function.Supplier<T> operation) {
            var span = tracer.nextSpan()
                    .name("rag.document.retrieval")
                    .tag("component", "rag")
                    .tag("query", query)
                    .start();
            
            try (Tracer.SpanInScope ws = tracer.withSpan(span)) {
                T result = operation.get();
                if (result instanceof java.util.Collection<?> collection) {
                    span.tag("documents.count", String.valueOf(collection.size()));
                }
                return result;
            } catch (Exception e) {
                span.tag("error", e.getMessage());
                throw e;
            } finally {
                span.end();
            }
        }

        /**
         * 追踪AI模型调用
         */
        public <T> T traceModelCall(String modelName, java.util.function.Supplier<T> operation) {
            var span = tracer.nextSpan()
                    .name("rag.model.call")
                    .tag("component", "rag")
                    .tag("model.name", modelName)
                    .start();
            
            try (Tracer.SpanInScope ws = tracer.withSpan(span)) {
                return operation.get();
            } catch (Exception e) {
                span.tag("error", e.getMessage());
                throw e;
            } finally {
                span.end();
            }
        }
    }
}