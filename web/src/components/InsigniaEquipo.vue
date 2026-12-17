<template>
  <component :is="destino ? RouterLink : 'span'" :to="destino" class="insignia-equipo" :class="{ conNombre: nombre }"
             :title="destino ? `Ver ${equipo.nombre}` : undefined" :aria-label="destino ? `Ver ${equipo.nombre}` : undefined">
    <img v-if="equipo?.logoUrl && !fallo" :src="equipo.logoUrl" alt="" class="logo-eq" @error="fallo = true" />
    <span v-else class="caja" :style="{ background: color, color: textoColor }">{{ siglas }}</span>
    <span v-if="nombre" class="nombre">{{ textoNombre }}</span>
  </component>
</template>

<script setup>
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { colorEquipo, siglasEquipo } from '../utils/equipos'

const props = defineProps({
  equipo: { type: Object, default: null },
  nombre: { type: [Boolean, String], default: false },
  /** Logo y nombre llevan a la ficha del equipo */
  enlace: Boolean
})
const fallo = ref(false)
// Los partidos del calendario no llevan nuestro id: se enlaza por siglas (o nombre si no las hay)
const destino = computed(() => {
  const ref_ = props.equipo?.siglas || props.equipo?.nombre
  return props.enlace && ref_ ? { name: 'equipo-pro', params: { ref: ref_ } } : undefined
})
const siglas = computed(() => siglasEquipo(props.equipo))
const color = computed(() => (props.equipo ? colorEquipo(props.equipo) : 'var(--tarjeta-3)'))
// Amarillos y dorados con texto oscuro; el resto, blanco
const textoColor = computed(() => (/^#(F2DB00|F5D300|C9A227|D4A017)$/i.test(color.value) ? '#111' : '#fff'))
const textoNombre = computed(() => (props.nombre === 'siglas' ? siglas.value : props.equipo?.nombre || 'Sin equipo'))
</script>

<style scoped>
.insignia-equipo { display: inline-flex; align-items: center; gap: 8px; min-width: 0; vertical-align: middle; }
.caja, .logo-eq { width: 26px; height: 20px; border-radius: 4px; flex-shrink: 0; }
.caja { display: grid; place-items: center; font-size: 0.5rem; font-weight: 900; letter-spacing: 0.02em; }
.logo-eq { object-fit: contain; background: var(--tarjeta-3); }
.nombre { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
a.insignia-equipo { color: inherit; padding: 6px; margin: -6px; border-radius: 6px; }
a.insignia-equipo:hover { text-decoration: none; background: var(--acento-suave); }
a.insignia-equipo:hover .nombre { color: var(--acento-tinta); }
</style>
