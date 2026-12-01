package br.com.fatec.relatorio.client;

import br.com.fatec.relatorio.gateway.CatalogoGateway;
import br.com.fatec.relatorio.resilience.ChamadaResiliente;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class GestaoCatalogoClient implements CatalogoGateway {

    private final RestTemplate restTemplate;
    private final ChamadaResiliente resiliente;
    private final String gestaoBaseUrl;

    public GestaoCatalogoClient(
            RestTemplate restTemplate,
            ChamadaResiliente resiliente,
            @Value("${service.gestao.url}") String gestaoBaseUrl) {
        this.restTemplate = restTemplate;
        this.resiliente = resiliente;
        this.gestaoBaseUrl = gestaoBaseUrl;
    }

    @Override
    public long contarProdutosAtivos() {
        // RETRY: GET é idempotente, então qualquer 5xx/timeout/conexão recusada é repetido.
        Long count = resiliente.executar("contar-produtos-ativos", true, () -> restTemplate.getForObject(
                gestaoBaseUrl + "/fatec/gestao/v1/produto/count-ativos", Long.class));
        return count == null ? 0 : count;
    }
}
