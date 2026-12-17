package com.lecfantasy.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lecfantasy.service.importer.LeaguepediaClient;
import com.lecfantasy.service.importer.OraclesElixirParser;
import com.lecfantasy.service.importer.StatLine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Cambio de temporada: historial de la anterior, borrado de sus jornadas y reinicio de los equipos fantasy. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url="
        + "jdbc:h2:mem:temporada;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
class TemporadaTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper om;

    @Autowired
    private OraclesElixirParser parser;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private LeaguepediaClient leaguepedia;

    @Test
    void guardaElHistorialYEmpiezaDeCero() throws Exception {
        String admin = enviar(post("/api/auth/login"), null,
                Map.of("identificador", "admin@test.com", "password", "admin12345"), 200).get("token").asText();
        when(leaguepedia.obtener(any(), any(), any())).thenReturn(lineasDePrueba());

        // Una jornada de 2026 jugada y cerrada, con un jugador fichado, y otra de 2027 por jugar
        long vieja = jornada(admin, "Semana 1 winter split", "2026-01-17", "2026-01-18");
        long nueva = jornada(admin, "Semana 1 2027", "2027-01-15", "2027-01-18");
        enviar(post("/api/admin/jornadas/" + vieja + "/importar/leaguepedia"), admin, null, 200);
        JsonNode alfaMid = enviar(get("/api/jugadores?q=AlfaMid"), null, null, 200).get(0);
        long jugador = alfaMid.get("id").asLong();
        long equipo = enviar(post("/api/ligas"), admin, Map.of("nombre", "Liga Prueba", "tipo", "PRIVADO",
                "presupuestoInicial", 40000000, "maxParticipantes", 10, "nombreEquipo", "Prueba FC"), 201)
                .get("miEquipoId").asLong();
        enviar(post("/api/equipos/" + equipo + "/fichajes"), admin, Map.of("jugadorId", jugador), 200);
        enviar(post("/api/admin/jornadas/" + vieja + "/iniciar"), admin, null, 200);
        enviar(post("/api/admin/jornadas/" + vieja + "/finalizar"), admin, null, 200);
        assertThat(enviar(get("/api/equipos/" + equipo), admin, null, 200).get("puntosTotales").decimalValue()).isPositive();

        // Sin historial no hay precios, así que no deja
        enviar(get("/api/admin/temporada"), null, null, 401);
        JsonNode estado = enviar(get("/api/admin/temporada"), admin, null, 200);
        assertThat(estado.get("bloqueo").asText()).contains("historial");
        assertThat(estado.get("jornadas")).hasSize(1);
        enviar(post("/api/admin/temporada/reiniciar"), admin, Map.of("confirmacion", "REINICIAR"), 409);

        // Si a un split le faltan datos no se guarda nada
        when(leaguepedia.obtener(any(), any(), any())).thenReturn(lineasDePrueba(), List.of());
        estado = traerHistorial(admin);
        assertThat(estado.get("importacion").get("error").asText()).contains("Spring");
        assertThat(estado.get("jugadoresConHistorial").asInt()).isZero();

        when(leaguepedia.obtener(any(), any(), any())).thenReturn(lineasDePrueba());
        traerHistorial(admin);
        estado = traerHistorial(admin); // repetirlo sustituye, no duplica
        assertThat(estado.get("importacion").get("error").isNull()).isTrue();
        assertThat(estado.get("jugadoresConHistorial").asInt()).isEqualTo(10);
        assertThat(estado.get("bloqueo").isNull()).isTrue();
        JsonNode primero = estado.get("precios").get(0);
        JsonNode ultimo = estado.get("precios").get(9);
        assertThat(primero.get("media").decimalValue()).isGreaterThan(ultimo.get("media").decimalValue());
        assertThat(primero.get("nuevo").decimalValue()).isGreaterThan(new BigDecimal("8000000"));
        assertThat(ultimo.get("nuevo").decimalValue()).isLessThan(new BigDecimal("8000000"));

        // El historial se ve en las fichas y no suma a los puntos de la temporada
        JsonNode ficha = enviar(get("/api/jugadores/" + jugador), null, null, 200);
        assertThat(ficha.get("temporadas")).hasSize(3);
        assertThat(ficha.get("temporadas").get(0).get("split").asText()).isEqualTo("Versus");
        assertThat(ficha.get("temporadas").get(0).get("equipo").asText()).isEqualTo("Equipo Alfa");
        int partidas2026 = 0;
        for (JsonNode t : ficha.get("temporadas")) {
            partidas2026 += t.get("partidas").asInt();
        }
        JsonNode anteriores = ficha.get("partidasAnteriores");
        assertThat(anteriores).hasSize(partidas2026); // ni se pierden ni se duplican al repetir
        assertThat(anteriores.get(0).get("rival").asText()).isNotBlank().isNotEqualTo("Equipo Alfa");
        assertThat(anteriores.get(0).get("campeon").asText()).isNotBlank();
        assertThat(anteriores.get(0).get("fecha").asText())
                .isGreaterThanOrEqualTo(anteriores.get(partidas2026 - 1).get("fecha").asText());
        assertThat(ficha.get("jugador").get("partidasJugadas").asInt()).isEqualTo(2);
        assertThat(enviar(get("/api/equipos-pro/equipo alfa"), null, null, 200).get("temporadas")).hasSize(3);

        // Copia de lo que cambia el reinicio, sin datos personales
        mvc.perform(get("/api/admin/temporada/copia")).andExpect(status().isUnauthorized());
        String copia = mvc.perform(get("/api/admin/temporada/copia").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(copia).contains("Semana 1 winter split").contains("INSERT INTO plantilla_jugador").doesNotContain("admin@test.com");
        JsonNode equipoAntes = enviar(get("/api/equipos/" + equipo), admin, null, 200);
        JsonNode jugadorAntes = enviar(get("/api/jugadores/" + jugador), null, null, 200);

        enviar(post("/api/admin/temporada/reiniciar"), admin, Map.of("confirmacion", "si"), 400);
        JsonNode hecho = enviar(post("/api/admin/temporada/reiniciar"), admin, Map.of("confirmacion", "REINICIAR"), 200);
        assertThat(hecho.get("jornadas").asInt()).isEqualTo(1);

        // Solo queda la jornada de 2027 y el equipo empieza de cero
        JsonNode jornadas = enviar(get("/api/jornadas"), null, null, 200);
        assertThat(jornadas).hasSize(1);
        assertThat(jornadas.get(0).get("id").asLong()).isEqualTo(nueva);
        JsonNode fantasy = enviar(get("/api/equipos/" + equipo), admin, null, 200);
        assertThat(fantasy.get("plantilla")).isEmpty();
        assertThat(fantasy.get("puntosTotales").decimalValue()).isEqualByComparingTo("0");
        assertThat(fantasy.get("dineroDisponible").decimalValue()).isEqualByComparingTo("40000000");
        assertThat(enviar(get("/api/equipos/" + equipo + "/puntuaciones"), admin, null, 200)).isEmpty();
        assertThat(enviar(get("/api/equipos/" + equipo + "/transacciones"), admin, null, 200)).isEmpty();

        ficha = enviar(get("/api/jugadores/" + primero.get("jugadorId").asLong()), null, null, 200);
        assertThat(ficha.get("jugador").get("valorMercado").decimalValue())
                .isEqualByComparingTo(primero.get("nuevo").decimalValue());
        assertThat(ficha.get("jugador").get("valorAnterior").isNull()).isTrue();
        assertThat(ficha.get("jugador").get("partidasJugadas").asInt()).isZero();
        assertThat(ficha.get("historialValor")).isEmpty();
        assertThat(ficha.get("temporadas")).hasSize(3);
        assertThat(ficha.get("partidasAnteriores")).isNotEmpty();

        // Con la temporada nueva empezada ya no se puede repetir
        enviar(post("/api/admin/jornadas/" + nueva + "/iniciar"), admin, null, 200);
        enviar(post("/api/admin/jornadas/" + nueva + "/finalizar"), admin, null, 200);
        assertThat(enviar(get("/api/admin/temporada"), admin, null, 200).get("bloqueo").asText()).contains("2027");
        enviar(post("/api/admin/temporada/reiniciar"), admin, Map.of("confirmacion", "REINICIAR"), 409);

        // Y la copia lo deja todo como estaba
        jdbc.execute((Connection c) -> {
            ScriptUtils.executeSqlScript(c, new ByteArrayResource(copia.getBytes(StandardCharsets.UTF_8)));
            return null;
        });
        assertThat(enviar(get("/api/jornadas"), null, null, 200)).hasSize(2);
        assertThat(enviar(get("/api/equipos/" + equipo), admin, null, 200)).isEqualTo(equipoAntes);
        assertThat(enviar(get("/api/jugadores/" + jugador), null, null, 200)).isEqualTo(jugadorAntes);
    }

    private JsonNode traerHistorial(String admin) throws Exception {
        enviar(post("/api/admin/temporada/historial"), admin, null, 202);
        for (int i = 0; i < 100; i++) {
            JsonNode estado = enviar(get("/api/admin/temporada"), admin, null, 200);
            if (!estado.get("importacion").get("enCurso").asBoolean()) {
                Thread.sleep(50); // el hilo suelta el cerrojo justo después de publicar el resultado
                return estado;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("La importación del historial no termina");
    }

    private long jornada(String admin, String nombre, String inicio, String fin) throws Exception {
        return enviar(post("/api/admin/jornadas"), admin,
                Map.of("nombre", nombre, "fechaInicio", inicio, "fechaFin", fin), 201).get("id").asLong();
    }

    private List<StatLine> lineasDePrueba() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/datos/oe-prueba.csv")) {
            return parser.leer(in, "LEC").lineas();
        }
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
