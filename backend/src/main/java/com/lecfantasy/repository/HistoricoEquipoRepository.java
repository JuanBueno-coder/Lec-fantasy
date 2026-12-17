package com.lecfantasy.repository;

import com.lecfantasy.domain.HistoricoEquipo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HistoricoEquipoRepository extends JpaRepository<HistoricoEquipo, Long> {

    List<HistoricoEquipo> findByEquipoIdOrderByTemporadaDescOrdenAsc(Long equipoId);

    @Modifying
    @Query("delete from HistoricoEquipo h where h.temporada = :temporada")
    void borrarTemporada(@Param("temporada") String temporada);
}
