package com.lecfantasy.service.calendario;

import java.time.Instant;

/**
 * Un partido de la LEC en el calendario (puede ser un Bo1, Bo3...).
 *
 * @param id     el de PandaScore; negativo si el partido solo está en el calendario oficial
 * @param estado not_started, running, finished, postponed o canceled
 * @param semana semana de competición según el calendario oficial (null si no está en él)
 */
public record PartidoCalendario(long id, Instant fecha, String estado, Equipo equipoA, Equipo equipoB,
                                Integer marcadorA, Integer marcadorB, Long ganadorId, int mejorDe,
                                String competicion, Integer semana) {

    /** id es el de PandaScore, no el de nuestra base de datos (negativo si viene del calendario oficial). */
    public record Equipo(long id, String nombre, String siglas, String logoUrl) {

        /** Mismo equipo por siglas o por nombre ("GIANTX" y "GiantX" son el mismo). */
        boolean esEl(Equipo otro) {
            return (siglas != null && siglas.equalsIgnoreCase(otro.siglas))
                    || CalendarioService.normalizar(nombre).equals(CalendarioService.normalizar(otro.nombre));
        }
    }

    /** El mismo partido con la semana y la competición del calendario oficial. */
    PartidoCalendario conOficial(PartidoCalendario oficial) {
        // Se respeta el orden oficial de los equipos (izquierda – derecha)
        boolean girado = !equipoA.esEl(oficial.equipoA);
        return new PartidoCalendario(id, fecha, estado, girado ? equipoB : equipoA, girado ? equipoA : equipoB,
                girado ? marcadorB : marcadorA, girado ? marcadorA : marcadorB, ganadorId, oficial.mejorDe,
                oficial.competicion, oficial.semana);
    }

    boolean mismosEquipos(PartidoCalendario otro) {
        return (equipoA.esEl(otro.equipoA) && equipoB.esEl(otro.equipoB))
                || (equipoA.esEl(otro.equipoB) && equipoB.esEl(otro.equipoA));
    }

    public boolean cancelado() {
        return "canceled".equals(estado);
    }
}
