package com.lecfantasy.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Resumen de un equipo de la LEC en un split de una temporada anterior. Solo informativo. */
@Entity
@Table(name = "historico_equipo")
@Getter
@Setter
@NoArgsConstructor
public class HistoricoEquipo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_historico")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_equipo_pro")
    private EquipoPro equipo;

    private String temporada;
    private String split;
    /** Orden del split dentro de la temporada. */
    private int orden;
    private int partidas;
    private int victorias;
    private int kills;
    private int deaths;
    private int assists;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal puntos = BigDecimal.ZERO;
}
