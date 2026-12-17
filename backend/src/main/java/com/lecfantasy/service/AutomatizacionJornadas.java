package com.lecfantasy.service;

import com.lecfantasy.config.AppProperties;
import com.lecfantasy.domain.EstadoJornada;
import com.lecfantasy.domain.TipoActividad;
import com.lecfantasy.dto.JornadaDtos.JornadaDto;
import com.lecfantasy.security.AuthUser;
import com.lecfantasy.service.calendario.CalendarioService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * Lleva las jornadas solas, sin que el administrador tenga que pulsar nada:
 * <ol>
 *   <li><b>Calendario</b> (al arrancar y cada día): crea las jornadas del calendario oficial y, si hay
 *       token de PandaScore, las de las próximas semanas que no estén en él.</li>
 *   <li><b>Inicio</b> (cada hora): el día de inicio de una jornada programada la pone EN_CURSO,
 *       lo que cierra el mercado y las alineaciones.</li>
 *   <li><b>Importación y cierre</b> (por defecto, cada día a las 9:00): para cada jornada en curso
 *       que ya ha terminado, importa las partidas de Leaguepedia y la finaliza (puntos, mejoras y
 *       precios). Si Leaguepedia todavía no tiene las partidas, la deja en curso y lo vuelve a
 *       intentar en la siguiente ejecución.</li>
 * </ol>
 * Las horas se interpretan en la zona configurada (Europe/Madrid). Cada paso usa los mismos
 * métodos que los botones del panel de administración y queda en el registro de actividad como
 * "El sistema (automático)".
 */
@Service
public class AutomatizacionJornadas {

    private static final Logger log = LoggerFactory.getLogger(AutomatizacionJornadas.class);

    private final JornadaService jornadas;
    private final ActividadService actividad;
    private final CalendarioService calendario;
    private final AppProperties.Automatizacion config;
    private final FotoJugadorService fotos;
    private final boolean fotosAutomaticas;
    private volatile Ejecucion ultima;

    public AutomatizacionJornadas(JornadaService jornadas, ActividadService actividad, CalendarioService calendario,
                                  AppProperties props, FotoJugadorService fotos) {
        this.fotos = fotos;
        this.fotosAutomaticas = props.leaguepedia() != null && props.leaguepedia().fotosAutomaticas();
        this.calendario = calendario;
        this.jornadas = jornadas;
        this.actividad = actividad;
        this.config = props.automatizacion();
    }

    /** Resumen de una ejecución (lo muestra el panel de administración). */
    public record Ejecucion(LocalDateTime fecha, boolean manual, List<String> acciones) {
    }

    /** calendario: true si hay token de PandaScore para crear las jornadas solas. */
    public record Estado(boolean habilitada, String zona, String cronInicio, String cronImportacion,
                         String cronCalendario, boolean finalizar, boolean calendario, Ejecucion ultima) {
    }

    public Estado estado() {
        return new Estado(config.habilitada(), config.zona(), config.cronInicio(), config.cronImportacion(),
                config.cronCalendario(), config.finalizar(), calendario.disponible(), ultima);
    }

    // ------------------------- Tareas programadas -------------------------

    @Scheduled(cron = "${app.automatizacion.cron-inicio}", zone = "${app.automatizacion.zona}")
    public void tareaInicio() {
        if (config.habilitada()) {
            List<String> acciones = new ArrayList<>();
            iniciarPendientes(acciones);
            if (!acciones.isEmpty()) {
                guardar(null, acciones);
            }
        }
    }

    /** Tras desplegar un calendario nuevo, sus jornadas aparecen sin esperar a la tarea diaria. */
    @EventListener(ApplicationReadyEvent.class)
    public void alArrancar() {
        if (config.habilitada()) {
            List<String> acciones = new ArrayList<>();
            crearDelCalendarioOficial(acciones);
            if (!acciones.isEmpty()) {
                guardar(null, acciones);
            }
        }
    }

    @Scheduled(cron = "${app.automatizacion.cron-calendario}", zone = "${app.automatizacion.zona}")
    public void tareaCalendario() {
        if (config.habilitada()) {
            List<String> acciones = new ArrayList<>();
            crearDesdeCalendario(acciones);
            if (!acciones.isEmpty()) {
                guardar(null, acciones);
            }
        }
    }

    @Scheduled(cron = "${app.automatizacion.cron-importacion}", zone = "${app.automatizacion.zona}")
    public void tareaImportacion() {
        if (config.habilitada()) {
            List<String> acciones = hacerTodo();
            if (!acciones.isEmpty()) {
                guardar(null, acciones); // corre cada día: si no hay nada que hacer no ensucia el registro
            }
        }
    }

    /** Botón "Ejecutar ahora" del panel: hace todos los pasos ahora mismo. */
    public Ejecucion ejecutar(AuthUser admin) {
        List<String> acciones = hacerTodo();
        if (acciones.isEmpty()) {
            acciones.add("Nada que hacer: no hay jornadas nuevas en el calendario, ni terminadas, ni que empiecen hoy.");
        }
        return guardar(admin, acciones);
    }

    // ------------------------- Pasos -------------------------

    private List<String> hacerTodo() {
        List<String> acciones = new ArrayList<>();
        crearDesdeCalendario(acciones);
        importarYCerrarTerminadas(acciones);
        completarFotos(acciones); // los jugadores nuevos que haya traído la importación
        iniciarPendientes(acciones); // tras cerrar una jornada puede tocar empezar la siguiente
        return acciones;
    }

    private void crearDelCalendarioOficial(List<String> acciones) {
        try {
            acciones.addAll(calendario.crearJornadasOficiales());
        } catch (RuntimeException e) {
            log.warn("No se pudieron crear las jornadas del calendario oficial", e);
            acciones.add("Calendario oficial: error (" + e.getMessage() + ").");
        }
    }

    private void crearDesdeCalendario(List<String> acciones) {
        crearDelCalendarioOficial(acciones);
        if (!calendario.disponible()) {
            return;
        }
        try {
            acciones.addAll(calendario.crearJornadas());
        } catch (RuntimeException e) {
            log.warn("No se pudo leer el calendario de PandaScore", e);
            acciones.add("Calendario de PandaScore: error (" + e.getMessage() + ").");
        }
    }

    private void importarYCerrarTerminadas(List<String> acciones) {
        LocalDate hoy = hoy();
        for (JornadaDto j : jornadas.listar()) {
            if (j.estado() != EstadoJornada.EN_CURSO || !j.fechaFin().isBefore(hoy)) {
                continue;
            }
            try {
                var r = jornadas.importarLeaguepedia(null, j.id());
                acciones.add("«" + j.nombre() + "»: " + r.partidasImportadas() + " partidas nuevas de Leaguepedia ("
                        + r.partidasYaExistentes() + " ya estaban).");
                if (jornadas.numeroPartidas(j.id()) == 0) {
                    acciones.add("«" + j.nombre() + "»: Leaguepedia aún no tiene partidas; se reintentará en la próxima ejecución.");
                    continue;
                }
                if (config.finalizar()) {
                    var fin = jornadas.finalizar(null, j.id());
                    acciones.add("«" + j.nombre() + "» finalizada: " + fin.equiposPuntuados() + " equipos puntuados, "
                            + fin.preciosActualizados() + " precios actualizados.");
                } else {
                    acciones.add("«" + j.nombre() + "» importada; pendiente de que un administrador la finalice.");
                }
            } catch (RuntimeException e) {
                log.warn("No se pudo procesar la jornada {} automáticamente", j.id(), e);
                acciones.add("«" + j.nombre() + "»: error al importar (" + e.getMessage() + "). Se reintentará.");
            }
        }
    }

    private void completarFotos(List<String> acciones) {
        if (!fotosAutomaticas) {
            return;
        }
        try {
            if (!fotos.faltanFotos()) {
                return;
            }
            // En segundo plano: con el límite de Leaguepedia puede tardar minutos. Si trae alguna,
            // queda en el registro de actividad como «El sistema trajo de Leaguepedia N foto(s)...»
            fotos.lanzar(null, false);
            acciones.add("Fotos de Leaguepedia: buscando en segundo plano las de los jugadores que no tienen.");
        } catch (RuntimeException e) {
            // Las fotos no son imprescindibles: un fallo aquí no debe parar las jornadas
            log.warn("No se pudieron traer las fotos de Leaguepedia", e);
        }
    }

    private void iniciarPendientes(List<String> acciones) {
        LocalDate hoy = hoy();
        List<JornadaDto> todas = jornadas.listar();
        if (todas.stream().anyMatch(j -> j.estado() == EstadoJornada.EN_CURSO)) {
            return; // solo puede haber una jornada en curso
        }
        todas.stream()
                .filter(j -> j.estado() == EstadoJornada.PROGRAMADA && !j.fechaInicio().isAfter(hoy))
                .findFirst()
                .ifPresent(j -> {
                    try {
                        jornadas.iniciar(null, j.id());
                        acciones.add("«" + j.nombre() + "» iniciada: mercado y alineaciones cerrados.");
                    } catch (RuntimeException e) {
                        log.warn("No se pudo iniciar la jornada {} automáticamente", j.id(), e);
                        acciones.add("«" + j.nombre() + "»: no se pudo iniciar (" + e.getMessage() + ").");
                    }
                });
    }

    private Ejecucion guardar(AuthUser admin, List<String> acciones) {
        ultima = new Ejecucion(LocalDateTime.now(ZoneOffset.UTC), admin != null, List.copyOf(acciones));
        acciones.forEach(a -> log.info("Automatización de jornadas: {}", a));
        actividad.registrar(admin, TipoActividad.JORNADA, (admin == null ? "Automatización: " : admin.nombre()
                + " ejecutó la automatización: ") + String.join(" ", acciones));
        return ultima;
    }

    private LocalDate hoy() {
        return LocalDate.now(ZoneId.of(config.zona()));
    }
}
