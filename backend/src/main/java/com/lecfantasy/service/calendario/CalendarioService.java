package com.lecfantasy.service.calendario;

import com.lecfantasy.config.AppProperties;
import com.lecfantasy.domain.EquipoPro;
import com.lecfantasy.dto.JornadaDtos.JornadaDto;
import com.lecfantasy.dto.JornadaDtos.JornadaRequest;
import com.lecfantasy.repository.EquipoProRepository;
import com.lecfantasy.service.JornadaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Calendario de la LEC: el oficial ({@link CalendarioOficial}) completado con PandaScore.
 * <ul>
 *   <li>Partidos para la web y la app. PandaScore pone marcadores, estado y cambios de hora (con caché
 *       de 15 minutos: el plan gratuito permite 1.000 peticiones por hora y así no se gasta una por
 *       cada visita). Sin él se ve igualmente el calendario oficial.</li>
 *   <li>Creación automática de jornadas: una por semana de competición, desde el primer hasta el
 *       último partido. Las que no están en el calendario oficial (playoffs...) salen de PandaScore.</li>
 *   <li>Logos y siglas de los equipos que todavía no los tengan.</li>
 * </ul>
 */
@Service
public class CalendarioService {

    private static final Logger log = LoggerFactory.getLogger(CalendarioService.class);
    private static final Duration CACHE = Duration.ofMinutes(15);
    /** Un partido oficial y uno de PandaScore son el mismo si se separan como mucho esto (aplazamientos). */
    private static final Duration MARGEN_CAMBIO = Duration.ofDays(7);
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM");

    private final CalendarioOficial oficial;
    private final PandaScoreClient pandascore;
    private final JornadaService jornadas;
    private final EquipoProRepository equiposPro;
    private final AppProperties.PandaScore config;
    private final ZoneId zona;

    private volatile List<PartidoCalendario> cache = List.of();
    private volatile Instant cacheHasta = Instant.EPOCH;

    public CalendarioService(CalendarioOficial oficial, PandaScoreClient pandascore, JornadaService jornadas,
                             EquipoProRepository equiposPro, AppProperties props) {
        this.oficial = oficial;
        this.pandascore = pandascore;
        this.jornadas = jornadas;
        this.equiposPro = equiposPro;
        this.config = props.pandascore();
        this.zona = ZoneId.of(props.automatizacion().zona());
    }

    /** true si hay token de PandaScore. */
    public boolean disponible() {
        return pandascore.configurado();
    }

    /**
     * Próximos partidos y los de las últimas 12 horas (para ver también los que se están
     * jugando o acaban de terminar).
     */
    public List<PartidoCalendario> proximos() {
        Instant desde = Instant.now().minus(Duration.ofHours(12));
        return todos().stream().filter(p -> !p.fecha().isBefore(desde)).toList();
    }

    /**
     * Calendario completo: el oficial con los marcadores y cambios de hora de PandaScore, más los
     * partidos que solo estén en PandaScore. Si PandaScore falla se usa lo último que dio.
     */
    public List<PartidoCalendario> todos() {
        return conLogos(combinar(oficial.partidos(), dePandaScore()));
    }

    private List<PartidoCalendario> dePandaScore() {
        Instant ahora = Instant.now();
        if (!disponible() || ahora.isBefore(cacheHasta)) {
            return cache;
        }
        // Desde el primer partido oficial, para conservar los resultados de las semanas ya jugadas
        Instant desde = ahora.minus(Duration.ofHours(12));
        Instant hasta = ahora.plus(Duration.ofDays(config.diasCalendario()));
        List<PartidoCalendario> oficiales = oficial.partidos();
        if (!oficiales.isEmpty()) {
            desde = min(desde, oficiales.get(0).fecha().minus(Duration.ofDays(1)));
            hasta = max(hasta, oficiales.get(oficiales.size() - 1).fecha().plus(MARGEN_CAMBIO));
        }
        try {
            cache = List.copyOf(pandascore.partidos(desde, hasta));
            cacheHasta = ahora.plus(CACHE);
        } catch (RuntimeException e) {
            log.warn("No se pudo leer el calendario de PandaScore: {}", e.getMessage());
            cacheHasta = ahora.plus(Duration.ofMinutes(2)); // no reintentar en cada visita
        }
        return cache;
    }

    /** Une los dos calendarios: cada partido oficial con el suyo de PandaScore (mismos equipos, fecha cercana). */
    static List<PartidoCalendario> combinar(List<PartidoCalendario> oficiales, List<PartidoCalendario> externos) {
        List<PartidoCalendario> sueltos = new ArrayList<>(externos);
        List<PartidoCalendario> lista = new ArrayList<>();
        for (PartidoCalendario o : oficiales) {
            Optional<PartidoCalendario> pareja = sueltos.stream()
                    .filter(p -> p.mismosEquipos(o) && distancia(p, o).compareTo(MARGEN_CAMBIO) <= 0)
                    .min(Comparator.comparing(p -> distancia(p, o)));
            pareja.ifPresent(sueltos::remove);
            lista.add(pareja.map(p -> p.conOficial(o)).orElse(o));
        }
        lista.addAll(sueltos);
        lista.sort(Comparator.comparing(PartidoCalendario::fecha));
        return lista;
    }

    /** El calendario oficial no trae logos: se ponen los de nuestros equipos. */
    private List<PartidoCalendario> conLogos(List<PartidoCalendario> partidos) {
        if (partidos.stream().allMatch(p -> p.equipoA().logoUrl() != null && p.equipoB().logoUrl() != null)) {
            return partidos;
        }
        List<EquipoPro> equipos = equiposPro.findAll();
        return partidos.stream().map(p -> new PartidoCalendario(p.id(), p.fecha(), p.estado(),
                conLogo(p.equipoA(), equipos), conLogo(p.equipoB(), equipos), p.marcadorA(), p.marcadorB(),
                p.ganadorId(), p.mejorDe(), p.competicion(), p.semana())).toList();
    }

    private static PartidoCalendario.Equipo conLogo(PartidoCalendario.Equipo e, List<EquipoPro> equipos) {
        if (e.logoUrl() != null) {
            return e;
        }
        return equipos.stream().filter(ep -> ep.getLogoUrl() != null && es(ep, e)).findFirst()
                .map(ep -> new PartidoCalendario.Equipo(e.id(), e.nombre(), e.siglas(), ep.getLogoUrl())).orElse(e);
    }

    /** Crea las jornadas que falten del calendario oficial: una por semana de competición. */
    public List<String> crearJornadasOficiales() {
        return crearJornadasOficiales(LocalDate.now(zona));
    }

    List<String> crearJornadasOficiales(LocalDate hoy) {
        Map<Integer, List<PartidoCalendario>> porSemana = oficial.partidos().stream()
                .collect(Collectors.groupingBy(PartidoCalendario::semana, TreeMap::new, Collectors.toList()));
        List<String> acciones = new ArrayList<>();
        List<JornadaDto> existentes = new ArrayList<>(jornadas.listar());
        porSemana.forEach((numero, semana) ->
                crear("Semana " + numero, "el calendario oficial", semana, hoy, existentes, acciones));
        return acciones;
    }

    /** Crea con PandaScore las jornadas de las próximas semanas que falten. Devuelve lo que ha hecho. */
    public List<String> crearJornadas() {
        List<String> acciones = new ArrayList<>();
        if (!disponible()) {
            return acciones;
        }
        Instant ahora = Instant.now();
        Instant limite = ahora.plus(Duration.ofDays(config.diasCalendario()));
        // Una semana más de la cuenta para no crear a medias una jornada que empieza justo antes del límite
        List<PartidoCalendario> partidos = pandascore.partidos(ahora, limite.plus(Duration.ofDays(7)))
                .stream().filter(p -> !p.cancelado()).toList();
        actualizarEquipos(partidos);
        int logos = completarLogosDelUltimoAnio(ahora);
        if (logos > 0) {
            acciones.add("Logos y siglas copiados de PandaScore a " + logos + " equipo(s).");
        }

        LocalDate hoy = LocalDate.now(zona);
        List<JornadaDto> existentes = new ArrayList<>(jornadas.listar());
        for (List<PartidoCalendario> semana : porSemanas(partidos)) {
            if (!semana.get(0).fecha().isAfter(limite)) {
                crear("Jornada " + (existentes.size() + 1), "el calendario de PandaScore", semana, hoy, existentes, acciones);
            }
        }
        return acciones;
    }

    /**
     * Agrupa los partidos en semanas de competición: empieza una nueva cuando pasan dos días o más sin
     * partidos. No sirve la semana natural porque la LEC juega de jueves a lunes.
     */
    List<List<PartidoCalendario>> porSemanas(List<PartidoCalendario> partidos) {
        List<List<PartidoCalendario>> semanas = new ArrayList<>();
        LocalDate anterior = null;
        for (PartidoCalendario p : partidos.stream().sorted(Comparator.comparing(PartidoCalendario::fecha)).toList()) {
            if (anterior == null || ChronoUnit.DAYS.between(anterior, dia(p)) > 2) {
                semanas.add(new ArrayList<>());
            }
            semanas.get(semanas.size() - 1).add(p);
            anterior = dia(p);
        }
        return semanas;
    }

    /** Crea la jornada de una semana si no ha empezado ya ni se solapa con otra. */
    private void crear(String titulo, String origen, List<PartidoCalendario> semana, LocalDate hoy,
                       List<JornadaDto> existentes, List<String> acciones) {
        LocalDate inicio = semana.stream().map(this::dia).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate fin = semana.stream().map(this::dia).max(Comparator.naturalOrder()).orElseThrow();
        if (inicio.isBefore(hoy)) {
            return; // semana ya empezada: la gestiona la jornada que haya (o el admin)
        }
        if (existentes.stream().anyMatch(j -> !j.fechaInicio().isAfter(fin) && !j.fechaFin().isBefore(inicio))) {
            return;
        }
        String competicion = semana.get(0).competicion();
        String nombre = titulo + (competicion == null ? "" : " · " + competicion);
        JornadaDto nueva = jornadas.crear(null, new JornadaRequest(
                nombre.length() > 100 ? nombre.substring(0, 100) : nombre, inicio, fin, null));
        existentes.add(nueva);
        acciones.add("«" + nueva.nombre() + "» creada desde " + origen + " ("
                + inicio.format(DIA) + " – " + fin.format(DIA) + ", " + semana.size() + " partidos).");
    }

    /**
     * Si queda algún equipo sin logo (p. ej. los creados al importar de Leaguepedia en pretemporada,
     * cuando no hay próximos partidos), busca sus logos en los partidos de la LEC del último año.
     * Solo hace la consulta si hace falta, para no gastar peticiones del plan gratuito.
     */
    int completarLogosDelUltimoAnio(Instant ahora) {
        boolean faltan = equiposPro.findAll().stream().anyMatch(e -> e.getLogoUrl() == null || e.getSiglas() == null);
        if (!faltan) {
            return 0;
        }
        return actualizarEquipos(pandascore.partidos(ahora.minus(Duration.ofDays(365)), ahora));
    }

    /** Copia logo y siglas de PandaScore a los equipos que no los tengan (se buscan por nombre o siglas). */
    int actualizarEquipos(List<PartidoCalendario> partidos) {
        Map<String, PartidoCalendario.Equipo> vistos = new HashMap<>();
        partidos.forEach(p -> {
            vistos.putIfAbsent(p.equipoA().nombre(), p.equipoA());
            vistos.putIfAbsent(p.equipoB().nombre(), p.equipoB());
        });
        List<EquipoPro> todos = equiposPro.findAll();
        Set<EquipoPro> cambiados = new HashSet<>();
        for (PartidoCalendario.Equipo e : vistos.values()) {
            todos.stream()
                    .filter(ep -> es(ep, e))
                    .findFirst()
                    .ifPresent(ep -> {
                        if (ep.getLogoUrl() == null && e.logoUrl() != null) {
                            ep.setLogoUrl(e.logoUrl());
                            cambiados.add(ep);
                        }
                        if (ep.getSiglas() == null && e.siglas() != null) {
                            ep.setSiglas(e.siglas());
                            cambiados.add(ep);
                        }
                    });
        }
        equiposPro.saveAll(cambiados);
        return cambiados.size();
    }

    private static boolean es(EquipoPro ep, PartidoCalendario.Equipo e) {
        return normalizar(ep.getNombre()).equals(normalizar(e.nombre()))
                || (ep.getSiglas() != null && e.siglas() != null && ep.getSiglas().equalsIgnoreCase(e.siglas()));
    }

    private static Duration distancia(PartidoCalendario a, PartidoCalendario b) {
        return Duration.between(a.fecha(), b.fecha()).abs();
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    /** "GIANTX", "GiantX" y "Giant X" cuentan como el mismo equipo. */
    public static String normalizar(String nombre) {
        return nombre == null ? "" : nombre.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private LocalDate dia(PartidoCalendario p) {
        return p.fecha().atZone(zona).toLocalDate();
    }
}
