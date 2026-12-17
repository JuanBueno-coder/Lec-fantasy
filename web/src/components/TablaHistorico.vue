<!-- Temporadas anteriores de un jugador o de un equipo, por split. Solo informativo: no suma puntos. -->
<template>
  <section v-for="t in temporadas" :key="t.temporada" class="tarjeta mt">
    <h2>Temporada {{ t.temporada }}</h2>
    <div class="tabla-scroll">
      <table class="tabla">
        <thead>
          <tr>
            <th>Split</th><th v-if="conEquipo">Equipo</th><th class="num">Partidas</th><th class="num">Victorias</th>
            <th>K / D / A</th><th v-if="conEquipo" class="num">CS</th><th v-if="conEquipo" class="num">Visión</th>
            <th class="num">Media</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(f, i) in t.filas" :key="i" :class="{ total: f.total }">
            <td>{{ f.split }}</td>
            <td v-if="conEquipo">{{ f.equipo }}</td>
            <td class="num">{{ f.partidas }}</td>
            <td class="num">{{ Math.round((f.victorias / f.partidas) * 100) }} %</td>
            <td>{{ porPartida(f, 'kills') }} / {{ porPartida(f, 'deaths') }} / {{ porPartida(f, 'assists') }}</td>
            <td v-if="conEquipo" class="num">{{ porPartida(f, 'cs') }}</td>
            <td v-if="conEquipo" class="num">{{ porPartida(f, 'visionScore') }}</td>
            <td class="num negrita">{{ porPartida(f, 'puntos') }} pts</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p class="tenue nota">Datos por partida, de Leaguepedia (sin multikills ni first blood). No cuentan para los puntos de esta temporada.</p>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { decimal } from '../utils/formato'

const props = defineProps({
  /** Lista «temporadas» de la ficha */
  datos: { type: Array, default: () => [] },
  /** Ficha de jugador: con equipo, CS y visión */
  conEquipo: Boolean
})

const SUMABLES = ['partidas', 'victorias', 'kills', 'deaths', 'assists', 'cs', 'visionScore', 'puntos']
const porPartida = (f, k) => decimal(Number(f[k]) / f.partidas)
const temporadas = computed(() => {
  const grupos = {}
  props.datos.forEach((d) => (grupos[d.temporada] ||= []).push(d))
  return Object.keys(grupos).sort().reverse().map((temporada) => {
    const filas = grupos[temporada]
    if (filas.length < 2) return { temporada, filas }
    const total = { split: 'Total', equipo: '', total: true }
    SUMABLES.forEach((k) => { total[k] = filas.reduce((s, f) => s + Number(f[k] || 0), 0) })
    return { temporada, filas: [...filas, total] }
  })
})
</script>

<style scoped>
.total td { font-weight: 700; border-top: 2px solid var(--borde); }
.nota { margin: 12px 0 0; font-size: 0.78rem; }
</style>
