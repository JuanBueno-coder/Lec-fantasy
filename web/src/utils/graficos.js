import { fecha } from './formato'

/** Puntos de la gráfica de precio: historial del servidor + el valor actual. */
export function seriePrecio(detalle) {
  const puntos = (detalle?.historialValor || []).map((h, i) => ({
    // El primer registro es el precio con el que empezó
    etiqueta: h.jornada ? h.jornada : !i ? 'Precio inicial' : h.fecha ? `Ajuste ${fecha(h.fecha)}` : 'Inicio',
    valor: Number(h.valor)
  }))
  const actual = Number(detalle?.jugador?.valorMercado)
  if (!puntos.length || puntos[puntos.length - 1].valor !== actual) puntos.push({ etiqueta: 'Ahora', valor: actual })
  return puntos
}

/**
 * Últimas partidas del jugador, de la más reciente a la más antigua: las de esta temporada y, si no
 * llegan a n, las de la anterior (estas no tienen partidaId ni cuentan para los puntos).
 */
export function ultimasPartidas(detalle, n = 15) {
  const actuales = detalle?.historial || []
  // Una partida de 2026 puede estar también en una jornada del juego: se queda la de la jornada
  const fechas = new Set(actuales.map((e) => String(e.fecha).slice(0, 16)))
  const anteriores = (detalle?.partidasAnteriores || [])
    .filter((e) => !fechas.has(String(e.fecha).slice(0, 16)))
    .map((e) => ({ ...e, jornada: `${e.split} ${e.temporada}` }))
  return [...actuales, ...anteriores].slice(0, n)
}

/** Barras de puntos de una lista de partidas (reciente → antigua), en orden cronológico. */
export function barrasPartidas(partidas) {
  return [...(partidas || [])].reverse().map((e) => ({
    etiqueta: `${e.jornada} · ${fecha(e.fecha)}`,
    corta: e.campeon || fecha(e.fecha),
    valor: Number(e.puntos),
    victoria: e.victoria,
    partidaId: e.partidaId,
    detalle: [`${e.kills}/${e.deaths}/${e.assists}`, e.campeon, e.rival && `vs ${e.rival}`, e.victoria ? 'Victoria' : 'Derrota']
      .filter(Boolean).join(' · ')
  }))
}

/** Medias de KDA, CS y visión de un historial. */
export function medias(historial) {
  const n = historial?.length || 0
  if (!n) return null
  const suma = (k) => historial.reduce((s, e) => s + Number(e[k] || 0), 0)
  const muertes = suma('deaths')
  return {
    kda: (suma('kills') + suma('assists')) / Math.max(1, muertes),
    kills: suma('kills') / n,
    deaths: muertes / n,
    assists: suma('assists') / n,
    cs: suma('cs') / n,
    vision: suma('visionScore') / n,
    victorias: historial.filter((e) => e.victoria).length / n
  }
}
