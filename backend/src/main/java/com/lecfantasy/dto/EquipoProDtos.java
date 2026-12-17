package com.lecfantasy.dto;

import com.lecfantasy.dto.CatalogoDtos.EquipoProDto;
import com.lecfantasy.dto.CatalogoDtos.JugadorDto;
import com.lecfantasy.dto.TemporadaDtos.HistoricoDto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Ficha de un equipo de la LEC. */
public final class EquipoProDtos {

    private EquipoProDtos() {
    }

    /** plantilla: ordenada por rol, sin los jugadores retirados del mercado. partidas: de la más reciente a la más antigua. temporadas: anteriores, por split. */
    public record EquipoProDetalleDto(EquipoProDto equipo, List<JugadorDto> plantilla, List<PartidaEquipoDto> partidas,
                                      List<HistoricoDto> temporadas) {
    }

    /** Una partida desde el punto de vista del equipo. puntos: suma de los puntos fantasy de sus jugadores. */
    public record PartidaEquipoDto(Long partidaId, String jornada, LocalDateTime fecha, EquipoProDto rival,
                                   boolean victoria, int kills, int deaths, int assists, BigDecimal puntos) {
    }
}
