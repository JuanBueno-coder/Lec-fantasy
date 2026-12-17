package com.lecfantasy.service.calendario;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lecfantasy.config.AppProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Calendario publicado por la LEC, guardado en un JSON del proyecto (app.calendario.archivo).
 * Las horas del archivo son locales de la zona que indica él mismo. Para el siguiente split basta
 * con añadir su archivo y cambiar la ruta.
 */
@Component
public class CalendarioOficial {

    private final List<PartidoCalendario> partidos;

    public CalendarioOficial(ObjectMapper mapper, AppProperties props) {
        String archivo = props.calendario() == null ? null : props.calendario().archivo();
        this.partidos = archivo == null || archivo.isBlank() ? List.of() : leer(mapper, archivo);
    }

    /** Partidos ordenados por fecha (lista vacía si no hay calendario oficial). */
    public List<PartidoCalendario> partidos() {
        return partidos;
    }

    /** Si el archivo está mal falla al arrancar, no cuando alguien abre la web. */
    private static List<PartidoCalendario> leer(ObjectMapper mapper, String archivo) {
        try (InputStream in = new ClassPathResource(archivo).getInputStream()) {
            JsonNode raiz = mapper.readTree(in);
            ZoneId zona = ZoneId.of(raiz.required("zona").asText());
            List<PartidoCalendario> lista = new ArrayList<>();
            for (JsonNode p : raiz.required("partidos")) {
                lista.add(new PartidoCalendario(-(lista.size() + 1),
                        LocalDateTime.parse(p.required("fecha").asText()).atZone(zona).toInstant(), "not_started",
                        equipo(raiz, p.required("a").asText()), equipo(raiz, p.required("b").asText()),
                        null, null, null, raiz.required("mejorDe").asInt(), raiz.required("competicion").asText(),
                        p.required("semana").asInt()));
            }
            lista.sort(Comparator.comparing(PartidoCalendario::fecha));
            return List.copyOf(lista);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer el calendario oficial " + archivo, e);
        }
    }

    private static PartidoCalendario.Equipo equipo(JsonNode raiz, String siglas) {
        List<String> orden = new ArrayList<>();
        raiz.required("equipos").fieldNames().forEachRemaining(orden::add);
        return new PartidoCalendario.Equipo(-(orden.indexOf(siglas) + 1),
                raiz.required("equipos").required(siglas).asText(), siglas, null);
    }
}
