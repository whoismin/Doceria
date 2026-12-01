package br.com.fatec.relatorio.resilience;

/**
 * Lançada quando TODAS as tentativas (Retry) se esgotaram. Vira HTTP 503
 * (Service Unavailable) para quem chamou, em vez de um 500 genérico.
 */
public class ServicoIndisponivelException extends RuntimeException {

    public ServicoIndisponivelException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
