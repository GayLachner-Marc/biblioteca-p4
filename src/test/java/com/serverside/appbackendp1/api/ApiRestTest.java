package com.serverside.appbackendp1.api;

import com.jayway.jsonpath.JsonPath;
import com.serverside.appbackendp1.model.Rol;
import com.serverside.appbackendp1.security.JwtService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ApiRestTest {

    private static final String[] PROTEGIDOS = {"/api/prestamos", "/api/usuarios", "/api/roles"};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Test
    void losEndpointsPublicosDevuelvenJsonSinToken() throws Exception {
        for (String ruta : new String[]{"/api/libros", "/api/autores"}) {
            mockMvc.perform(get(ruta))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$").isArray());
        }
    }

    @Test
    void loginCorrectoDevuelveTokenBearer() throws Exception {
        crearUsuario("api.ok@example.com");
        mockMvc.perform(login("api.ok@example.com", "Secreta123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(emptyOrNullString())))
                .andExpect(jsonPath("$.tipo").value("Bearer"))
                .andExpect(jsonPath("$.expiraEn").value(3600));
    }

    @Test
    void loginIncorrectoDevuelve401Json() throws Exception {
        crearUsuario("api.ko@example.com");
        mockMvc.perform(login("api.ko@example.com", "otra-clave"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void sinTokenOConTokenNoValidoLosProtegidosDevuelven401Json() throws Exception {
        for (String ruta : PROTEGIDOS) {
            mockMvc.perform(get(ruta))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").exists());
            mockMvc.perform(get(ruta).header("Authorization", "Bearer no-es-un-jwt"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void unUsuarioVePrestamosPeroNoUsuariosNiRoles() throws Exception {
        crearUsuario("api.token@example.com");
        String token = JsonPath.read(mockMvc.perform(login("api.token@example.com", "Secreta123"))
                .andReturn().getResponse().getContentAsString(), "$.token");

        mockMvc.perform(get("/api/prestamos").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        for (String ruta : new String[]{"/api/usuarios", "/api/roles"}) {
            mockMvc.perform(get(ruta).header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").exists());
        }
    }

    @Test
    void unAdminVeTodosLosProtegidosSinContrasenas() throws Exception {
        crearUsuario("api.listado@example.com");
        String token = jwtService.token(UsernamePasswordAuthenticationToken.authenticated(
                "admin@example.com", null, AuthorityUtils.createAuthorityList("ROLE_ADMIN", "ROLE_USER")));

        for (String ruta : PROTEGIDOS) {
            mockMvc.perform(get(ruta).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(content().string(not(containsStringIgnoringCase("password"))));
        }
        mockMvc.perform(get("/api/usuarios").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$[*].email", hasItem("api.listado@example.com")));
    }

    @Test
    void laCookieDeLaWebNoAutenticaLaApi() throws Exception {
        crearUsuario("api.cookie@example.com");
        String token = JsonPath.read(mockMvc.perform(login("api.cookie@example.com", "Secreta123"))
                .andReturn().getResponse().getContentAsString(), "$.token");

        mockMvc.perform(get("/api/usuarios").cookie(new Cookie(JwtService.COOKIE, token)))
                .andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.RequestBuilder login(String email, String password) {
        return post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    private void crearUsuario(String email) throws Exception {
        mockMvc.perform(post("/usuarios").with(csrf()).with(user("admin").roles(Rol.ADMIN))
                        .param("nombre", "Prueba")
                        .param("apellidos", "Api")
                        .param("email", email)
                        .param("fechaAlta", "2026-11-06")
                        .param("passwordNueva", "Secreta123")
                        .param("passwordConfirmacion", "Secreta123"))
                .andExpect(redirectedUrl("/usuarios"));
    }
}
