package br.com.fatec.fretec.security;

import br.com.fatec.fretec.entity.User;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * Só GERA o token. A validação (assinatura, expiração, role) é feita
 * no API Gateway, que usa a mesma chave secreta.
 */
@Component
public class JwtSecurity {
    private static final long EXP = 30L * 60 * 1000; // 30 minutos

    // Segredo vem da variável de ambiente JWT_SECRET (mesmo valor do gateway).
    // Nunca fica no código-fonte. Mínimo de 32 caracteres para HS256.
    private final SecretKey key;

    public JwtSecurity(@Value("${app.jwt.secret}") String secret) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    // Expõe o tempo de expiração em segundos, usado para o maxAge do cookie
    public long getExpirationSeconds() {
        return EXP / 1000;
    }

    public String generateToken(User user) {
        Date date = new Date();
        return Jwts.builder()
                .subject(user.username())
                // roles simples: "ADMIN" / "USER"
                .claim("roles", user.roles().stream().map(Enum::name).toList())
                .issuedAt(date)
                .expiration(new Date(date.getTime() + EXP))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }
}
