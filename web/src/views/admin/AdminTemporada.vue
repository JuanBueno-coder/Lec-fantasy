<!-- Cambio de temporada en tres pasos: plantillas, historial de la anterior y reinicio de los equipos fantasy. -->
<template>
  <div>
    <h1>Nueva temporada</h1>
    <Alerta :mensaje="mensaje" :tipo="mensajeTipo" class="mb" />
    <div v-if="!e && !mensaje" class="cargando">Cargando…</div>
    <div v-if="e" class="pila">
      <section class="tarjeta">
        <div class="fila-entre">
          <h2>1. Plantillas de {{ e.nueva }}</h2>
          <span class="chip" :class="e.cambiosDePlantilla ? 'chip-naranja' : 'chip-verde'">
            {{ e.cambiosDePlantilla ? `${e.cambiosDePlantilla} cambios pendientes` : 'Al día' }}
          </span>
        </div>
        <p class="muted">Hazlo primero: los jugadores que no estén dados de alta no tendrán historial.</p>
        <RouterLink to="/admin/jugadores" class="btn btn-borde btn-peque">Ir a Actualizar plantillas</RouterLink>
      </section>

      <section class="tarjeta">
        <div class="fila-entre">
          <h2>2. Historial de {{ e.anterior }}</h2>
          <span class="chip" :class="e.jugadoresConHistorial ? 'chip-verde' : 'chip-naranja'">
            {{ e.jugadoresConHistorial ? `${e.jugadoresConHistorial} jugadores` : 'Sin datos' }}
          </span>
        </div>
        <p class="muted">Trae de Leaguepedia los tres splits y los guarda resumidos en la ficha de cada jugador y equipo.
          No da puntos a nadie. Puede tardar unos minutos y repetirlo sustituye lo anterior.</p>
        <button class="btn btn-peque" :disabled="imp.enCurso || ocupado" @click="traer">
          {{ imp.enCurso ? 'Trayendo historial…' : e.jugadoresConHistorial ? 'Volver a traer' : `Traer historial de ${e.anterior}` }}
        </button>
        <Alerta :mensaje="imp.error || ''" class="mt" />
        <template v-if="imp.resultado">
          <p class="mt">{{ imp.resultado.partidas }} partidas, {{ imp.resultado.jugadores }} jugadores y {{ imp.resultado.equipos }} equipos.</p>
          <p v-if="imp.resultado.sinFicha.length" class="tenue">Jugaron en {{ e.anterior }} pero no están en la web: {{ imp.resultado.sinFicha.join(', ') }}.</p>
        </template>
      </section>

      <section class="tarjeta peligro">
        <h2>3. Reiniciar</h2>
        <p class="muted">Borra la temporada {{ e.anterior }} del juego y todos empiezan igual. <b>No se puede deshacer sin una copia.</b></p>
        <ul class="lista">
          <li>{{ e.jornadas.length === 1 ? 'Se borra 1 jornada' : `Se borran ${e.jornadas.length} jornadas` }} con sus partidas y puntos<template v-if="e.jornadas.length">: {{ e.jornadas.join(', ') }}</template>.</li>
          <li>Los {{ e.equiposFantasy }} equipos fantasy quedan a 0 puntos, sin jugadores ({{ e.fichajes }} fichajes) y con el presupuesto inicial de su liga.</li>
          <li>Se borran sus mejoras ({{ e.mejoras }}) y sus movimientos, porque el dinero se devuelve entero.</li>
          <li>Los precios pasan a ser los de la tabla. Se borra su evolución anterior.</li>
          <li>Se conservan usuarios, ligas, noticias y las jornadas de {{ e.nueva }}.</li>
        </ul>
        <div class="copia">
          <button type="button" class="btn btn-borde btn-peque" :disabled="descargando" @click="descargarCopia">
            {{ descargando ? 'Preparando copia…' : copiaHecha ? '✓ Copia descargada' : 'Descargar copia de seguridad' }}
          </button>
          <span class="tenue">Archivo SQL con todo lo que cambia el reinicio. Ejecutarlo en la base de datos lo deja como está ahora.</span>
        </div>
        <Alerta v-if="e.bloqueo" :mensaje="e.bloqueo" tipo="aviso" />
        <form v-else class="confirmar" @submit.prevent="reiniciar">
          <div class="campo">
            <label for="conf">Escribe REINICIAR para confirmar</label>
            <input id="conf" v-model.trim="confirmacion" class="input" autocomplete="off" />
          </div>
          <button class="btn btn-rojo" :disabled="confirmacion !== 'REINICIAR' || ocupado">
            {{ ocupado ? 'Reiniciando…' : `Empezar la temporada ${e.nueva}` }}
          </button>
        </form>
      </section>

      <section v-if="e.jugadoresConHistorial" class="tarjeta">
        <h2>Precios de {{ e.nueva }}</h2>
        <p class="muted">8 M × la media del jugador en {{ e.anterior }} entre la media de todos, con un mínimo de 5 M y un máximo de 12 M.
          Con pocas partidas el precio se acerca a 8 M. Los que no jugaron en la LEC empiezan en 8 M.</p>
        <div class="tabla-scroll">
          <table class="tabla">
            <thead><tr><th>Rol</th><th>Jugador</th><th>Equipo</th><th class="num">Partidas</th><th class="num">Media</th><th class="num">Ahora</th><th class="num">Nuevo</th></tr></thead>
            <tbody>
              <tr v-for="p in e.precios" :key="p.jugadorId">
                <td><Posicion :posicion="p.posicion" /></td>
                <td class="negrita">{{ p.nickname }}</td>
                <td class="muted">{{ p.equipo || '—' }}</td>
                <td class="num">{{ p.partidas || '—' }}</td>
                <td class="num">{{ p.partidas ? decimal(p.media) : '—' }}</td>
                <td class="num muted">{{ millones(p.actual) }}</td>
                <td class="num negrita">{{ millones(p.nuevo) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import Alerta from '../../components/Alerta.vue'
import Posicion from '../../components/Posicion.vue'
import { api } from '../../api/cliente'
import { decimal, millones } from '../../utils/formato'

const e = ref(null)
const mensaje = ref('')
const mensajeTipo = ref('ok')
const confirmacion = ref('')
const ocupado = ref(false)
const descargando = ref(false)
const copiaHecha = ref(false)
const imp = computed(() => e.value?.importacion || {})
let temporizador = null

function fallo(err) {
  mensajeTipo.value = 'error'
  mensaje.value = err.message
}

// Mientras se trae el historial se consulta el estado cada pocos segundos
async function cargar() {
  clearTimeout(temporizador)
  try {
    e.value = await api.get('/admin/temporada')
    if (imp.value.enCurso) temporizador = setTimeout(cargar, 4000)
  } catch (err) {
    fallo(err)
  }
}

async function traer() {
  mensaje.value = ''
  ocupado.value = true
  try {
    await api.post('/admin/temporada/historial')
    await cargar()
  } catch (err) {
    fallo(err)
  } finally {
    ocupado.value = false
  }
}

async function descargarCopia() {
  mensaje.value = ''
  descargando.value = true
  try {
    const sql = await api.get('/admin/temporada/copia', undefined, { comoTexto: true })
    const url = URL.createObjectURL(new Blob([sql], { type: 'application/sql' }))
    const a = document.createElement('a')
    a.href = url
    a.download = `lec-fantasy-copia-${new Date().toISOString().slice(0, 16).replace(/[T:]/g, '-')}.sql`
    a.click()
    setTimeout(() => URL.revokeObjectURL(url), 10000)
    copiaHecha.value = true
  } catch (err) {
    fallo(err)
  } finally {
    descargando.value = false
  }
}

async function reiniciar() {
  mensaje.value = ''
  ocupado.value = true
  try {
    const r = await api.post('/admin/temporada/reiniciar', { confirmacion: confirmacion.value })
    confirmacion.value = ''
    mensajeTipo.value = 'ok'
    mensaje.value = `Temporada ${e.value.nueva} lista: ${r.equiposFantasy} equipos fantasy a cero y ${r.precios} precios actualizados.`
    window.scrollTo({ top: 0, behavior: 'smooth' })
    await cargar()
  } catch (err) {
    fallo(err)
  } finally {
    ocupado.value = false
  }
}

onMounted(cargar)
onUnmounted(() => clearTimeout(temporizador))
</script>

<style scoped>
h2 { margin: 0 0 6px; }
.lista { margin: 0 0 16px; padding-left: 20px; display: flex; flex-direction: column; gap: 6px; }
.peligro { border-color: var(--rojo, #e5484d); }
.copia { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin-bottom: 16px; }
.confirmar { display: flex; align-items: flex-end; gap: 12px; flex-wrap: wrap; }
.confirmar .campo { flex: 1; min-width: 220px; max-width: 340px; margin: 0; }
</style>
