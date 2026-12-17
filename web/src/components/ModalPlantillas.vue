<!--
  Revisión de las plantillas del split (administración): cambios de equipo, altas y bajas respecto a la
  base de datos. Todo viene marcado; el administrador desmarca lo que no quiera aplicar.
-->
<template>
  <Modal :abierto="abierto" :titulo="revision ? `Plantillas · ${revision.nombre}` : 'Plantillas'" ancho="720px" @cerrar="$emit('cerrar')">
    <div v-if="cargando" class="cargando">Comparando plantillas…</div>
    <template v-else-if="revision">
      <p v-if="!total" class="sin-margen">Las plantillas ya están al día: {{ revision.sinCambios }} jugadores sin cambios.</p>
      <template v-else>
        <p class="muted">Desmarca lo que no quieras aplicar. {{ revision.sinCambios }} jugadores siguen igual.</p>
        <Alerta v-if="revision.jornadaEnCurso" class="mb"
                mensaje="Hay una jornada en curso: podrás aplicar los cambios cuando termine." />
        <section v-for="g in grupos" :key="g.id" class="grupo">
          <div class="fila-entre">
            <h3>{{ g.titulo }} ({{ g.marcados }} de {{ g.lista.length }})</h3>
            <button type="button" class="btn btn-oscuro btn-peque" @click="alternarGrupo(g)">
              {{ g.marcados ? 'Desmarcar' : 'Marcar' }} todos
            </button>
          </div>
          <p class="tenue">{{ g.ayuda }}</p>
          <label v-for="j in g.lista" :key="j.clave" class="linea">
            <input v-model="marcados" type="checkbox" :value="j.clave" />
            <span class="pos">{{ j.posicion }}</span>
            <b>{{ j.nickname }}</b>
            <span class="muted">{{ j.detalle }}</span>
          </label>
        </section>
      </template>
    </template>
    <Alerta :mensaje="error" class="mt" />
    <button v-if="total" class="btn btn-bloque mt" :disabled="!marcados.length || aplicando || revision.jornadaEnCurso" @click="aplicar">
      {{ aplicando ? 'Aplicando…' : `Aplicar ${marcados.length} ${marcados.length === 1 ? 'cambio' : 'cambios'}` }}
    </button>
  </Modal>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import Alerta from './Alerta.vue'
import Modal from './Modal.vue'
import { api } from '../api/cliente'

const props = defineProps({ abierto: Boolean })
const emit = defineEmits(['cerrar', 'aplicado'])

const revision = ref(null)
const marcados = ref([])
const cargando = ref(false)
const aplicando = ref(false)
const error = ref('')

const nombreEquipo = (e) => e?.nombre || 'Sin equipo'
function detalleCambio(c) {
  const partes = []
  if (c.equipoActual?.nombre !== c.equipo) partes.push(`${nombreEquipo(c.equipoActual)} → ${c.equipo}`)
  if (c.posicionActual !== c.posicion) partes.push(`${c.posicionActual} → ${c.posicion}`)
  if (c.desbloquear) partes.push('vuelve al mercado')
  return partes.join(' · ')
}
function detalleBaja(b) {
  const n = b.enPlantillas
  return nombreEquipo(b.equipo) + (n ? ` · fichado por ${n} ${n === 1 ? 'equipo' : 'equipos'}` : '')
}

const grupos = computed(() => {
  const r = revision.value
  if (!r) return []
  return [
    { id: 'cambios', titulo: 'Cambian de equipo', ayuda: 'Conservan su precio, sus puntos y siguen con quien los tenga fichados.',
      lista: r.cambios.map((c) => ({ ...c, clave: `j:${c.nickname}`, detalle: detalleCambio(c) })) },
    { id: 'altas', titulo: 'Altas', ayuda: 'Entran al mercado con el valor inicial.',
      lista: r.altas.map((c) => ({ ...c, clave: `j:${c.nickname}`, detalle: c.equipo })) },
    { id: 'bajas', titulo: 'Bajas', ayuda: 'Se bloquean: salen del mercado y de todas las plantillas, y cada mánager recupera su valor actual.',
      lista: r.bajas.map((b) => ({ ...b, clave: `b:${b.id}`, detalle: detalleBaja(b) })) }
  ].filter((g) => g.lista.length)
    .map((g) => ({ ...g, marcados: g.lista.filter((j) => marcados.value.includes(j.clave)).length }))
})
const total = computed(() => grupos.value.reduce((n, g) => n + g.lista.length, 0))

function alternarGrupo(g) {
  const claves = g.lista.map((j) => j.clave)
  const resto = marcados.value.filter((c) => !claves.includes(c))
  marcados.value = g.marcados ? resto : [...resto, ...claves]
}

watch(() => props.abierto, async (abierto) => {
  if (!abierto) return
  error.value = ''
  revision.value = null
  cargando.value = true
  try {
    revision.value = await api.get('/admin/plantillas')
    marcados.value = grupos.value.flatMap((g) => g.lista.map((j) => j.clave))
  } catch (e) {
    error.value = e.message
  } finally {
    cargando.value = false
  }
})

async function aplicar() {
  error.value = ''
  aplicando.value = true
  const de = (prefijo) => marcados.value.filter((c) => c.startsWith(prefijo)).map((c) => c.slice(2))
  try {
    emit('aplicado', await api.post('/admin/plantillas', { jugadores: de('j:'), bajas: de('b:').map(Number) }))
  } catch (e) {
    error.value = e.message
  } finally {
    aplicando.value = false
  }
}
</script>

<style scoped>
.grupo { margin-top: 18px; }
.grupo h3 { margin: 0; }
.grupo p { margin: 4px 0 8px; }
.linea {
  display: grid; grid-template-columns: 18px 38px minmax(90px, auto) 1fr; align-items: center; gap: 10px;
  padding: 8px 4px; border-top: 1px solid var(--borde); font-size: 0.9rem; cursor: pointer;
}
.linea input { accent-color: var(--acento); }
.linea .muted { text-align: right; }
.pos { font-size: 0.72rem; font-weight: 700; color: var(--texto-3); }
</style>
