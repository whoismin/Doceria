package br.com.fatec.fretec.controller;

import br.com.fatec.fretec.configuration.AuthCookieFactory;
import br.com.fatec.fretec.controller.adapter.AuthControllerAdapter;
import br.com.fatec.fretec.controller.request.LoginRequest;
import br.com.fatec.fretec.controller.response.AuthClaimsResponse;
import br.com.fatec.fretec.entity.Token;
import br.com.fatec.fretec.entity.User;
import br.com.fatec.fretec.repository.UserRepository;
import br.com.fatec.fretec.security.JwtSecurity;
import br.com.fatec.fretec.security.TokenSecurity;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/fatec/login")
public class AuthController {

    // Nome do cookie HttpOnly onde o JWT é armazenado (definido em AuthCookieFactory)
    public static final String ACCESS_TOKEN_COOKIE = AuthCookieFactory.ACCESS_TOKEN_COOKIE;

    private final TokenSecurity tokenSecurity;
    private final JwtSecurity jwtSecurity;
    private final UserRepository userRepository;
    private final AuthCookieFactory cookieFactory;

    public AuthController(
            TokenSecurity tokenSecurity,
            JwtSecurity jwtSecurity,
            UserRepository userRepository,
            AuthCookieFactory cookieFactory) {
        this.tokenSecurity = tokenSecurity;
        this.jwtSecurity = jwtSecurity;
        this.userRepository = userRepository;
        this.cookieFactory = cookieFactory;
    }

    @ResponseStatus(HttpStatus.OK)
    @PostMapping("/v1/auth")
    public AuthClaimsResponse login(@RequestBody LoginRequest request, HttpServletResponse response) {
        User user = tokenSecurity.autenticar(AuthControllerAdapter.cast(request));
        Token token = tokenSecurity.gerarToken(user);

        ResponseCookie cookie = cookieFactory.criar(token.value(), jwtSecurity.getExpirationSeconds());
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        return new AuthClaimsResponse(
                user.id(),
                user.nome(),
                user.username(),
                user.roles().stream().map(Enum::name).toList());
    }

    @ResponseStatus(HttpStatus.OK)
    @PostMapping("/v1/logout")
    public void logout(HttpServletResponse response) {
        ResponseCookie cookie = cookieFactory.expirar();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @ResponseStatus(HttpStatus.OK)
    @GetMapping("/v1/auth/forget/{username}")
    public String forgetPassword(@PathVariable("username") String username) {
        return "Olá " + username + " enviamos sua senha para o seu email";
    }

    // Devolve os claims do usuário logado usando o cookie já presente na
    // requisição (sem precisar mandar usuário/senha de novo). Usado pelo
    // front pra saber se a sessão ainda é válida ao recarregar a página.
    @ResponseStatus(HttpStatus.OK)
    @GetMapping("/v1/me")
    public AuthClaimsResponse me(@RequestHeader("X-User-Name") String username) {
        // O gateway já validou o cookie e informa o usuário neste header
        User user = userRepository.findByUsername(username);
        return new AuthClaimsResponse(
                user.id(),
                user.nome(),
                user.username(),
                user.roles().stream().map(Enum::name).toList());
    }
}
