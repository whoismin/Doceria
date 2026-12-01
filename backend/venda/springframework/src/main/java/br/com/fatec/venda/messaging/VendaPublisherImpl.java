package br.com.fatec.venda.messaging;

import br.com.fatec.venda.entity.Venda;
import br.com.fatec.venda.event.VendaPublisher;
import br.com.fatec.venda.resilience.ChamadaResiliente;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class VendaPublisherImpl implements VendaPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final ChamadaResiliente resiliente;
    private final String queue;
    private final String exchange;

    public VendaPublisherImpl(
            RabbitTemplate rabbitTemplate,
            ChamadaResiliente resiliente,
            @Value("${event.venda.queue}") String queue,
            @Value("${event.venda.exchange}") String exchange) {
        this.rabbitTemplate = rabbitTemplate;
        this.resiliente = resiliente;
        this.queue = queue;
        this.exchange = exchange;
    }

    @Override
    public void publicar(Venda venda) {
        VendaEvento evento = new VendaEvento(
                venda.id(), venda.clienteId(), venda.valorTotal(), venda.status().name(), venda.dataHora());
        try {
            // RETRY: se o RabbitMQ Cloud oscilar (conexão/IO/timeout), tenta de novo.
            resiliente.executar("publicar-evento-venda", true, () -> {
                rabbitTemplate.convertAndSend(exchange, queue, evento);
                return null;
            });
        } catch (Exception ex) {
            throw new AmqpRejectAndDontRequeueException(ex);
        }
    }
}
