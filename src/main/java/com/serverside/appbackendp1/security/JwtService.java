package com.serverside.appbackendp1.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Sesión sin estado: al iniciar sesión se firma un JWT (HS256) con el email y los roles
 * y se guarda en una cookie HttpOnly; en cada petición se valida firma y caducidad.
 */
@Service
public class JwtService {

    public static final String COOKIE = "BIBLIOTECA_JWT";
    public static final Duration DURACION = Duration.ofHours(1);

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final boolean cookieSegura;

    public JwtService(@Value("${app.jwt.secret:}") String secreto,
                      @Value("${app.jwt.cookie-secure:false}") boolean cookieSegura) {
        byte[] bytes = secreto.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("Define JWT_SECRET (app.jwt.secret) con al menos 32 bytes");
        }
        SecretKey clave = new SecretKeySpec(bytes, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(clave));
        this.decoder = NimbusJwtDecoder.withSecretKey(clave).macAlgorithm(MacAlgorithm.HS256).build();
        this.cookieSegura = cookieSegura;
    }

    String firmar(String email, List<String> authorities, Instant emitido) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(email)
                .claim("roles", authorities)
                .issuedAt(emitido)
                .expiresAt(emitido.plus(DURACION))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    public String token(Authentication auth) {
        List<String> roles = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        return firmar(auth.getName(), roles, Instant.now());
    }

    /** Mismo decodificador (firma + caducidad) para la API con cabecera Authorization: Bearer. */
    public JwtDecoder decoder() {
        return decoder;
    }

    public ResponseCookie cookie(Authentication auth) {
        return ResponseCookie.from(COOKIE, token(auth))
                .httpOnly(true).secure(cookieSegura).sameSite("Lax").path("/").maxAge(DURACION).build();
    }

    /** Devuelve la autenticación del token, o null si la firma o la caducidad no son válidas. */
    public Authentication leer(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            List<String> roles = jwt.getClaimAsStringList("roles");
            List<SimpleGrantedAuthority> authorities = roles == null ? List.of()
                    : roles.stream().map(SimpleGrantedAuthority::new).toList();
            return UsernamePasswordAuthenticationToken.authenticated(jwt.getSubject(), null, authorities);
        } catch (JwtException e) {
            return null;
        }
    }
}
