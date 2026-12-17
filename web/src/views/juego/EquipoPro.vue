<!-- Ficha de un equipo de la LEC: plantilla, rendimiento, próximos partidos y partidas jugadas. -->
<template>
  <div>
    <div class="migas">
      <RouterLink to="/jornadas">Calendario</RouterLink> / <b>{{ e?.nombre || '…' }}</b>
    </div>
    <div v-if="cargando" class="cargando">Cargando…</div>
    <Alerta :mensaje="error" class="mb" />
    <template v-if="datos && !cargando">
      <section class="tarjeta heroe" :style="{ '--color-equipo': colorEquipo(e) }">
        <span class="escudo">
          <img v-if="e.logoUrl && !falloLogo" :src="e.logoUrl" alt="" @error="falloLogo = true" />
          <template v-else>{{ siglasEquipo(e) }}</template>
        </span>
        <div class="identidad">
          <span class="kicker">Equipo de la LEC · {{ siglasEquipo(e) }}</span>
          <h1 class="nombre">{{ e.nombre }}</h1>
          <span class="muted">
            {{ datos.plantilla.length }} jugadores<template v-if="mios"> · <span class="texto-acento">{{ mios }} {{ mios === 1 ? 'tuyo' : 'tuyos' }}</span></template>
          </span>
        </div>
        <div class="cifras">
          <div><span class="micro">Partidas V – D</span><span class="cifra">{{ n ? `${victorias} – ${n - victorias}` : '—' }}</span></div>
          <div><span class="micro">Puntos por partida</span><span class="cifra">{{ n ? decimal(mediaPuntos) : '—' }}</span></div>
          <div><span class="micro">Valor de la plantilla</span><span class="cifra">{{ millones(valor) }}</span></div>
        </div>
      </section>

      <section class="tarjeta mt">
        <h2>Plantilla</h2>
        <div v-if="datos.plantilla.length" class="plantilla">
          <RouterLink v-for="j in datos.plantilla" :key="j.id" :to="`/jugadores/${j.id}`" class="jugador">
            <AvatarJugador :jugador="j" class="anillo foto" />
            <span class="micro">{{ NOMBRE_POSICION[j.posicion] }}</span>
            <b class="nick">{{ j.nickname }}<Icono v-if="misJugadores.has(j.id)" nombre="estrella" :tam="13" class="mio" /></b>
            <span class="precio">{{ millones(j.valorMercado) }}</span>
            <span class="tenue">{{ j.partidasJugadas ? `${decimal(mediaJugador(j))} pts de media` : 'Sin partidas' }}</span>
          </RouterLink>
        </div>
        <p v-else class="vacio">Este equipo no tiene jugadores en el mercado.</p>
        <p v-if="mios" class="tenue nota"><Icono nombre="estrella" :tam="12" class="mio" /> Lo tienes fichado en alguna de tus ligas.</p>
      </section>

      <div class="grid grid-2 mt">
        <section class="tarjeta">
          <h2>Próximos partidos</h2>
          <div v-for="p in proximos" :key="p.id" class="proximo">
            <span class="tenue">{{ fechaHora(p.fecha) }}</span>
            <span class="rival"><span class="tenue">vs</span> <InsigniaEquipo :equipo="rivalDe(p)" nombre enlace /></span>
            <span v-if="p.estado === 'running'" class="chip chip-solido">Directo</span>
            <span v-else class="tenue">Bo{{ p.mejorDe }}</span>
          </div>
          <p v-if="!proximos.length" class="vacio">No hay partidos programados.</p>
        </section>

        <section class="tarjeta">
          <h2>Rendimiento</h2>
          <span class="micro">Puntos del equipo por partida · últimas {{ barras.length }}</span>
          <GraficoBarras class="mt" :datos="barras" :formato="(v) => puntos(v) + ' pts'" descripcion="Puntos del equipo por partida" />
        </section>
      </div>

      <section class="tarjeta mt">
        <h2>Partidas</h2>
        <div class="tabla-scroll">
          <table class="tabla">
            <thead><tr><th>Fecha</th><th>Jornada</th><th>Rival</th><th>Resultado</th><th>K / D / A</th><th class="num">Puntos</th></tr></thead>
            <tbody>
              <tr v-for="p in datos.partidas" :key="p.partidaId" class="clicable" @click="router.push(`/partidas/${p.partidaId}`)">
                <td class="muted">{{ fecha(p.fecha) }}</td>
                <td>{{ p.jornada }}</td>
                <td><InsigniaEquipo :equipo="p.rival" nombre /></td>
                <td :class="p.victoria ? 'sube' : 'baja'">{{ p.victoria ? 'Victoria' : 'Derrota' }}</td>
                <td>{{ p.kills }}/{{ p.deaths }}/{{ p.assists }}</td>
                <td class="num negrita">{{ puntos(p.puntos) }}</td>
              </tr>
              <tr v-if="!n"><td colspan="6" class="vacio">Todavía no ha jugado ninguna partida.</td></tr>
            </tbody>
          </table>
        </div>
      </section>

      <TablaHistorico :datos="datos.temporadas" />
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Alerta from '../../components/Alerta.vue'
import AvatarJugador from '../../components/AvatarJugador.vue'
import GraficoBarras from '../../components/GraficoBarras.vue'
import Icono from '../../components/Icono.vue'
import InsigniaEquipo from '../../components/InsigniaEquipo.vue'
import TablaHistorico from '../../components/TablaHistorico.vue'
import { api } from '../../api/cliente'
import { useJuego } from '../../stores/juego'
import { colorEquipo, siglasEquipo } from '../../utils/equipos'
import { decimal, fecha, fechaHora, mediaJugador, millones, NOMBRE_POSICION, puntos } from '../../utils/formato'

const MAX_PROXIMOS = 5
const route = useRoute()
const router = useRouter()
const juego = useJuego()
const datos = ref(null)
const calendario = ref([])
const cargando = ref(true)
const error = ref('')
const falloLogo = ref(false)

const e = computed(() => datos.value?.equipo)
const n = computed(() => datos.value?.partidas.length || 0)
const victorias = computed(() => datos.value.partidas.filter((p) => p.victoria).length)
const mediaPuntos = computed(() => datos.value.partidas.reduce((s, p) => s + Number(p.puntos), 0) / n.value)
const valor = computed(() => datos.value.plantilla.reduce((s, j) => s + Number(j.valorMercado), 0))
const misJugadores = computed(() => new Set(Object.values(juego.equipos).flatMap((q) => q.plantilla || []).map((p) => p.jugador.id)))
const mios = computed(() => datos.value.plantilla.filter((j) => misJugadores.value.has(j.id)).length)

// El calendario no lleva nuestro id de equipo: se cruza por siglas
const esEste = (q) => siglasEquipo(q) === siglasEquipo(e.value)
const rivalDe = (p) => (esEste(p.equipoA) ? p.equipoB : p.equipoA)
const proximos = computed(() => calendario.value
  .filter((p) => !['finished', 'canceled'].includes(p.estado) && (esEste(p.equipoA) || esEste(p.equipoB)))
  .slice(0, MAX_PROXIMOS))

const barras = computed(() => datos.value.partidas.slice(0, 10).reverse().map((p) => ({
  etiqueta: `${p.jornada} · ${fecha(p.fecha)}`,
  corta: siglasEquipo(p.rival),
  valor: Number(p.puntos),
  detalle: `vs ${siglasEquipo(p.rival)} · ${p.victoria ? 'Victoria' : 'Derrota'}`
})))

async function cargar() {
  const ref_ = route.params.ref
  cargando.value = true
  error.value = ''
  falloLogo.value = false
  datos.value = null
  try {
    const [ficha, cal] = await Promise.all([
      api.get(`/equipos-pro/${encodeURIComponent(ref_)}`),
      api.get('/calendario').catch(() => []),
      juego.cargar().catch(() => {})
    ])
    if (ref_ !== route.params.ref) return // se ha pasado a otro equipo mientras cargaba
    datos.value = ficha
    calendario.value = cal
  } catch (err) {
    error.value = err.message
  } finally {
    if (ref_ === route.params.ref) cargando.value = false
  }
}

onMounted(cargar)
watch(() => route.params.ref, (r) => { if (r && route.name === 'equipo-pro') cargar() })
</script>

<style scoped>
.heroe {
  display: flex; align-items: center; gap: 22px; flex-wrap: wrap; padding: 24px;
  background: linear-gradient(100deg, color-mix(in srgb, var(--color-equipo) 22%, var(--tarjeta)), var(--tarjeta) 55%);
}
.escudo {
  width: 104px; height: 104px; padding: 14px; border-radius: 18px; flex-shrink: 0; display: grid; place-items: center;
  background: var(--tarjeta-3); border: 2px solid var(--color-equipo); font-family: var(--fuente-titulo); font-weight: 800; font-size: 1.4rem;
}
.escudo img { width: 100%; height: 100%; min-height: 0; object-fit: contain; }
.identidad { flex: 1; min-width: 220px; display: flex; flex-direction: column; gap: 2px; }
.nombre { font-size: clamp(2rem, 4.6vw, 3.1rem); margin: 0; }
.cifras { display: flex; gap: 28px; flex-wrap: wrap; }
.cifras > div { display: flex; flex-direction: column; gap: 2px; }
.cifras .cifra { font-size: 1.9rem; }

.plantilla { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 12px; }
.jugador {
  display: flex; flex-direction: column; align-items: center; gap: 3px; padding: 18px 10px; text-align: center; color: var(--texto);
  border: 1px solid var(--borde); border-radius: var(--radio-peque); background: var(--tarjeta-2); transition: border-color 0.2s, transform 0.2s;
}
.jugador:hover { text-decoration: none; border-color: var(--acento-borde); transform: translateY(-2px); }
.jugador .foto { width: 76px; height: 76px; border-radius: 50%; font-size: 1.3rem; margin-bottom: 8px; }
.nick { display: inline-flex; align-items: center; gap: 5px; font-size: 1.05rem; }
.precio { font-weight: 700; }
.jugador .tenue { font-size: 0.76rem; }
.mio { color: var(--acento-tinta); }
.nota { display: flex; align-items: center; gap: 6px; margin: 12px 0 0; }

.proximo { display: grid; grid-template-columns: 118px 1fr auto; align-items: center; gap: 10px; padding: 11px 4px; border-top: 1px solid var(--borde); }
.rival { display: flex; align-items: center; gap: 12px; min-width: 0; font-weight: 700; }
@media (max-width: 640px) {
  .heroe { padding: 18px; gap: 14px; }
  .escudo { width: 72px; height: 72px; padding: 10px; font-size: 1.1rem; }
  .identidad { min-width: 180px; }
  .cifras { gap: 18px; }
  .cifras .cifra { font-size: 1.4rem; }
  .plantilla { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .proximo { grid-template-columns: 104px 1fr auto; }
}
</style>
