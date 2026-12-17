package com.lecfantasy.service.calendario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lecfantasy.config.AppProperties;
import com.lecfantasy.domain.EquipoPro;
import com.lecfantasy.domain.EstadoJornada;
import com.lecfantasy.dto.JornadaDtos.JornadaDto;
import com.lecfantasy.dto.JornadaDtos.JornadaRequest;
import com.lecfantasy.repository.EquipoProRepository;
import com.lecfantasy.service.JornadaService;
import com.lecfantasy.service.calendario.PartidoCalendario.Equipo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Calendario oficial del Winter 2027: datos, jornadas que crea y mezcla con PandaScore. */
class CalendarioOficialTest {

    private final PandaScoreClient pandascore = mock(PandaScoreClient.class);
    private final JornadaService jornadas = mock(JornadaService.class);
    private final EquipoProRepository equipos = mock(EquipoProRepository.class);
    private final List<JornadaDto> creadas = new ArrayList<>();
    private CalendarioOficial oficial;
    private CalendarioService servicio;

    @BeforeEach
    void preparar() {
        AppProperties props = new AppProperties(null, null, null, null, null, null, null, null,
                new AppProperties.Automatizacion(true, "Europe/Madrid", "-", "-", "-", true),
                new AppProperties.PandaScore("http://localhost:9", "", null, "LEC", 21),
                new AppProperties.Calendario("calendario/lec-2027-winter.json"), null, null);
        when(jornadas.listar()).thenAnswer(i -> List.copyOf(creadas));
        when(jornadas.crear(any(), any())).thenAnswer(i -> {
            JornadaRequest r = i.getArgument(1);
            JornadaDto j = new JornadaDto(creadas.size() + 1L, r.nombre(), r.fechaInicio(), r.fechaFin(),
                    EstadoJornada.PROGRAMADA, null, null);
            creadas.add(j);
            return j;
        });
        oficial = new CalendarioOficial(new ObjectMapper(), props);
        servicio = new CalendarioService(oficial, pandascore, jornadas, equipos, props);
    }

    @Test
    void tieneLos41PartidosSinEnfrentamientosRepetidos() {
        List<PartidoCalendario> p = oficial.partidos();
        assertThat(p).hasSize(41).allMatch(x -> x.mejorDe() == 3);
        assertThat(p.stream().collect(Collectors.groupingBy(PartidoCalendario::semana, Collectors.counting())))
                .containsEntry(1, 8L).containsEntry(2, 11L).containsEntry(3, 11L).containsEntry(4, 11L);
        Set<Set<String>> cruces = new HashSet<>();
        p.forEach(x -> cruces.add(Set.of(x.equipoA().siglas(), x.equipoB().siglas())));
        assertThat(cruces).hasSize(41);
        // 17:00 en Madrid (invierno) = 16:00 UTC
        assertThat(p.get(0).fecha()).isEqualTo(Instant.parse("2027-01-15T16:00:00Z"));
        assertThat(p.get(0).equipoA().siglas()).isEqualTo("VIT");
        assertThat(p.get(40).fecha()).isEqualTo(Instant.parse("2027-02-08T18:15:00Z"));
    }

    @Test
    void creaUnaJornadaPorSemanaHastaElLunes() {
        assertThat(servicio.crearJornadasOficiales(LocalDate.of(2026, 12, 17))).hasSize(4);
        assertThat(creadas).extracting(j -> j.nombre() + " " + j.fechaInicio() + " " + j.fechaFin()).containsExactly(
                "Semana 1 · LEC Winter 2027 2027-01-15 2027-01-18",
                "Semana 2 · LEC Winter 2027 2027-01-21 2027-01-25",
                "Semana 3 · LEC Winter 2027 2027-01-28 2027-02-01",
                "Semana 4 · LEC Winter 2027 2027-02-04 2027-02-08");
        // No se duplican
        assertThat(servicio.crearJornadasOficiales(LocalDate.of(2026, 12, 18))).isEmpty();
    }

    @Test
    void noCreaSemanasYaEmpezadas() {
        servicio.crearJornadasOficiales(LocalDate.of(2027, 1, 22));
        assertThat(creadas).extracting(JornadaDto::fechaInicio)
                .containsExactly(LocalDate.of(2027, 1, 28), LocalDate.of(2027, 2, 4));
    }

    @Test
    void laSemanaDePandaScoreNoSeParteEnElLunes() {
        assertThat(servicio.porSemanas(oficial.partidos())).extracting(List::size).containsExactly(8, 11, 11, 11);
    }

    @Test
    void completaElOficialConPandaScore() {
        // El mismo VIT–GX al revés, retrasado media hora y terminado; y un partido que no está en el oficial
        Equipo gx = new Equipo(1, "GIANTX", "GX", null);
        Equipo vit = new Equipo(2, "Team Vitality", "VIT", null);
        Equipo kc = new Equipo(3, "Karmine Corp", "KC", null);
        PartidoCalendario jugado = new PartidoCalendario(100, Instant.parse("2027-01-15T16:30:00Z"), "finished",
                gx, vit, 1, 2, 2L, 3, "Winter 2027", null);
        PartidoCalendario extra = new PartidoCalendario(101, Instant.parse("2027-02-20T16:00:00Z"), "not_started",
                vit, kc, null, null, null, 3, "Winter 2027", null);

        List<PartidoCalendario> r = CalendarioService.combinar(oficial.partidos(), List.of(jugado, extra));

        assertThat(r).hasSize(42);
        PartidoCalendario primero = r.get(0);
        assertThat(primero.id()).isEqualTo(100);
        assertThat(primero.semana()).isEqualTo(1);
        assertThat(primero.equipoA().siglas()).isEqualTo("VIT");
        assertThat(primero.marcadorA()).isEqualTo(2);
        assertThat(primero.marcadorB()).isEqualTo(1);
        assertThat(primero.fecha()).isEqualTo(jugado.fecha());
        assertThat(r.get(41).semana()).isNull();
    }

    @Test
    void sinPandaScoreSeVeElOficialConNuestrosLogos() {
        EquipoPro navi = new EquipoPro("Natus Vincere");
        navi.setSiglas("Navi");
        navi.setLogoUrl("https://cdn/navi.png");
        when(equipos.findAll()).thenReturn(List.of(navi));

        assertThat(servicio.todos()).hasSize(41)
                .filteredOn(p -> p.equipoB().siglas().equals("NAVI")).isNotEmpty()
                .allMatch(p -> "https://cdn/navi.png".equals(p.equipoB().logoUrl()));
    }
}
