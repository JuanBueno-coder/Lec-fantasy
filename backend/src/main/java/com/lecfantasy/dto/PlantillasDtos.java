package com.lecfantasy.dto;

import com.lecfantasy.domain.Posicion;
import com.lecfantasy.dto.CatalogoDtos.EquipoProDto;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Set;

/** Actualización de las plantillas de los equipos de la LEC al empezar un split. */
public final class PlantillasDtos {

    private PlantillasDtos() {
    }

    /**
     * Jugador de la lista que no está igual en la base de datos.
     * En las altas, posicionActual y equipoActual son null. desbloquear: estaba bloqueado y vuelve al mercado.
     */
    public record CambioDto(String nickname, Posicion posicion, String equipo, Posicion posicionActual,
                            EquipoProDto equipoActual, boolean desbloquear) {
    }

    /** Jugador que no está en la lista. enPlantillas: cuántos equipos fantasy lo tienen. */
    public record BajaDto(Long id, String nickname, Posicion posicion, EquipoProDto equipo, long enPlantillas) {
    }

    /** jornadaEnCurso: si hay una, no se puede aplicar (las bajas perderían los puntos de esa jornada). */
    public record RevisionDto(String nombre, boolean jornadaEnCurso, int sinCambios, List<CambioDto> cambios,
                              List<CambioDto> altas, List<BajaDto> bajas) {
    }

    /** Lo que el administrador ha dejado marcado: nicknames de cambios y altas, e ids de bajas. */
    public record AplicarRequest(@NotNull Set<String> jugadores, @NotNull Set<Long> bajas) {
    }

    public record AplicadoDto(int cambios, int altas, int bajas) {
    }
}
