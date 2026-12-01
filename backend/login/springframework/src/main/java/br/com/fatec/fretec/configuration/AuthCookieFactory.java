package br.com.fatec.fretec.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Fabrica ÚNICA do cookie de sessão (access_token). Antes, o mesmo bloco de
 * ResponseCookie estava copiado no login, no cadastro e no logout.
 *
 * COMO O COOKIE FUNCIONA NO DUCKDUCKGO (e Safari, Firefox, Brave...)
 * ------------------------------------------------------------------
 * Front (Vercel) e API (Render) ficam em domínios diferentes. Um cookie que
 * a API manda para um domínio diferente do site é "de terceiros" e esses
 * navegadores bloqueiam (o DuckDuckGo bloqueia por padrão).
 *
 * A solução principal está no front: a Vercel repassa /api/* para o gateway
 * (frontend/api/[...path].ts), então o navegador só fala com UM domínio e o
 * cookie vira "de primeira parte" - funciona em qualquer navegador, com
 * SameSite=Lax.
 *
 * Variáveis de ambiente (ver README):
 *   COOKIE_SECURE      true em produção (HTTPS). false só em http://localhost.
 *   COOKIE_SAMESITE    Lax (padrão, via proxy da Vercel) | None | Strict.
 *                      "None" só se o front chamar o gateway DIRETO (outro
 *                      domínio) - aí o cookie é de terceiros e depende do
 *                      navegador aceitar.
 *   COOKIE_PARTITIONED true adiciona o atributo Partitioned (CHIPS), útil
 *                      apenas com SameSite=None no modo direto (Chrome/Edge).
 */
@Component
public class AuthCookieFactory {

    public static final String ACCESS_TOKEN_COOKIE = "access_token";

    private final boolean secure;
    private final String sameSite;
    private final boolean partitioned;

    public AuthCookieFactory(
            @Value("${app.cookie.secure:false}") boolean secure,
            @Value("${app.cookie.same-site:Lax}") String sameSite,
            @Value("${app.cookie.partitioned:false}") boolean partitioned) {
        this.secure = secure;
        this.sameSite = sameSite;
        this.partitioned = partitioned;
    }

    /** Cookie de sessão com o JWT. */
    public ResponseCookie criar(String token, long maxAgeSeconds) {
        return construir(token, maxAgeSeconds);
    }

    /** Cookie vazio e expirado: faz o navegador apagar a sessão. */
    public ResponseCookie expirar() {
        return construir("", 0);
    }

    private ResponseCookie construir(String valor, long maxAgeSeconds) {
        // SameSite=None exige Secure; sem HTTPS o navegador descarta o cookie.
        boolean secureEfetivo = secure || "None".equalsIgnoreCase(sameSite);
        return ResponseCookie.from(ACCESS_TOKEN_COOKIE, valor)
                .httpOnly(true)
                .secure(secureEfetivo)
                .sameSite(sameSite)
                .partitioned(partitioned && secureEfetivo)
                .path("/")
                .maxAge(maxAgeSeconds)
                .build();
    }
}
