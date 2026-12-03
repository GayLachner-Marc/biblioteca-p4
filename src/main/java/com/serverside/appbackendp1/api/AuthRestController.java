package com.serverside.appbackendp1.api;

import com.serverside.appbackendp1.security.JwtService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Login de la API: devuelve el mismo JWT que la web, para usarlo en la cabecera Authorization: Bearer. */
@RestController
@RequestMapping("/api/auth")
public class AuthRestController {

    public record Credenciales(String email, String password) {}

    public record Token(String token, String tipo, long expiraEn) {}

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthRestController(AuthenticationConfiguration configuracion, JwtService jwtService) throws Exception {
        this.authenticationManager = configuracion.getAuthenticationManager();
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    @Operation(summary = "Inicia sesión con email y contraseña y devuelve un JWT (1 h)")
    public ResponseEntity<?> login(@RequestBody Credenciales credenciales) {
        try {
            var auth = authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                    credenciales.email(), credenciales.password()));
            return ResponseEntity.ok(new Token(jwtService.token(auth), "Bearer", JwtService.DURACION.toSeconds()));
        } catch (AuthenticationException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Credenciales incorrectas"));
        }
    }
}
