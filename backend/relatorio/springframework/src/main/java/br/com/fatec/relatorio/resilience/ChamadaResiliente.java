package br.com.fatec.relatorio.resilience;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.AmqpIOException;
import org.springframework.amqp.AmqpTimeoutException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * RETRY (retentativas) para os pontos críticos de integração:
 *   - chamadas REST a outros microsserviços (RestTemplate);
 *   - publicação de eventos no RabbitMQ.
 *
 * Usa o RetryTemplate do Spring Framework 7 (org.springframework.core.retry),
 * configurado em ResilienceConfig com backoff exponencial
 * (1s, 2s, 4s... limitado a 10s - valores em application.yml / variáveis).
 *
 * O QUE É TENTADO DE NOVO (falha temporária):
 *   - ResourceAccessException  -> sem conexão / timeout / DNS;
 *   - 502, 503, 504            -> serviço do Render acordando ou reiniciando;
 *   - erros de conexão/IO/timeout do RabbitMQ.
 *
 * O QUE NÃO É TENTADO DE NOVO (retentar não adianta):
 *   - 4xx (404 produto inexistente, 409 estoque insuficiente...) - regra de negócio;
 *   - 500 em chamada NÃO idempotente (ex.: baixar estoque): se o servidor chegou a
 *     processar, tentar de novo poderia baixar o estoque duas vezes.
 *
 * Quando as tentativas acabam: lança ServicoIndisponivelException (HTTP 503).
 */
@Component
public class ChamadaResiliente {

    private static final Logger log = LoggerFactory.getLogger(ChamadaResiliente.class);

    private final RetryTemplate retryTemplate;

    public ChamadaResiliente(@Qualifier("retryTemplateIntegracao") RetryTemplate retryTemplate) {
        this.retryTemplate = retryTemplate;
    }

    /**
     * @param operacao     nome da operação, só para o log
     * @param idempotente  true se repetir a chamada não causa efeito duplicado (GET, por ex.)
     * @param chamada      a chamada em si
     */
    public <T> T executar(String operacao, boolean idempotente, Supplier<T> chamada) {
        AtomicInteger tentativa = new AtomicInteger();
        try {
            return retryTemplate.execute(() -> {
                int numero = tentativa.incrementAndGet();
                try {
                    return traduzir(idempotente, chamada);
                } catch (RuntimeException ex) {
                    if (ehTemporaria(ex)) {
                        log.warn("[retry] {} - tentativa {} falhou: {}", operacao, numero, ex.getMessage());
                    }
                    throw ex;
                }
            });
        } catch (RetryException ex) {
            Throwable causa = ex.getCause();
            if (causa instanceof RuntimeException erro && !ehTemporaria(erro)) {
                throw erro; // erro de negócio (4xx etc.): segue como era, sem virar 503
            }
            log.error("[retry] {} - tentativas esgotadas ({}): {}", operacao, tentativa.get(),
                    causa == null ? ex.getMessage() : causa.getMessage());
            throw new ServicoIndisponivelException(
                    "Serviço indisponível no momento (" + operacao + "). Tente novamente em instantes.", causa);
        }
    }

    /** Converte 502/503/504 (e qualquer 5xx, se idempotente) em falha temporária. */
    private <T> T traduzir(boolean idempotente, Supplier<T> chamada) {
        try {
            return chamada.get();
        } catch (HttpServerErrorException ex) {
            int status = ex.getStatusCode().value();
            boolean gatewayRuim = status == 502 || status == 503 || status == 504;
            if (gatewayRuim || idempotente) {
                throw new FalhaTemporariaException("HTTP " + status + " do serviço remoto", ex);
            }
            throw ex;
        }
    }

    /** Usado pela política de retry (ResilienceConfig) e pelo log. */
    public static boolean ehTemporaria(Throwable ex) {
        return ex instanceof ResourceAccessException
                || ex instanceof FalhaTemporariaException
                || ex instanceof AmqpConnectException
                || ex instanceof AmqpIOException
                || ex instanceof AmqpTimeoutException;
    }
}
