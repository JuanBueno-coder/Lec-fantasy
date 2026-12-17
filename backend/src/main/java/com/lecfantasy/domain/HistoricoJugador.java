package com.lecfantasy.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Resumen de un jugador en un split de una temporada anterior. Solo informativo: no suma puntos. */
@Entity
@Table(name = "historico_jugador")
@Getter
@Setter
@NoArgsConstructor
public class HistoricoJugador {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_historico")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_jugador_real")
    private JugadorReal jugador;

    private String temporada;
    private String split;
    /** Orden del split dentro de la temporada. */
    private int orden;
    /** Nombre del equipo con el que jugó. */
    private String equipo;
    private int partidas;
    private int victorias;
    private int kills;
    private int deaths;
    private int assists;
    private int cs;
    private int visionScore;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal puntos = BigDecimal.ZERO;
}
