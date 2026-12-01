package br.com.fatec.relatorio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.restclient.RestTemplateBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

@SpringBootApplication
public class RelatorioApplication {
    public static void main(String[] args) {
        SpringApplication.run(RelatorioApplication.class, args);
    }

    @Bean
    public RestTemplate restTemplate(
            RestTemplateBuilder builder,
            @Value("${resilience.http.connect-timeout-ms:5000}") long connectTimeoutMs,
            @Value("${resilience.http.read-timeout-ms:15000}") long readTimeoutMs) {
        // Timeouts: sem eles uma chamada travada nunca falha e o Retry nunca age.
        return builder
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .readTimeout(Duration.ofMillis(readTimeoutMs))
                .build();
    }
}