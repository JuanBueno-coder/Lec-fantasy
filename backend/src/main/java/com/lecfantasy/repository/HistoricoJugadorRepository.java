package com.lecfantasy.repository;

import com.lecfantasy.domain.HistoricoJugador;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HistoricoJugadorRepository extends JpaRepository<HistoricoJugador, Long> {

    List<HistoricoJugador> findByJugadorIdOrderByTemporadaDescOrdenAsc(Long jugadorId);

    List<HistoricoJugador> findByTemporada(String temporada);

    @Modifying
    @Query("delete from HistoricoJugador h where h.temporada = :temporada")
    void borrarTemporada(@Param("temporada") String temporada);
}
