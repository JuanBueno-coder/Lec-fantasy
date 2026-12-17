package com.lecfantasy.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Botón «Actualizar plantillas»: revisa, aplica solo lo marcado y devuelve el dinero de las bajas. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url="
        + "jdbc:h2:mem:plantillas;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
class PlantillasTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper om;

    @Test
    void revisaYAplicaLoMarcado() throws Exception {
        String admin = enviar(post("/api/auth/login"), null,
                Map.of("identificador", "admin@test.com", "password", "admin12345"), 200).get("token").asText();
        long g2 = equipo(admin, "G2 Esports", "G2");
        long shifters = equipo(admin, "Shifters", "SHFT");
        long navi = equipo(admin, "Natus Vincere", "Navi"); // PandaScore lo escribe así
        jugador(admin, "Caps", "MID", g2, 12_000_000);
        long rooster = jugador(admin, "Rooster", "TOP", shifters, 9_000_000);
        jugador(admin, "Parus", "SUP", navi, 8_000_000);
        long paduck = jugador(admin, "Paduck", "ADC", shifters, 7_000_000);
        long nuc = jugador(admin, "nuc", "MID", shifters, 8_000_000);
        long lyncas = jugador(admin, "Lyncas", "JNG", g2, 8_000_000);
        enviar(post("/api/admin/jugadores/" + lyncas + "/bloqueo"), admin, Map.of("motivo", "Prueba"), 200);

        // El administrador también juega: ficha a Rooster (cambia de equipo) y a Paduck (se va)
        long equipo = enviar(post("/api/ligas"), admin, Map.of("nombre", "Liga Prueba", "tipo", "PRIVADO",
                "presupuestoInicial", 50000000, "maxParticipantes", 10, "nombreEquipo", "Prueba FC"), 201)
                .get("miEquipoId").asLong();
        enviar(post("/api/equipos/" + equipo + "/fichajes"), admin, Map.of("jugadorId", rooster), 200);
        enviar(post("/api/equipos/" + equipo + "/fichajes"), admin, Map.of("jugadorId", paduck), 200);

        enviar(get("/api/admin/plantillas"), null, null, 401);
        JsonNode r = enviar(get("/api/admin/plantillas"), admin, null, 200);
        assertThat(r.get("jornadaEnCurso").asBoolean()).isFalse();
        assertThat(r.get("sinCambios").asInt()).isEqualTo(2); // Caps y Parus
        assertThat(nicknames(r.get("cambios"))).containsExactlyInAnyOrder("Rooster", "Lyncas");
        assertThat(r.get("altas")).hasSize(46);
        assertThat(nicknames(r.get("bajas"))).containsExactlyInAnyOrder("Paduck", "nuc");
        for (JsonNode b : r.get("bajas")) {
            assertThat(b.get("enPlantillas").asLong()).isEqualTo(b.get("nickname").asText().equals("Paduck") ? 1 : 0);
        }

        // Todo menos la baja de nuc y el alta de Adam
        List<String> marcados = new ArrayList<>(nicknames(r.get("cambios")));
        marcados.addAll(nicknames(r.get("altas")));
        marcados.remove("Adam");
        JsonNode hecho = enviar(post("/api/admin/plantillas"), admin,
                Map.of("jugadores", marcados, "bajas", List.of(paduck)), 200);
        assertThat(hecho.get("cambios").asInt()).isEqualTo(2);
        assertThat(hecho.get("altas").asInt()).isEqualTo(45);
        assertThat(hecho.get("bajas").asInt()).isEqualTo(1);

        Map<String, JsonNode> mercado = new HashMap<>();
        enviar(get("/api/jugadores"), null, null, 200).forEach(j -> mercado.put(j.get("nickname").asText(), j));
        assertThat(mercado).hasSize(50).containsKeys("nuc", "Lyncas").doesNotContainKeys("Paduck", "Adam");
        assertThat(mercado.get("Rooster").get("equipo").get("siglas").asText()).isEqualTo("G2");
        assertThat(mercado.get("Rooster").get("valorMercado").decimalValue()).isEqualByComparingTo("9000000");
        assertThat(mercado.get("Hans Sama").get("valorMercado").decimalValue()).isEqualByComparingTo("8000000");
        assertThat(mercado.get("Zest").get("equipo").get("id").asLong()).isEqualTo(navi);
        assertThat(enviar(get("/api/equipos-pro"), null, null, 200)).hasSize(10);

        // Rooster sigue fichado; Paduck ha salido y su valor ha vuelto al saldo
        JsonNode fantasy = enviar(get("/api/equipos/" + equipo), admin, null, 200);
        assertThat(fantasy.get("plantilla")).hasSize(1);
        assertThat(fantasy.get("dineroDisponible").decimalValue()).isEqualByComparingTo("41000000");

        // Ya solo queda lo que no se marcó
        r = enviar(get("/api/admin/plantillas"), admin, null, 200);
        assertThat(r.get("cambios")).isEmpty();
        assertThat(nicknames(r.get("altas"))).containsExactly("Adam");
        assertThat(nicknames(r.get("bajas"))).containsExactly("nuc");

        // Con una jornada en curso no se puede aplicar
        long jornada = enviar(post("/api/admin/jornadas"), admin,
                Map.of("nombre", "Semana 1", "fechaInicio", "2026-01-17", "fechaFin", "2026-01-18"), 201).get("id").asLong();
        enviar(post("/api/admin/jornadas/" + jornada + "/iniciar"), admin, null, 200);
        assertThat(enviar(get("/api/admin/plantillas"), admin, null, 200).get("jornadaEnCurso").asBoolean()).isTrue();
        enviar(post("/api/admin/plantillas"), admin, Map.of("jugadores", List.of(), "bajas", List.of(nuc)), 409);
    }

    private long equipo(String admin, String nombre, String siglas) throws Exception {
        return enviar(post("/api/admin/equipos-pro"), admin, Map.of("nombre", nombre, "siglas", siglas), 201).get("id").asLong();
    }

    private long jugador(String admin, String nickname, String posicion, long equipo, int valor) throws Exception {
        return enviar(post("/api/admin/jugadores"), admin, Map.of("nickname", nickname, "posicion", posicion,
                "equipoId", equipo, "valorMercado", valor), 201).get("id").asLong();
    }

    private static List<String> nicknames(JsonNode lista) {
        List<String> r = new ArrayList<>();
        lista.forEach(j -> r.add(j.get("nickname").asText()));
        return r;
    }

    private JsonNode enviar(MockHttpServletRequestBuilder peticion, String token, Object cuerpo, int estadoEsperado)
            throws Exception {
        if (token != null) {
            peticion.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (cuerpo != null) {
            peticion.contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsString(cuerpo));
        }
        MvcResult r = mvc.perform(peticion).andReturn();
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(r.getResponse().getStatus())
                .as("%s %s → %s", r.getRequest().getMethod(), r.getRequest().getRequestURI(), body)
                .isEqualTo(estadoEsperado);
        return body.isBlank() ? om.createObjectNode() : om.readTree(body);
    }
}
