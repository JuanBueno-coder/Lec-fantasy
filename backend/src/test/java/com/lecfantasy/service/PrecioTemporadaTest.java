package com.lecfantasy.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Precios de inicio de temporada según el rendimiento de la anterior. */
class PrecioTemporadaTest {

    private static final BigDecimal INICIAL = new BigDecimal("8000000");
    private static final BigDecimal MEDIA = new BigDecimal("25");

    @Test
    void segunLaMediaDelJugador() {
        assertThat(precio(90, 25)).isEqualByComparingTo("8000000");
        // 100 partidas en total con el ajuste: (90·30 + 10·25) / 100 = 29,5 → 8 M × 1,18
        assertThat(precio(90, 30)).isEqualByComparingTo("9400000");
        assertThat(precio(90, 20)).isEqualByComparingTo("6600000");
    }

    @Test
    void pocasPartidasSeQuedanCercaDelValorInicial() {
        assertThat(precio(2, 50)).isEqualByComparingTo("9300000");
        assertThat(precio(0, 0)).isEqualByComparingTo("8000000");
    }

    @Test
    void tieneMinimoYMaximo() {
        assertThat(precio(90, 60)).isEqualByComparingTo("12000000");
        assertThat(precio(90, 5)).isEqualByComparingTo("5000000");
    }

    private static BigDecimal precio(int partidas, int media) {
        return TemporadaService.precio(INICIAL, partidas, BigDecimal.valueOf((long) partidas * media), MEDIA);
    }
}
