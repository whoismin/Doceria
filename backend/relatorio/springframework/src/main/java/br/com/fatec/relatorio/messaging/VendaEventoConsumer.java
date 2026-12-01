package br.com.fatec.relatorio.messaging;

import br.com.fatec.relatorio.usecase.RegistrarVendaUseCase;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class VendaEventoConsumer {

    private final RegistrarVendaUseCase registrarVendaUseCase;
    private final ConsumidorResiliente consumidor;
    private final String fila;

    public VendaEventoConsumer(
            RegistrarVendaUseCase registrarVendaUseCase,
            ConsumidorResiliente consumidor,
            @Value("${event.venda.queue}") String fila) {
        this.registrarVendaUseCase = registrarVendaUseCase;
        this.consumidor = consumidor;
        this.fila = fila;
    }

    @RabbitListener(queues = "${event.venda.queue}")
    public void receberEvento(VendaEventoRecebido evento) {
        // Chega um evento quando a venda é criada (PENDENTE) e outro a cada mudança de status.
        // RETRY: se gravar falhar, tenta de novo (backoff) e, esgotando, manda para a DLQ.
        consumidor.processar(fila, evento, () ->
                registrarVendaUseCase.executar(evento.getVendaId(), evento.getValorTotal(), evento.getStatus()));
        System.out.println("[relatorio] Pedido " + evento.getVendaId() + " -> " + evento.getStatus()
                + " (R$ " + evento.getValorTotal() + ")");
    }
}
