package br.com.fatec.gestao.messaging;

import br.com.fatec.gestao.entity.Produto;
import br.com.fatec.gestao.event.ProdutoPublisher;
import br.com.fatec.gestao.resilience.ChamadaResiliente;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ProdutoPublisherImpl implements ProdutoPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final ChamadaResiliente resiliente;
    private final String queue;
    private final String exchange;

    public ProdutoPublisherImpl(
            RabbitTemplate rabbitTemplate,
            ChamadaResiliente resiliente,
            @Value("${event.produto.queue}") String queue,
            @Value("${event.produto.exchange}") String exchange) {
        this.rabbitTemplate = rabbitTemplate;
        this.resiliente = resiliente;
        this.queue = queue;
        this.exchange = exchange;
    }

    @Override
    public void publicarCriacao(Produto produto) {
        ProdutoEvento evento = new ProdutoEvento(produto.id(), produto.nome(), produto.preco(), produto.estoque());
        try {
            // RETRY: se o RabbitMQ Cloud oscilar (conexão/IO/timeout), tenta de novo.
            resiliente.executar("publicar-evento-produto", true, () -> {
                rabbitTemplate.convertAndSend(exchange, queue, evento);
                return null;
            });
        } catch (Exception ex) {
            throw new AmqpRejectAndDontRequeueException(ex);
        }
    }
}
