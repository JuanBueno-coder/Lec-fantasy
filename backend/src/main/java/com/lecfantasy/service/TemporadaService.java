package com.lecfantasy.service;

import com.lecfantasy.common.ApiException;
import com.lecfantasy.config.AppProperties;
import com.lecfantasy.domain.*;
import com.lecfantasy.dto.PlantillasDtos.RevisionDto;
import com.lecfantasy.dto.TemporadaDtos.*;
import com.lecfantasy.repository.*;
import com.lecfantasy.security.AuthUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * Cambio de temporada: borra las jornadas de la anterior, deja a todos los equipos fantasy sin jugadores,
 * con 0 puntos y su presupuesto inicial, y fija los precios según el rendimiento de la temporada anterior.
 * No se puede deshacer, así que pide una confirmación escrita y no deja hacerlo con la nueva ya empezada.
 */
@Service
public class TemporadaService {

    static final String CONFIRMACION = "REINICIAR";
    static final BigDecimal PRECIO_MINIMO = new BigDecimal("5000000");
    static final BigDecimal PRECIO_MAXIMO = new BigDecimal("12000000");
    private static final BigDecimal REDONDEO = new BigDecimal("100000");
    /**
     * Partidas «de media» que se suman a cada jugador: con pocas partidas el precio se queda cerca del
     * inicial, para que uno que jugó dos buenas no sea el más caro.
     */
    static final int PARTIDAS_DE_AJUSTE = 10;

    private final JornadaRepository jornadas;
    private final EquipoFantasyRepository equipos;
    private final PlantillaJugadorRepository plantillas;
    private final MejoraAplicadaRepository mejoras;
    private final TransaccionRepository transacciones;
    private final PuntuacionJornadaRepository puntuaciones;
    private final HistorialValorRepository historialValor;
    private final JugadorRealRepository jugadores;
    private final HistoricoJugadorRepository historico;
    private final HistoricoService importacion;
    private final PlantillasService plantillasLec;
    private final ActividadService actividad;
    private final AppProperties.Temporada config;
    private final BigDecimal valorInicial;

    public TemporadaService(JornadaRepository jornadas, EquipoFantasyRepository equipos,
                            PlantillaJugadorRepository plantillas, MejoraAplicadaRepository mejoras,
                            TransaccionRepository transacciones, PuntuacionJornadaRepository puntuaciones,
                            HistorialValorRepository historialValor, JugadorRealRepository jugadores,
                            HistoricoJugadorRepository historico, HistoricoService importacion,
                            PlantillasService plantillasLec, ActividadService actividad, AppProperties props) {
        this.jornadas = jornadas;
        this.equipos = equipos;
        this.plantillas = plantillas;
        this.mejoras = mejoras;
        this.transacciones = transacciones;
        this.puntuaciones = puntuaciones;
        this.historialValor = historialValor;
        this.jugadores = jugadores;
        this.historico = historico;
        this.importacion = importacion;
        this.plantillasLec = plantillasLec;
        this.actividad = actividad;
        this.config = props.temporada();
        this.valorInicial = props.juego().valorInicialJugador();
    }

    private record Rendimiento(int partidas, BigDecimal puntos) {

        Rendimiento mas(HistoricoJugador h) {
            return new Rendimiento(partidas + h.getPartidas(), puntos.add(h.getPuntos()));
        }
    }

    @Transactional(readOnly = true)
    public EstadoTemporadaDto estado() {
        Map<Long, Rendimiento> rendimiento = rendimiento();
        BigDecimal media = mediaGeneral(rendimiento);
        List<PrecioDto> precios = jugadores.buscar(null, null, null, false).stream()
                .map(j -> {
                    Rendimiento r = rendimiento.get(j.getId());
                    return new PrecioDto(j.getId(), j.getNickname(), j.getPosicion(),
                            j.getEquipoPro() == null ? null : j.getEquipoPro().getNombre(),
                            r == null ? 0 : r.partidas(),
                            r == null ? BigDecimal.ZERO : dividir(r.puntos(), r.partidas()).setScale(1, RoundingMode.HALF_UP),
                            j.getValorMercado(), precio(r, media));
                })
                .sorted(Comparator.comparing(PrecioDto::nuevo).reversed().thenComparing(PrecioDto::nickname))
                .toList();
        RevisionDto revision = plantillasLec.revisar();
        return new EstadoTemporadaDto(config.anterior(), config.nueva(), importacion.estado(), rendimiento.size(),
                revision.cambios().size() + revision.altas().size() + revision.bajas().size(),
                bloqueo(rendimiento), jornadasAnteriores().stream().map(Jornada::getNombre).toList(),
                equipos.count(), plantillas.count(), mejoras.count(), precios);
    }

    /** Todo en una transacción: si algo falla, no se cambia nada. */
    @Transactional
    public ReinicioDto reiniciar(AuthUser admin, String confirmacion) {
        if (!CONFIRMACION.equals(confirmacion.trim())) {
            throw ApiException.peticionInvalida("Escribe " + CONFIRMACION + " para confirmar");
        }
        Map<Long, Rendimiento> rendimiento = rendimiento();
        String bloqueo = bloqueo(rendimiento);
        if (bloqueo != null) {
            throw ApiException.conflicto(bloqueo);
        }
        List<Long> antiguas = jornadasAnteriores().stream().map(Jornada::getId).toList();

        mejoras.deleteAllInBatch();
        plantillas.deleteAllInBatch();
        transacciones.deleteAllInBatch();
        puntuaciones.deleteAllInBatch();
        historialValor.deleteAllInBatch();
        if (!antiguas.isEmpty()) {
            jornadas.deleteAllByIdInBatch(antiguas); // las partidas y estadísticas caen en cascada
        }

        List<EquipoFantasy> todos = equipos.findAll();
        for (EquipoFantasy e : todos) {
            e.setPuntosTotales(BigDecimal.ZERO);
            e.setDineroDisponible(e.getGrupo().getPresupuestoInicial());
        }
        BigDecimal media = mediaGeneral(rendimiento);
        List<JugadorReal> todosJugadores = jugadores.findAll();
        for (JugadorReal j : todosJugadores) {
            j.setValorMercado(precio(rendimiento.get(j.getId()), media));
            j.setValorAnterior(null);
        }
        actividad.registrar(admin, TipoActividad.JORNADA, admin.nombre() + " empezó la temporada " + config.nueva()
                + ": " + antiguas.size() + " jornadas antiguas borradas, " + todos.size()
                + " equipos fantasy a cero y precios según " + config.anterior());
        return new ReinicioDto(antiguas.size(), todos.size(), todosJugadores.size());
    }

    /** Motivo por el que no se puede reiniciar, o null. */
    private String bloqueo(Map<Long, Rendimiento> rendimiento) {
        if (jornadas.existsByEstado(EstadoJornada.EN_CURSO)) {
            return "Hay una jornada en curso.";
        }
        boolean empezada = jornadas.findAllByOrderByFechaInicioAsc().stream().anyMatch(j ->
                j.getEstado() == EstadoJornada.FINALIZADA && !j.getFechaInicio().isBefore(inicio()));
        if (empezada) {
            return "La temporada " + config.nueva() + " ya tiene jornadas cerradas: reiniciar borraría sus puntos.";
        }
        if (importacion.estado().enCurso()) {
            return "Se está trayendo el historial de " + config.anterior() + ".";
        }
        if (rendimiento.isEmpty()) {
            return "Trae antes el historial de " + config.anterior() + ": los precios salen de ahí.";
        }
        return null;
    }

    private List<Jornada> jornadasAnteriores() {
        return jornadas.findAllByOrderByFechaInicioAsc().stream()
                .filter(j -> j.getFechaInicio().isBefore(inicio())).toList();
    }

    private LocalDate inicio() {
        return LocalDate.parse(config.inicio());
    }

    private Map<Long, Rendimiento> rendimiento() {
        Map<Long, Rendimiento> mapa = new HashMap<>();
        for (HistoricoJugador h : historico.findByTemporada(config.anterior())) {
            mapa.merge(h.getJugador().getId(), new Rendimiento(h.getPartidas(), h.getPuntos()), (r, nuevo) -> r.mas(h));
        }
        return mapa;
    }

    private static BigDecimal mediaGeneral(Map<Long, Rendimiento> rendimiento) {
        int partidas = rendimiento.values().stream().mapToInt(Rendimiento::partidas).sum();
        BigDecimal puntos = rendimiento.values().stream().map(Rendimiento::puntos).reduce(BigDecimal.ZERO, BigDecimal::add);
        return dividir(puntos, partidas);
    }

    /**
     * Valor inicial × (media del jugador / media de todos), entre 5 M y 12 M: quien hizo un 20 % más de
     * puntos que la media vale un 20 % más. Sin partidas, el valor inicial.
     */
    private BigDecimal precio(Rendimiento r, BigDecimal media) {
        return precio(valorInicial, r == null ? 0 : r.partidas(), r == null ? BigDecimal.ZERO : r.puntos(), media);
    }

    static BigDecimal precio(BigDecimal valorInicial, int partidas, BigDecimal puntos, BigDecimal media) {
        if (partidas == 0 || media.signum() <= 0) {
            return valorInicial.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal ajustada = dividir(puntos.add(media.multiply(BigDecimal.valueOf(PARTIDAS_DE_AJUSTE))),
                partidas + PARTIDAS_DE_AJUSTE);
        return valorInicial.multiply(ajustada).divide(media, 4, RoundingMode.HALF_UP)
                .divide(REDONDEO, 0, RoundingMode.HALF_UP).multiply(REDONDEO)
                .max(PRECIO_MINIMO).min(PRECIO_MAXIMO).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal dividir(BigDecimal a, int b) {
        return b == 0 ? BigDecimal.ZERO : a.divide(BigDecimal.valueOf(b), 4, RoundingMode.HALF_UP);
    }
}
