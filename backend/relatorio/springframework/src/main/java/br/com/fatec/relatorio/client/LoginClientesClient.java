package br.com.fatec.relatorio.client;

import br.com.fatec.relatorio.gateway.ClientesGateway;
import br.com.fatec.relatorio.resilience.ChamadaResiliente;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class LoginClientesClient implements ClientesGateway {

    private final RestTemplate restTemplate;
    private final ChamadaResiliente resiliente;
    private final String loginBaseUrl;

    public LoginClientesClient(
            RestTemplate restTemplate,
            ChamadaResiliente resiliente,
            @Value("${service.login.url}") String loginBaseUrl) {
        this.restTemplate = restTemplate;
        this.resiliente = resiliente;
        this.loginBaseUrl = loginBaseUrl;
    }

    @Override
    public long contarClientes() {
        // RETRY: GET idempotente (o login-service no Render pode estar acordando).
        Long count = resiliente.executar("contar-clientes", true,
                () -> restTemplate.getForObject(loginBaseUrl + "/fatec/login/v1/user/count", Long.class));
        return count == null ? 0 : count;
    }
}
