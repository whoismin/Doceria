package br.com.fatec.relatorio.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * RETRY NA LEITURA DAS FILAS DO RABBITMQ.
 *
 * Todo @RabbitListener do relatorio-service processa a mensagem por aqui:
 *
 *   1. executa o processamento (ex.: gravar o pedido no banco);
 *   2. se falhar (banco ocupado, erro transitório...), espera e TENTA DE NOVO
 *      com backoff exponencial (1s, 2s, 4s - ver ResilienceConfig);
 *   3. se esgotar as tentativas, NÃO perde a mensagem: publica na fila de
 *      mensagens mortas (DLQ, "<fila>.dlq") com o motivo no header "x-erro".
 *      Dá para reprocessá-la depois pelo painel do RabbitMQ.
 *
 * Sem isso, uma exceção no listener faria o Spring devolver a mensagem à fila
 * em loop infinito (ou descartá-la, dependendo da configuração).
 *
 * Observação: o backoff bloqueia a thread do consumidor durante a espera -
 * aceitável aqui (1 consumidor por fila, atraso de poucos segundos).
 */
@Component
public class ConsumidorResiliente {

    private static final Logger log = LoggerFactory.getLogger(ConsumidorResiliente.class);

    private final RetryTemplate retryTemplate;
    private final RabbitTemplate rabbitTemplate;
    private final String deadLetterExchange;

    public ConsumidorResiliente(
            @Qualifier("retryTemplateConsumidor") RetryTemplate retryTemplate,
            RabbitTemplate rabbitTemplate,
            @Value("${event.dead-letter.exchange}") String deadLetterExchange) {
        this.retryTemplate = retryTemplate;
        this.rabbitTemplate = rabbitTemplate;
        this.deadLetterExchange = deadLetterExchange;
    }

    /**
     * @param fila    nome da fila de origem (a DLQ é "<fila>.dlq")
     * @param evento  mensagem recebida (reenviada à DLQ se tudo falhar)
     * @param acao    processamento da mensagem
     */
    public void processar(String fila, Object evento, Runnable acao) {
        AtomicInteger tentativa = new AtomicInteger();
        try {
            retryTemplate.execute(() -> {
                int numero = tentativa.incrementAndGet();
                try {
                    acao.run();
                    return null;
                } catch (RuntimeException ex) {
                    log.warn("[retry] fila {} - tentativa {} falhou: {}", fila, numero, ex.getMessage());
                    throw ex;
                }
            });
        } catch (RetryException ex) {
            Throwable causa = ex.getCause() == null ? ex : ex.getCause();
            log.error("[retry] fila {} - tentativas esgotadas ({}). Enviando para {}.dlq: {}",
                    fila, tentativa.get(), fila, causa.getMessage());
            rabbitTemplate.convertAndSend(deadLetterExchange, fila + ".dlq", evento, mensagem -> {
                mensagem.getMessageProperties().setHeader("x-erro", String.valueOf(causa));
                return mensagem;
            });
        }
    }
}
