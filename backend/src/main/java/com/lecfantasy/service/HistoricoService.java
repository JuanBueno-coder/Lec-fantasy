package com.lecfantasy.service;

import com.lecfantasy.common.ApiException;
import com.lecfantasy.config.AppProperties;
import com.lecfantasy.domain.*;
import com.lecfantasy.dto.TemporadaDtos.EstadoImportacionDto;
import com.lecfantasy.dto.TemporadaDtos.ImportacionDto;
import com.lecfantasy.repository.*;
import com.lecfantasy.security.AuthUser;
import com.lecfantasy.service.calendario.CalendarioService;
import com.lecfantasy.service.importer.ImportService;
import com.lecfantasy.service.importer.LeaguepediaClient;
import com.lecfantasy.service.importer.StatLine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Trae de Leaguepedia la temporada anterior y la guarda resumida por split (jugadores y equipos), más las partidas
 * de cada jugador para la gráfica de su ficha.
 * Es solo historial: no crea jornadas ni partidas, así que no da puntos a nadie.
 */
@Service
public class HistoricoService {

    private static final Logger log = LoggerFactory.getLogger(HistoricoService.class);

    private final LeaguepediaClient leaguepedia;
    private final JugadorRealRepository jugadores;
    private final EquipoProRepository equiposPro;
    private final HistoricoJugadorRepository historicoJugadores;
    private final HistoricoEquipoRepository historicoEquipos;
    private final HistoricoPartidaRepository historicoPartidas;
    private final ActividadService actividad;
    private final AppProperties.Temporada config;
    private final TransactionTemplate tx;

    private final AtomicBoolean enCurso = new AtomicBoolean();
    private final ExecutorService hilo = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "historico-leaguepedia");
        t.setDaemon(true);
        return t;
    });
    private volatile EstadoImportacionDto ultimo = new EstadoImportacionDto(false, null, null, null);

    public HistoricoService(LeaguepediaClient leaguepedia, JugadorRealRepository jugadores,
                            EquipoProRepository equiposPro, HistoricoJugadorRepository historicoJugadores,
                            HistoricoEquipoRepository historicoEquipos,
                            HistoricoPartidaRepository historicoPartidas, ActividadService actividad,
                            AppProperties props, PlatformTransactionManager transacciones) {
        this.leaguepedia = leaguepedia;
        this.jugadores = jugadores;
        this.equiposPro = equiposPro;
        this.historicoJugadores = historicoJugadores;
        this.historicoEquipos = historicoEquipos;
        this.historicoPartidas = historicoPartidas;
        this.actividad = actividad;
        this.config = props.temporada();
        this.tx = new TransactionTemplate(transacciones);
    }

    public EstadoImportacionDto estado() {
        return ultimo;
    }

    /** En segundo plano: con el límite de consultas de Leaguepedia puede tardar varios minutos. */
    public EstadoImportacionDto lanzar(AuthUser admin) {
        if (!enCurso.compareAndSet(false, true)) {
            throw ApiException.conflicto("Ya se está trayendo el historial; espera a que termine");
        }
        ultimo = new EstadoImportacionDto(true, null, null, null);
        try {
            hilo.execute(() -> {
                try {
                    ultimo = new EstadoImportacionDto(false, ahora(), importar(admin), null);
                } catch (RuntimeException e) {
                    log.warn("No se pudo traer el historial de Leaguepedia", e);
                    ultimo = new EstadoImportacionDto(false, ahora(), null, e.getMessage());
                } finally {
                    enCurso.set(false);
                }
            });
        } catch (RuntimeException e) {
            enCurso.set(false);
            throw e;
        }
        return ultimo;
    }

    /** Descarga todos los splits antes de guardar nada: o está la temporada entera o se queda como estaba. */
    private ImportacionDto importar(AuthUser admin) {
        Map<AppProperties.Split, List<StatLine>> porSplit = new LinkedHashMap<>();
        for (AppProperties.Split s : config.splits()) {
            List<StatLine> lineas = leaguepedia.obtener(null, LocalDate.parse(s.desde()), LocalDate.parse(s.hasta()))
                    .stream().filter(l -> l.posicion() != null && l.equipo() != null && !l.equipo().isBlank()).toList();
            if (lineas.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "Leaguepedia no ha devuelto partidas de " + s.nombre()
                        + " " + config.anterior() + ". No se ha cambiado nada.");
            }
            porSplit.put(s, lineas);
        }
        return tx.execute(estado -> guardar(admin, porSplit));
    }

    private ImportacionDto guardar(AuthUser admin, Map<AppProperties.Split, List<StatLine>> porSplit) {
        Map<String, JugadorReal> porIdExterno = new HashMap<>();
        Map<String, JugadorReal> porNickname = new HashMap<>();
        for (JugadorReal j : jugadores.findAll()) {
            if (j.getIdExterno() != null) {
                porIdExterno.put(j.getIdExterno(), j);
            }
            porNickname.put(clave(j.getNickname()), j);
        }
        Map<String, EquipoPro> porNombre = equiposPro.findAll().stream()
                .collect(Collectors.toMap(e -> CalendarioService.normalizar(e.getNombre()), e -> e, (a, b) -> a));

        List<HistoricoJugador> filasJugador = new ArrayList<>();
        List<HistoricoEquipo> filasEquipo = new ArrayList<>();
        List<HistoricoPartida> filasPartida = new ArrayList<>();
        Set<String> sinFicha = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        int partidas = 0;
        int orden = 0;
        for (var split : porSplit.entrySet()) {
            orden++;
            Map<String, HistoricoJugador> deJugador = new LinkedHashMap<>();
            Map<Long, HistoricoEquipo> deEquipo = new LinkedHashMap<>();
            Map<String, List<StatLine>> porPartida = split.getValue().stream()
                    .collect(Collectors.groupingBy(StatLine::partidaId, LinkedHashMap::new, Collectors.toList()));
            partidas += porPartida.size();
            for (List<StatLine> lineas : porPartida.values()) {
                List<EstadisticaJugadorPartida> stats = lineas.stream().map(ImportService::estadistica).toList();
                ImportService.asignarMvpYPuntos(stats); // mismas reglas que las jornadas
                Set<Long> equiposDeLaPartida = new HashSet<>();
                for (int i = 0; i < lineas.size(); i++) {
                    StatLine l = lineas.get(i);
                    EstadisticaJugadorPartida e = stats.get(i);
                    EquipoPro equipo = porNombre.get(CalendarioService.normalizar(l.equipo()));
                    if (equipo != null) {
                        HistoricoEquipo h = deEquipo.computeIfAbsent(equipo.getId(), k -> new HistoricoEquipo());
                        h.setEquipo(equipo);
                        if (equiposDeLaPartida.add(equipo.getId())) {
                            h.setPartidas(h.getPartidas() + 1);
                            h.setVictorias(h.getVictorias() + (l.victoria() ? 1 : 0));
                        }
                        h.setKills(h.getKills() + e.getKills());
                        h.setDeaths(h.getDeaths() + e.getDeaths());
                        h.setAssists(h.getAssists() + e.getAssists());
                        h.setPuntos(h.getPuntos().add(e.getPuntosFantasy()));
                    }
                    JugadorReal jugador = l.jugadorIdExterno() == null ? null : porIdExterno.get(l.jugadorIdExterno());
                    if (jugador == null) {
                        jugador = porNickname.get(clave(l.jugador()));
                    }
                    if (jugador == null) {
                        sinFicha.add(l.jugador());
                        continue;
                    }
                    String nombreEquipo = equipo == null ? l.equipo().trim() : equipo.getNombre();
                    HistoricoJugador h = deJugador.computeIfAbsent(jugador.getId() + "|" + nombreEquipo,
                            k -> new HistoricoJugador());
                    h.setJugador(jugador);
                    h.setEquipo(nombreEquipo);
                    h.setPartidas(h.getPartidas() + 1);
                    h.setVictorias(h.getVictorias() + (l.victoria() ? 1 : 0));
                    h.setKills(h.getKills() + e.getKills());
                    h.setDeaths(h.getDeaths() + e.getDeaths());
                    h.setAssists(h.getAssists() + e.getAssists());
                    h.setCs(h.getCs() + e.getCs());
                    h.setVisionScore(h.getVisionScore() + e.getVisionScore());
                    h.setPuntos(h.getPuntos().add(e.getPuntosFantasy()));
                    filasPartida.add(partida(jugador, split.getKey().nombre(), l, e, rival(l, lineas)));
                }
            }
            for (HistoricoJugador h : deJugador.values()) {
                h.setTemporada(config.anterior());
                h.setSplit(split.getKey().nombre());
                h.setOrden(orden);
                filasJugador.add(h);
            }
            for (HistoricoEquipo h : deEquipo.values()) {
                h.setTemporada(config.anterior());
                h.setSplit(split.getKey().nombre());
                h.setOrden(orden);
                filasEquipo.add(h);
            }
        }

        historicoJugadores.borrarTemporada(config.anterior());
        historicoEquipos.borrarTemporada(config.anterior());
        historicoPartidas.borrarTemporada(config.anterior());
        historicoJugadores.saveAll(filasJugador);
        historicoEquipos.saveAll(filasEquipo);
        historicoPartidas.saveAll(filasPartida);
        int numJugadores = (int) filasJugador.stream().map(h -> h.getJugador().getId()).distinct().count();
        int numEquipos = (int) filasEquipo.stream().map(h -> h.getEquipo().getId()).distinct().count();
        actividad.registrar(admin, TipoActividad.IMPORTACION, admin.nombre() + " trajo de Leaguepedia el historial de "
                + config.anterior() + ": " + partidas + " partidas, " + numJugadores + " jugadores y " + numEquipos + " equipos");
        return new ImportacionDto(partidas, numJugadores, numEquipos, List.copyOf(sinFicha));
    }

    private HistoricoPartida partida(JugadorReal jugador, String split, StatLine l, EstadisticaJugadorPartida e, String rival) {
        HistoricoPartida h = new HistoricoPartida();
        h.setJugador(jugador);
        h.setTemporada(config.anterior());
        h.setSplit(split);
        h.setFecha(l.fechaHora());
        h.setRival(rival);
        h.setCampeon(e.getCampeon());
        h.setKills(e.getKills());
        h.setDeaths(e.getDeaths());
        h.setAssists(e.getAssists());
        h.setCs(e.getCs());
        h.setVisionScore(e.getVisionScore());
        h.setVictoria(e.isVictoria());
        h.setPuntos(e.getPuntosFantasy());
        return h;
    }

    private static String rival(StatLine l, List<StatLine> partida) {
        return partida.stream().map(o -> o.equipo().trim()).filter(e -> !e.equalsIgnoreCase(l.equipo().trim()))
                .findFirst().orElse(null);
    }

    private static String clave(String nickname) {
        return nickname.trim().toLowerCase(Locale.ROOT);
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }
}
