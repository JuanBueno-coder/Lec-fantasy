package com.lecfantasy.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Una partida de un jugador en una temporada anterior. Solo informativo: no suma puntos. */
@Entity
@Table(name = "historico_partida")
@Getter
@Setter
@NoArgsConstructor
public class HistoricoPartida {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_historico")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_jugador_real")
    private JugadorReal jugador;

    private String temporada;
    private String split;
    private LocalDateTime fecha;
    private String rival;
    private String campeon;
    private int kills;
    private int deaths;
    private int assists;
    private int cs;
    private int visionScore;
    private boolean victoria;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal puntos = BigDecimal.ZERO;
}
