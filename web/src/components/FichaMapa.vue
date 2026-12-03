<template>
  <!-- Ficha de un titular sobre el mapa: solo foto, nombre y rol -->
  <div class="ficha" :class="{ vacia: !item, seleccionada, destino, bloqueada: !editable }" :style="estilo"
       role="button" tabindex="0" :aria-label="item ? `${item.jugador.nickname}, ${hueco}` : `Hueco libre de ${hueco}`"
       @click="$emit('pulsar')" @keydown.enter.prevent="$emit('pulsar')" @keydown.space.prevent="$emit('pulsar')">
    <span class="foto">
      <AvatarJugador v-if="item" :jugador="item.jugador" class="foto-av" />
      <span v-else class="avatar foto-av hueco"><Icono nombre="mas" :tam="16" /></span>
      <span v-if="item && mejora" class="mejora" :title="`Mejora: ${mejora}`"><Icono nombre="estrella" :tam="10" /></span>
    </span>
    <span class="textos">
      <span class="rol">{{ hueco }}</span>
      <span v-if="item" class="nombre">{{ item.jugador.nickname }}</span>
      <RouterLink v-else-if="editable && rutaMercado" :to="rutaMercado" class="nombre fichar" @click.stop>Fichar</RouterLink>
      <span v-else class="nombre libre">Libre</span>
    </span>
  </div>
</template>

<script setup>
import AvatarJugador from './AvatarJugador.vue'
import Icono from './Icono.vue'

defineProps({
  hueco: { type: String, required: true },
  item: { type: Object, default: null },
  editable: Boolean,
  seleccionada: Boolean,
  destino: Boolean,
  mejora: { type: String, default: '' },
  rutaMercado: { type: [String, Object], default: null },
  estilo: { type: Object, default: () => ({}) }
})
defineEmits(['pulsar'])
</script>

<style scoped>
.ficha { position: absolute; transform: translate(-50%, -50%); cursor: pointer; }
.ficha.bloqueada { cursor: default; }
.ficha:focus-visible { outline: 2px solid var(--acento); outline-offset: 4px; border-radius: 12px; }
.foto { position: relative; display: block; flex-shrink: 0; }
/* La foto siempre con el círculo completo */
.foto-av {
  display: block; border-radius: 50%; background: var(--tarjeta-3); color: var(--texto);
  box-shadow: 0 0 0 2px var(--fondo), 0 0 0 4px var(--acento); transition: box-shadow 0.15s;
}
.foto-av.hueco { display: grid; place-items: center; color: var(--texto-2); background: color-mix(in srgb, var(--tarjeta) 80%, transparent);
  box-shadow: 0 0 0 2px var(--fondo), 0 0 0 4px var(--borde-2); }
.ficha.seleccionada .foto-av { box-shadow: 0 0 0 2px var(--fondo), 0 0 0 5px var(--acento), 0 0 22px var(--acento); }
.ficha.destino .foto-av { box-shadow: 0 0 0 2px var(--fondo), 0 0 0 4px #fff, 0 0 16px rgba(255, 255, 255, 0.5); }
.ficha.seleccionada { z-index: 2; }
.mejora {
  position: absolute; right: -4px; top: -4px; width: 18px; height: 18px; border-radius: 50%; display: grid; place-items: center;
  background: var(--amarillo); color: #1a1300; box-shadow: 0 0 0 2px var(--fondo);
}
.nombre { font-family: var(--fuente-titulo); font-weight: 800; text-transform: uppercase; letter-spacing: 0.04em; white-space: nowrap; }
.fichar { color: var(--acento-tinta); }
.libre { color: var(--texto-3); }

.ficha { display: flex; flex-direction: column; align-items: center; gap: 0; }
.foto-av { width: 58px; height: 58px; font-size: 1rem;
  box-shadow: 0 0 0 3px var(--acento), 0 0 0 5px rgba(0, 0, 0, 0.55), 0 10px 24px rgba(0, 0, 0, 0.55); }
.ficha.seleccionada .foto-av { box-shadow: 0 0 0 3px var(--acento), 0 0 0 6px #fff, 0 0 24px var(--acento); }
.textos { display: flex; flex-direction: column; align-items: center; margin-top: -9px; position: relative; }
.rol { padding: 1px 8px; border-radius: 999px; background: var(--acento); color: var(--acento-texto); font-size: 0.6rem; font-weight: 900; letter-spacing: 0.1em; }
.nombre { margin-top: 5px; padding: 3px 10px; border-radius: 999px; font-size: 0.7rem; color: #fff;
  background: rgba(10, 10, 11, 0.78); border: 1px solid rgba(255, 255, 255, 0.12); backdrop-filter: blur(4px); }
.mejora { right: -2px; top: -2px; }
@media (max-width: 760px) {
  .foto-av { width: 40px; height: 40px; font-size: 0.74rem; }
  .rol { font-size: 0.5rem; padding: 0 6px; }
  .nombre { font-size: 0.56rem; padding: 2px 7px; margin-top: 3px; }
}
</style>
