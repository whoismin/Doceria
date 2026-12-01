package br.com.fatec.relatorio.resilience;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;

import java.time.Duration;

/**
 * Política de Retry (valores em application.yml, sobrescritos por variáveis de
 * ambiente RETRY_MAX_RETRIES, RETRY_DELAY_MS, RETRY_MULTIPLIER, RETRY_MAX_DELAY_MS).
 *
 * maxRetries = 3 significa 1 tentativa inicial + até 3 retentativas.
 * Esperas: 1s -> 2s -> 4s (multiplier 2), nunca passando de maxDelay.
 */
@Configuration
public class ResilienceConfig {

    @Bean("retryTemplateIntegracao")
    public RetryTemplate retryTemplateIntegracao(
            @Value("${resilience.retry.max-retries:3}") long maxRetries,
            @Value("${resilience.retry.delay-ms:1000}") long delayMs,
            @Value("${resilience.retry.multiplier:2.0}") double multiplier,
            @Value("${resilience.retry.max-delay-ms:10000}") long maxDelayMs) {
        RetryPolicy politica = RetryPolicy.builder()
                .predicate(ChamadaResiliente::ehTemporaria)
                .maxRetries(maxRetries)
                .delay(Duration.ofMillis(delayMs))
                .multiplier(multiplier)
                .maxDelay(Duration.ofMillis(maxDelayMs))
                .build();
        return new RetryTemplate(politica);
    }

    /**
     * Retry do CONSUMIDOR do RabbitMQ (ver ConsumidorResiliente). Aqui quase
     * qualquer erro é tentado de novo (ex.: banco ocupado), menos
     * IllegalArgumentException, que indica mensagem inválida: retentar não ajuda.
     */
    @Bean("retryTemplateConsumidor")
    public RetryTemplate retryTemplateConsumidor(
            @Value("${resilience.consumer.max-retries:3}") long maxRetries,
            @Value("${resilience.consumer.delay-ms:1000}") long delayMs,
            @Value("${resilience.consumer.multiplier:2.0}") double multiplier,
            @Value("${resilience.consumer.max-delay-ms:8000}") long maxDelayMs) {
        RetryPolicy politica = RetryPolicy.builder()
                .predicate(erro -> !(erro instanceof IllegalArgumentException))
                .maxRetries(maxRetries)
                .delay(Duration.ofMillis(delayMs))
                .multiplier(multiplier)
                .maxDelay(Duration.ofMillis(maxDelayMs))
                .build();
        return new RetryTemplate(politica);
    }
}
