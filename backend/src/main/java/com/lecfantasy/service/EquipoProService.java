package com.lecfantasy.service;

import com.lecfantasy.common.ApiException;
import com.lecfantasy.domain.EquipoPro;
import com.lecfantasy.domain.EstadisticaJugadorPartida;
import com.lecfantasy.domain.PartidaReal;
import com.lecfantasy.dto.CatalogoDtos.EquipoProDto;
import com.lecfantasy.dto.CatalogoDtos.JugadorDto;
import com.lecfantasy.dto.EquipoProDtos.EquipoProDetalleDto;
import com.lecfantasy.dto.EquipoProDtos.PartidaEquipoDto;
import com.lecfantasy.dto.TemporadaDtos.HistoricoDto;
import com.lecfantasy.repository.EquipoProRepository;
import com.lecfantasy.repository.EstadisticaRepository;
import com.lecfantasy.repository.HistoricoEquipoRepository;
import com.lecfantasy.service.calendario.CalendarioService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

/** Ficha pública de un equipo de la LEC: plantilla y partidas jugadas. */
@Service
public class EquipoProService {

    private final EquipoProRepository equiposPro;
    private final EstadisticaRepository estadisticas;
    private final JugadorService jugadores;
    private final HistoricoEquipoRepository historico;

    public EquipoProService(EquipoProRepository equiposPro, EstadisticaRepository estadisticas, JugadorService jugadores,
                            HistoricoEquipoRepository historico) {
        this.historico = historico;
        this.equiposPro = equiposPro;
        this.estadisticas = estadisticas;
        this.jugadores = jugadores;
    }

    /** @param ref id, siglas o nombre (los partidos del calendario no llevan nuestro id) */
    @Transactional(readOnly = true)
    public EquipoProDetalleDto detalle(String ref) {
        EquipoPro equipo = buscar(ref.trim());
        List<JugadorDto> plantilla = jugadores.buscar(null, equipo.getId(), null, false).stream()
                .sorted(Comparator.comparing(JugadorDto::posicion)
                        .thenComparing(JugadorDto::partidasJugadas, Comparator.reverseOrder()))
                .toList();

        Map<Long, List<EstadisticaJugadorPartida>> porPartida = new LinkedHashMap<>();
        estadisticas.findByEquipoPro(equipo.getId())
                .forEach(e -> porPartida.computeIfAbsent(e.getPartida().getId(), k -> new ArrayList<>()).add(e));
        List<PartidaEquipoDto> partidas = porPartida.values().stream().map(stats -> partida(equipo, stats)).toList();
        return new EquipoProDetalleDto(EquipoProDto.ofNullable(equipo), plantilla, partidas,
                historico.findByEquipoIdOrderByTemporadaDescOrdenAsc(equipo.getId()).stream().map(HistoricoDto::of).toList());
    }

    private static PartidaEquipoDto partida(EquipoPro equipo, List<EstadisticaJugadorPartida> stats) {
        PartidaReal p = stats.get(0).getPartida();
        boolean azul = p.getEquipoAzul() != null && p.getEquipoAzul().getId().equals(equipo.getId());
        return new PartidaEquipoDto(p.getId(), p.getJornada().getNombre(), p.getFechaHora(),
                EquipoProDto.ofNullable(azul ? p.getEquipoRojo() : p.getEquipoAzul()),
                stats.get(0).isVictoria(),
                stats.stream().mapToInt(EstadisticaJugadorPartida::getKills).sum(),
                stats.stream().mapToInt(EstadisticaJugadorPartida::getDeaths).sum(),
                stats.stream().mapToInt(EstadisticaJugadorPartida::getAssists).sum(),
                stats.stream().map(EstadisticaJugadorPartida::getPuntosFantasy).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private EquipoPro buscar(String ref) {
        if (ref.matches("\\d{1,18}")) {
            return equiposPro.findById(Long.valueOf(ref)).orElseThrow(() -> ApiException.noEncontrado("Equipo"));
        }
        String nombre = CalendarioService.normalizar(ref);
        List<EquipoPro> todos = equiposPro.findAll();
        return todos.stream().filter(e -> ref.equalsIgnoreCase(e.getSiglas())).findFirst()
                .or(() -> todos.stream().filter(e -> !nombre.isEmpty()
                        && nombre.equals(CalendarioService.normalizar(e.getNombre()))).findFirst())
                .orElseThrow(() -> ApiException.noEncontrado("Equipo"));
    }
}
