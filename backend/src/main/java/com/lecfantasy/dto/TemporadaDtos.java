package com.lecfantasy.dto;

import com.lecfantasy.domain.HistoricoEquipo;
import com.lecfantasy.domain.HistoricoJugador;
import com.lecfantasy.domain.HistoricoPartida;
import com.lecfantasy.domain.Posicion;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Temporadas anteriores (historial) y cambio de temporada. */
public final class TemporadaDtos {

    private TemporadaDtos() {
    }

    /** Resumen de un split. equipo, cs y visionScore son null en el historial de un equipo. */
    public record HistoricoDto(String temporada, String split, String equipo, int partidas, int victorias,
                               int kills, int deaths, int assists, Integer cs, Integer visionScore, BigDecimal puntos) {

        public static HistoricoDto of(HistoricoJugador h) {
            return new HistoricoDto(h.getTemporada(), h.getSplit(), h.getEquipo(), h.getPartidas(), h.getVictorias(),
                    h.getKills(), h.getDeaths(), h.getAssists(), h.getCs(), h.getVisionScore(), h.getPuntos());
        }

        public static HistoricoDto of(HistoricoEquipo h) {
            return new HistoricoDto(h.getTemporada(), h.getSplit(), null, h.getPartidas(), h.getVictorias(),
                    h.getKills(), h.getDeaths(), h.getAssists(), null, null, h.getPuntos());
        }
    }

    /** Partida de una temporada anterior, para la gráfica de la ficha. */
    public record PartidaAnteriorDto(String temporada, String split, LocalDateTime fecha, String rival, String campeon,
                                     int kills, int deaths, int assists, int cs, int visionScore, boolean victoria,
                                     BigDecimal puntos) {

        public static PartidaAnteriorDto of(HistoricoPartida h) {
            return new PartidaAnteriorDto(h.getTemporada(), h.getSplit(), h.getFecha(), h.getRival(), h.getCampeon(),
                    h.getKills(), h.getDeaths(), h.getAssists(), h.getCs(), h.getVisionScore(), h.isVictoria(),
                    h.getPuntos());
        }
    }

    /** sinFicha: jugadores de esa temporada que no están en la base de datos (no se guardan). */
    public record ImportacionDto(int partidas, int jugadores, int equipos, List<String> sinFicha) {
    }

    /** Última importación del historial; resultado o error se rellenan al terminar. */
    public record EstadoImportacionDto(boolean enCurso, LocalDateTime fin, ImportacionDto resultado, String error) {
    }

    /** partidas y media: las de la temporada anterior (0 si no jugó en la LEC). */
    public record PrecioDto(Long jugadorId, String nickname, Posicion posicion, String equipo, int partidas,
                            BigDecimal media, BigDecimal actual, BigDecimal nuevo) {
    }

    /**
     * Lo que hará el cambio de temporada.
     *
     * @param bloqueo             por qué no se puede reiniciar todavía (null si se puede)
     * @param cambiosDePlantilla  cambios, altas y bajas pendientes en «Actualizar plantillas»
     * @param jornadas            jornadas de la temporada anterior que se borran
     * @param precios             solo jugadores en el mercado, del más caro al más barato
     */
    public record EstadoTemporadaDto(String anterior, String nueva, EstadoImportacionDto importacion,
                                     int jugadoresConHistorial, int cambiosDePlantilla, String bloqueo,
                                     List<String> jornadas, long equiposFantasy, long fichajes, long mejoras,
                                     List<PrecioDto> precios) {
    }

    public record ReiniciarRequest(@NotBlank String confirmacion) {
    }

    public record ReinicioDto(int jornadas, int equiposFantasy, int precios) {
    }
}
