package com.serverside.appbackendp1.security;

import com.serverside.appbackendp1.model.Rol;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class JwtSesionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Test
    void elLoginEmiteLaCookieJwtSinCrearSesion() throws Exception {
        crearUsuario("jwt.login@example.com", "Secreta123");

        MvcResult login = mockMvc.perform(formLogin("/login")
                        .user("email", "jwt.login@example.com").password("password", "Secreta123"))
                .andExpect(redirectedUrl("/"))
                .andExpect(cookie().exists(JwtService.COOKIE))
                .andExpect(cookie().httpOnly(JwtService.COOKIE, true))
                .andExpect(cookie().sameSite(JwtService.COOKIE, "Lax"))
                .andExpect(cookie().path(JwtService.COOKIE, "/"))
                .andExpect(cookie().doesNotExist("JSESSIONID"))
                .andReturn();
        assertThat(login.getRequest().getSession(false)).isNull();

        Cookie jwt = login.getResponse().getCookie(JwtService.COOKIE);
        mockMvc.perform(get("/libros").cookie(jwt))
                .andExpect(status().isOk())
                .andExpect(model().attribute("usuarioActual", "jwt.login@example.com"));
    }

    @Test
    void sinLoginLaRedireccionVuelveALaPaginaPedida() throws Exception {
        crearUsuario("jwt.vuelta@example.com", "Secreta123");
        MvcResult pedida = mockMvc.perform(get("/prestamos"))
                .andExpect(header().string("Location", endsWith("/login")))
                .andReturn();

        mockMvc.perform(post("/login").with(csrf()).cookie(pedida.getResponse().getCookies())
                        .param("email", "jwt.vuelta@example.com").param("password", "Secreta123"))
                .andExpect(redirectedUrl("http://localhost/prestamos"));
    }

    @Test
    void tokenManipuladoSeTrataComoAnonimo() throws Exception {
        String[] partes = token("socio@example.com", "ROLE_USER", Instant.now()).split("\\.");
        Base64.Decoder dec = Base64.getUrlDecoder();
        String payload = new String(dec.decode(partes[1]), StandardCharsets.UTF_8).replace("ROLE_USER", "ROLE_ADMIN");
        String manipulado = partes[0] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + "." + partes[2];

        mockMvc.perform(get("/libros").cookie(new Cookie(JwtService.COOKIE, manipulado)))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", endsWith("/login")));
    }

    @Test
    void tokenCaducadoSeTrataComoAnonimo() throws Exception {
        String caducado = token("socio@example.com", "ROLE_USER", Instant.now().minus(Duration.ofHours(2)));

        mockMvc.perform(get("/libros").cookie(new Cookie(JwtService.COOKIE, caducado)))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", endsWith("/login")));
    }

    @Test
    void unUsuarioNoPuedeEntrarEnRutasDeAdmin() throws Exception {
        Cookie jwt = new Cookie(JwtService.COOKIE, token("socio@example.com", "ROLE_USER", Instant.now()));

        mockMvc.perform(get("/libros").cookie(jwt)).andExpect(status().isOk());
        mockMvc.perform(get("/libros/nuevo").cookie(jwt)).andExpect(status().isForbidden());
    }

    @Test
    void elLogoutBorraLaCookie() throws Exception {
        Cookie jwt = new Cookie(JwtService.COOKIE, token("socio@example.com", "ROLE_USER", Instant.now()));

        mockMvc.perform(post("/logout").with(csrf()).cookie(jwt))
                .andExpect(redirectedUrl("/login?logout"))
                .andExpect(cookie().maxAge(JwtService.COOKIE, 0));
    }

    @Test
    void elSecretoCortoImpideArrancar() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new JwtService("corto", false))
                .isInstanceOf(IllegalStateException.class);
    }

    private String token(String email, String rol, Instant emitido) {
        return jwtService.firmar(email, List.of(rol), emitido);
    }

    private void crearUsuario(String email, String password) throws Exception {
        mockMvc.perform(post("/usuarios").with(csrf()).with(user("admin").roles(Rol.ADMIN))
                        .param("nombre", "Prueba")
                        .param("apellidos", "Jwt")
                        .param("email", email)
                        .param("fechaAlta", "2026-11-06")
                        .param("passwordNueva", password)
                        .param("passwordConfirmacion", password))
                .andExpect(redirectedUrl("/usuarios"));
    }
}
