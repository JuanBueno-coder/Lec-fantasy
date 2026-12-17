<!--
  Calendario de la LEC por jornadas: los partidos oficiales de cada una (día, hora, marcador) y, cuando
  se importan los resultados, cada partida con sus estadísticas.
-->
<template>
  <div>
    <h1>Calendario</h1>
    <p class="muted">Los partidos de la LEC por jornadas, en hora de Madrid. La alineación se cierra a las 00:00 del día en que empieza cada jornada.</p>
    <div v-if="cargando" class="cargando">Cargando…</div>
    <Alerta :mensaje="error" />
    <div v-if="!cargando && !error && !jornadas.length" class="tarjeta vacio">Todavía no hay jornadas.</div>
    <div class="pila">
      <div v-for="j in jornadas" :key="j.id" class="tarjeta">
        <button type="button" class="cabecera" :aria-expanded="abierta === j.id" @click="alternar(j)">
          <span>
            <span class="titulo">{{ j.nombre }}</span>
            <span class="tenue">
              {{ fecha(j.fechaInicio) }} – {{ fecha(j.fechaFin) }}<template v-if="series[j.id].total"> · {{ series[j.id].total }} partidos</template>
            </span>
          </span>
          <span class="fila">
            <span class="chip" :class="claseEstado[j.estado]">{{ ESTADO_JORNADA[j.estado] }}</span>
            <span class="muted" aria-hidden="true">{{ abierta === j.id ? '▲' : '▼' }}</span>
          </span>
        </button>

        <div v-if="abierta === j.id" class="mt">
          <section v-for="d in series[j.id].dias" :key="d.dia" class="dia">
            <h2>{{ d.titulo }}</h2>
            <div v-for="p in d.partidos" :key="p.id" class="serie" :class="{ vivo: p.estado === 'running' }">
              <span class="hora">
                <span v-if="p.estado === 'running'" class="chip chip-solido">Directo</span>
                <template v-else>{{ AVISO[p.estado] || hora(p.fecha) }}</template>
              </span>
              <span class="lado izq" :class="{ gana: gana(p, p.equipoA) }"><InsigniaEquipo :equipo="p.equipoA" nombre="siglas" enlace /></span>
              <span class="marcador">{{ conMarcador(p) ? `${p.marcadorA} – ${p.marcadorB}` : 'vs' }}</span>
              <span class="lado" :class="{ gana: gana(p, p.equipoB) }"><InsigniaEquipo :equipo="p.equipoB" nombre="siglas" enlace /></span>
              <span class="tenue formato">Bo{{ p.mejorDe }}</span>
            </div>
          </section>

          <template v-if="j.estado !== 'PROGRAMADA' || !series[j.id].total">
            <h2 v-if="series[j.id].total && partidas[j.id]?.length">Partidas y estadísticas</h2>
            <div v-if="!partidas[j.id]" class="cargando">Cargando partidas…</div>
            <div v-else-if="!partidas[j.id].length" class="tenue">Las estadísticas aparecerán cuando se importen los resultados.</div>
            <div v-else class="pila partidas">
              <RouterLink v-for="p in partidas[j.id]" :key="p.id" :to="`/partidas/${p.id}`" class="partida">
                <span class="tenue">{{ fechaHora(p.fechaHora) }}</span>
                <span class="enfrentamiento">
                  <b :class="{ 'texto-acento': p.ganador?.id === p.equipoAzul?.id }">{{ p.equipoAzul?.nombre || '?' }}</b>
                  <span class="muted">vs</span>
                  <b :class="{ 'texto-acento': p.ganador?.id === p.equipoRojo?.id }">{{ p.equipoRojo?.nombre || '?' }}</b>
                </span>
                <span class="tenue">{{ duracion(p.duracionSegundos) }}</span>
              </RouterLink>
            </div>
          </template>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import Alerta from '../../components/Alerta.vue'
import InsigniaEquipo from '../../components/InsigniaEquipo.vue'
import { api } from '../../api/cliente'
import { ESTADO_JORNADA, diaIso, diaTexto, fecha, fechaHora, hora } from '../../utils/formato'

const claseEstado = { PROGRAMADA: 'chip-acento', EN_CURSO: 'chip-naranja', FINALIZADA: 'chip-verde' }
const AVISO = { postponed: 'Aplazado', canceled: 'Cancelado' }
const jornadas = ref([])
const calendario = ref([])
const partidas = reactive({})
const abierta = ref(null)
const cargando = ref(true)
const error = ref('')

const duracion = (s) => (s ? `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}` : '')
const conMarcador = (p) => p.marcadorA !== null && p.marcadorB !== null && ['running', 'finished'].includes(p.estado)
const gana = (p, equipo) => p.ganadorId !== null && p.ganadorId === equipo.id

// Partidos del calendario que caen dentro de cada jornada, agrupados por día
const series = computed(() => Object.fromEntries(jornadas.value.map((j) => {
  const dias = []
  let total = 0
  calendario.value.forEach((p) => {
    const dia = diaIso(p.fecha)
    if (dia < j.fechaInicio || dia > j.fechaFin) return
    if (dias.at(-1)?.dia !== dia) dias.push({ dia, titulo: diaTexto(p.fecha), partidos: [] })
    dias.at(-1).partidos.push(p)
    total++
  })
  return [j.id, { dias, total }]
})))

async function alternar(j) {
  abierta.value = abierta.value === j.id ? null : j.id
  if (abierta.value && !partidas[j.id]) {
    try {
      partidas[j.id] = await api.get(`/jornadas/${j.id}/partidas`)
    } catch (e) {
      error.value = e.message
    }
  }
}

onMounted(async () => {
  try {
    const [lista, cal] = await Promise.all([
      api.get('/jornadas'),
      api.get('/calendario', { completo: true }).catch(() => [])
    ])
    calendario.value = cal
    // Primero la que se juega y las próximas en orden; después las terminadas, de la más reciente a la más antigua
    const pendientes = lista.filter((j) => j.estado !== 'FINALIZADA')
    jornadas.value = [...pendientes, ...lista.filter((j) => j.estado === 'FINALIZADA').reverse()]
    const actual = jornadas.value.find((j) => j.estado === 'EN_CURSO') || jornadas.value[0]
    if (actual) alternar(actual)
  } catch (e) {
    error.value = e.message
  } finally {
    cargando.value = false
  }
})
</script>

<style scoped>
.cabecera {
  display: flex; justify-content: space-between; align-items: center; gap: 12px; width: 100%; padding: 0;
  background: none; border: 0; color: inherit; font: inherit; text-align: left; cursor: pointer;
}
.titulo { display: block; font-family: var(--fuente-titulo); font-weight: 700; font-size: 1.1rem; }
h2 { margin: 0 0 4px; font-size: 0.9rem; }
.dia { margin-bottom: 18px; }
.serie {
  display: grid; grid-template-columns: 90px 1fr 56px 1fr 40px; align-items: center; gap: 10px;
  padding: 10px 4px; border-top: 1px solid var(--borde); font-weight: 700;
}
.serie.vivo { background: var(--acento-suave); }
.hora { font-variant-numeric: tabular-nums; font-weight: 600; }
.lado { color: var(--texto-2); }
.lado.izq { justify-self: end; }
.lado.izq :deep(.insignia-equipo) { flex-direction: row-reverse; }
.lado.gana { color: var(--acento-tinta); }
.marcador { text-align: center; font-variant-numeric: tabular-nums; }
.formato { text-align: right; font-weight: 500; }
.partidas { gap: 6px; }
.partida { display: grid; grid-template-columns: 140px 1fr 60px; gap: 12px; align-items: center; padding: 10px 12px; border-radius: 8px; background: var(--fondo); color: var(--texto); }
.partida:hover { text-decoration: none; outline: 1px solid var(--acento); }
.enfrentamiento { display: flex; gap: 10px; justify-content: center; flex-wrap: wrap; }
@media (max-width: 600px) {
  .partida { grid-template-columns: 1fr; text-align: center; }
  .serie { grid-template-columns: 62px 1fr 44px 1fr; gap: 6px; }
  .formato { display: none; }
  .hora .chip { padding: 2px 5px; font-size: 0.58rem; letter-spacing: 0; }
}
</style>
