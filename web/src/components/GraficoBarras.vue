<template>
  <div>
    <div v-if="datos.length" class="barras" :class="{ inclinado: inclinar }" :style="{ height: alto + 'px' }">
      <div class="columnas" role="img" :aria-label="descripcion">
        <div v-if="conMedia" class="media" :style="{ bottom: altura(media) }"><span>Media {{ formato(media) }}</span></div>
        <div v-for="(d, i) in datos" :key="i" class="columna" :class="{ pulsable: d.partidaId }"
             @mouseenter="activo = i" @mouseleave="activo = null" @click="$emit('pulsar', d)">
          <div class="barra" :class="{ tenue: Number(d.valor) <= 0 || d.victoria === false, activa: activo === i }"
               :style="{ height: altura(d.valor) }" />
          <span class="eje">{{ d.corta || i + 1 }}</span>
          <div v-if="activo === i" class="tooltip" :class="lado(i)">
            <span class="micro">{{ d.etiqueta }}</span>
            <b>{{ formato(d.valor) }}</b>
            <span v-if="d.detalle" class="tenue">{{ d.detalle }}</span>
          </div>
        </div>
      </div>
    </div>
    <p v-else class="tenue vacio-barras">{{ vacio }}</p>
    <div v-if="conResultado" class="leyenda">
      <span><i class="muestra" /> Victoria</span>
      <span><i class="muestra tenue" /> Derrota</span>
    </div>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  /** [{ etiqueta, corta, valor, detalle, victoria, partidaId }]; con «victoria» las derrotas salen apagadas */
  datos: { type: Array, required: true },
  formato: { type: Function, default: (v) => v },
  /** Alto de las barras, sin contar las etiquetas */
  alto: { type: Number, default: 110 },
  descripcion: { type: String, default: 'Puntos por partida' },
  vacio: { type: String, default: 'Todavía no hay partidas.' },
  /** Etiquetas en diagonal, para nombres largos (campeones) */
  inclinar: Boolean,
  /** Línea con la media de los valores */
  verMedia: Boolean
})
defineEmits(['pulsar'])
const activo = ref(null)
const max = computed(() => Math.max(1, ...props.datos.map((d) => Number(d.valor))))
const media = computed(() => props.datos.reduce((s, d) => s + Number(d.valor), 0) / props.datos.length)
const conMedia = computed(() => props.verMedia && props.datos.length > 1 && media.value > 0)
const conResultado = computed(() => props.datos.some((d) => typeof d.victoria === 'boolean'))
// Las partidas con puntos negativos o cero se ven como una barra mínima apagada
const altura = (v) => `${Math.max(4, (Math.max(0, Number(v)) / max.value) * 100)}%`
// El cuadro no se sale de la tarjeta: en los extremos se alinea con la barra
const lado = (i) => {
  const pos = (i + 0.5) / props.datos.length
  return pos < 0.35 ? 'izq' : pos > 0.65 ? 'der' : ''
}
</script>

<style scoped>
.barras { margin-bottom: 22px; }
.barras.inclinado { margin-bottom: 74px; }
.columnas { position: relative; display: flex; gap: 4px; height: 100%; border-bottom: 1px solid var(--borde-2); }
.columna { flex: 1; min-width: 0; display: flex; align-items: flex-end; justify-content: center; position: relative; }
.columna.pulsable { cursor: pointer; }
/* Con pocas partidas las barras no se estiran a todo el ancho */
.barra { width: 100%; max-width: 46px; background: var(--acento); border-radius: 4px 4px 0 0; transition: filter 0.12s; }
.barra.tenue { background: color-mix(in srgb, var(--acento) 38%, var(--tarjeta-3)); }
.barra.activa { filter: brightness(1.2); }
.eje { position: absolute; top: calc(100% + 6px); left: 50%; transform: translateX(-50%); font-size: 0.68rem; color: var(--texto-3); white-space: nowrap; }
.inclinado .eje { left: auto; right: 50%; transform: rotate(-45deg); transform-origin: top right; color: var(--texto-2); }
.media { position: absolute; left: 0; right: 0; border-top: 1px dashed var(--texto-3); pointer-events: none; z-index: 1; }
.media span { position: absolute; right: 0; bottom: 3px; padding: 0 4px; font-size: 0.68rem; font-weight: 700; color: var(--texto); background: color-mix(in srgb, var(--tarjeta) 78%, transparent); border-radius: 4px; }
.tooltip { position: absolute; bottom: calc(100% - 10px); left: 50%; transform: translateX(-50%); background: var(--tarjeta-3); border: 1px solid var(--borde-2); border-radius: 6px; padding: 5px 9px; display: flex; flex-direction: column; font-size: 0.8rem; pointer-events: none; white-space: nowrap; box-shadow: var(--sombra); z-index: 3; }
.tooltip.izq { left: 0; transform: none; }
.tooltip.der { left: auto; right: 0; transform: none; }
.leyenda { display: flex; gap: 14px; font-size: 0.72rem; color: var(--texto-2); }
.leyenda span { display: inline-flex; align-items: center; gap: 6px; }
.muestra { width: 10px; height: 10px; border-radius: 3px; background: var(--acento); }
.muestra.tenue { background: color-mix(in srgb, var(--acento) 38%, var(--tarjeta-3)); }
.vacio-barras { margin: 0; padding: 30px 0; text-align: center; }
@media (max-width: 640px) {
  .columnas { gap: 2px; }
  .inclinado .eje { font-size: 0.62rem; transform: rotate(-60deg); }
  .tooltip { white-space: normal; width: max-content; max-width: 210px; }
}
</style>
