package com.lecfantasy.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lecfantasy.common.ApiException;
import com.lecfantasy.config.AppProperties;
import com.lecfantasy.domain.*;
import com.lecfantasy.dto.CatalogoDtos.EquipoProDto;
import com.lecfantasy.dto.PlantillasDtos.*;
import com.lecfantasy.repository.EquipoProRepository;
import com.lecfantasy.repository.JornadaRepository;
import com.lecfantasy.repository.JugadorRealRepository;
import com.lecfantasy.repository.PlantillaJugadorRepository;
import com.lecfantasy.security.AuthUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Pone al día las plantillas de la LEC con la lista del split (app.plantillas): compara con la base de
 * datos, enseña los cambios y aplica los que el administrador deje marcados.
 * <ul>
 *   <li><b>Cambios</b>: nuevo equipo o rol. Se conservan precio, puntos y quién lo tiene fichado.</li>
 *   <li><b>Altas</b>: se crean al valor inicial.</li>
 *   <li><b>Bajas</b>: se bloquean, con la devolución de dinero que ya hace {@link JugadorService#bloquear}.</li>
 * </ul>
 */
@Service
public class PlantillasService {

    private record Fichado(String nickname, Posicion posicion, String siglas, String equipo) {
    }

    private final String nombre;
    private final List<Fichado> lista;
    private final JugadorRealRepository jugadores;
    private final EquipoProRepository equiposPro;
    private final PlantillaJugadorRepository plantillas;
    private final JornadaRepository jornadas;
    private final JugadorService jugadorService;
    private final ActividadService actividad;
    private final AppProperties props;

    public PlantillasService(@Value("${app.plantillas}") String archivo, ObjectMapper mapper,
                             JugadorRealRepository jugadores, EquipoProRepository equiposPro,
                             PlantillaJugadorRepository plantillas, JornadaRepository jornadas,
                             JugadorService jugadorService, ActividadService actividad, AppProperties props) {
        this.jugadores = jugadores;
        this.equiposPro = equiposPro;
        this.plantillas = plantillas;
        this.jornadas = jornadas;
        this.jugadorService = jugadorService;
        this.actividad = actividad;
        this.props = props;
        // Si el archivo está mal falla al arrancar, no cuando el administrador pulsa el botón
        try (InputStream in = new ClassPathResource(archivo).getInputStream()) {
            JsonNode raiz = mapper.readTree(in);
            this.nombre = raiz.required("nombre").asText();
            this.lista = leer(raiz);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudieron leer las plantillas " + archivo, e);
        }
    }

    private static List<Fichado> leer(JsonNode raiz) {
        List<Fichado> lista = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        for (JsonNode e : raiz.required("equipos")) {
            for (Posicion p : Posicion.values()) {
                for (JsonNode j : e.required("jugadores").path(p.name())) {
                    if (!vistos.add(clave(j.asText()))) {
                        throw new IllegalStateException(j.asText() + " está dos veces en las plantillas");
                    }
                    lista.add(new Fichado(j.asText(), p, e.required("siglas").asText(), e.required("nombre").asText()));
                }
            }
        }
        return List.copyOf(lista);
    }

    @Transactional(readOnly = true)
    public RevisionDto revisar() {
        Map<String, JugadorReal> actuales = porNickname();
        List<CambioDto> cambios = new ArrayList<>();
        List<CambioDto> altas = new ArrayList<>();
        for (Fichado f : lista) {
            JugadorReal j = actuales.remove(clave(f.nickname()));
            if (j == null) {
                altas.add(new CambioDto(f.nickname(), f.posicion(), f.equipo(), null, null, false));
            } else if (j.isBloqueado() || j.getPosicion() != f.posicion() || !esDe(j.getEquipoPro(), f)) {
                cambios.add(new CambioDto(f.nickname(), f.posicion(), f.equipo(), j.getPosicion(),
                        EquipoProDto.ofNullable(j.getEquipoPro()), j.isBloqueado()));
            }
        }
        Map<Long, Long> fichados = plantillas.findAllConEquipoYJugador().stream()
                .collect(Collectors.groupingBy(p -> p.getJugador().getId(), Collectors.counting()));
        // Lo que queda en el mapa no está en la lista
        List<BajaDto> bajas = actuales.values().stream().filter(j -> !j.isBloqueado())
                .map(j -> new BajaDto(j.getId(), j.getNickname(), j.getPosicion(),
                        EquipoProDto.ofNullable(j.getEquipoPro()), fichados.getOrDefault(j.getId(), 0L)))
                .toList();
        return new RevisionDto(nombre, jornadas.existsByEstado(EstadoJornada.EN_CURSO),
                lista.size() - cambios.size() - altas.size(), cambios, altas, bajas);
    }

    /** Aplica solo lo marcado que siga pendiente, todo o nada. */
    @Transactional
    public AplicadoDto aplicar(AuthUser admin, AplicarRequest req) {
        RevisionDto revision = revisar();
        if (revision.jornadaEnCurso()) {
            throw ApiException.conflicto("Hay una jornada en curso. Actualiza las plantillas cuando termine.");
        }
        Set<String> marcados = req.jugadores().stream().map(PlantillasService::clave).collect(Collectors.toSet());
        Map<String, JugadorReal> actuales = porNickname();
        Map<String, EquipoPro> equipos = new HashMap<>();
        int cambios = 0;
        int altas = 0;
        Set<String> pendientes = new HashSet<>();
        revision.cambios().forEach(c -> pendientes.add(clave(c.nickname())));
        revision.altas().forEach(c -> pendientes.add(clave(c.nickname())));
        for (Fichado f : lista) {
            String clave = clave(f.nickname());
            if (!marcados.contains(clave) || !pendientes.contains(clave)) {
                continue;
            }
            JugadorReal j = actuales.get(clave);
            if (j == null) {
                j = new JugadorReal();
                j.setNickname(f.nickname());
                j.setValorMercado(props.juego().valorInicialJugador().setScale(2, RoundingMode.HALF_UP));
                altas++;
            } else {
                cambios++;
            }
            j.setPosicion(f.posicion());
            j.setEquipoPro(equipos.computeIfAbsent(f.siglas(), s -> equipo(f)));
            j.setBloqueado(false);
            j.setMotivoBloqueo(null);
            jugadores.save(j);
        }
        int bajas = 0;
        for (BajaDto b : revision.bajas()) {
            if (req.bajas().contains(b.id())) {
                jugadorService.bloquear(admin, b.id(), "No está en las plantillas de " + nombre);
                bajas++;
            }
        }
        if (cambios + altas + bajas > 0) {
            actividad.registrar(admin, TipoActividad.EDITAR_JUGADOR, admin.nombre() + " actualizó las plantillas a "
                    + nombre + ": " + cambios + " cambios, " + altas + " altas y " + bajas + " bajas");
        }
        return new AplicadoDto(cambios, altas, bajas);
    }

    private Map<String, JugadorReal> porNickname() {
        Map<String, JugadorReal> mapa = new LinkedHashMap<>();
        jugadores.buscar(null, null, null, true).forEach(j -> mapa.put(clave(j.getNickname()), j));
        return mapa;
    }

    private EquipoPro equipo(Fichado f) {
        return equiposPro.findAll().stream().filter(e -> esDe(e, f)).findFirst().orElseGet(() -> {
            EquipoPro nuevo = new EquipoPro(f.equipo());
            nuevo.setSiglas(f.siglas());
            return equiposPro.save(nuevo);
        });
    }

    private static boolean esDe(EquipoPro e, Fichado f) {
        return e != null && (f.siglas().equalsIgnoreCase(e.getSiglas()) || clave(f.equipo()).equals(clave(e.getNombre())));
    }

    private static String clave(String texto) {
        return texto.trim().toLowerCase(Locale.ROOT);
    }
}
