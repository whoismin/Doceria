package br.com.fatec.relatorio.resilience;

/**
 * Falha TEMPORÁRIA de uma dependência (ex.: 502/503/504 do Render enquanto o
 * serviço "acorda" ou reinicia). É o tipo de erro que vale a pena tentar de novo.
 */
public class FalhaTemporariaException extends RuntimeException {

    public FalhaTemporariaException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
