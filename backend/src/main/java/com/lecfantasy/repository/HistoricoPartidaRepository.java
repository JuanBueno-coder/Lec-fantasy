package com.lecfantasy.repository;

import com.lecfantasy.domain.HistoricoPartida;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HistoricoPartidaRepository extends JpaRepository<HistoricoPartida, Long> {

    /** Las últimas, de la más reciente a la más antigua: de sobra para la gráfica de la ficha. */
    List<HistoricoPartida> findTop20ByJugadorIdOrderByFechaDesc(Long jugadorId);

    @Modifying
    @Query("delete from HistoricoPartida h where h.temporada = :temporada")
    void borrarTemporada(@Param("temporada") String temporada);
}
