# Rendimiento

## Resumen

| | Sin caché | Con caché |
|---|---|---|
| Peticiones | 5.785 | 18.208 |
| Por segundo | 94 | 302 |
| Duración media | 1,27 s | 58 ms |
| p95 | 2,38 s | 46 ms |

## Cómo medir

1. Puerto 5000 libre y app arrancada.
2. **Reiniciar el mock antes de cada medición:** `docker compose restart simulado`. Se va frenando con el uso y altera los resultados.
3. `docker compose run --rm k6 run scripts/test.js` desde la raíz del repositorio.

## Medición base: sin caché (commit 0597ca3, 2026-12-30)

Puerto 5000, script original, app en local con Java 21, mocks en Docker, máquina de 10 núcleos, mock recién reiniciado.

Total: 5.785 peticiones, 94 por segundo de media, duración media 1,27 s, p95 2,38 s.

| Escenario | Respuestas 200 registradas | Media (ms) | Mediana | p95 | Máx. |
|---|---|---|---|---|---|
| normal | 1.439 | 832 | 773 | 1.435 | 1.528 |
| notFound | 1.373 | 940 | 906 | 1.833 | 1.991 |
| error | 1.361 | 921 | 869 | 1.703 | 1.825 |
| slow | 786 | 2.355 | 2.137 | 3.244 | 3.308 |
| verySlow | 782 | 2.187 | 2.163 | 2.411 | 2.447 |

- Sin respuestas distintas de 200 registradas ni errores en la app. k6 no comprueba el contenido.
- Solo se omitieron los productos esperados: 5 (404), 6 (500), 1000 y 10000 (timeout).
- Una ejecución anterior en el 5055 dio cifras similares (5.740 peticiones, p95 2,42 s).

### Con el mock degradado

Una ejecución en el 5000 sin reiniciar el mock dio 4.351 peticiones, p95 2,72 s, **12 respuestas 502** y timeouts en productos sanos (100, 2 y 5). El mock solo había bajado de unas 460 a 324 peticiones por segundo. Muestra que, si la API existente se satura, el timeout de 2 s empieza a descartar respuestas válidas.

### Dónde está el límite

El mock solo (`ab -n 3000 -c 200` a `/product/2`) dio 588 peticiones por segundo recién reiniciado y 438 después de la prueba. Cada petición a `/similar` necesita 4 llamadas, así que los tiempos del escenario normal parecen deberse sobre todo al mock. La caché reduce esas llamadas; queda por comprobar en la siguiente medición.

`slow` y `verySlow` esperan el timeout de 2 s en cada petición; es lo que debe evitar el recuerdo de fallos.

## Con caché y recuerdo de fallos (2026-12-30)

Mismas condiciones que la base: puerto 5000, mock recién reiniciado, una ejecución. `ttl` 30 s, `failure-ttl` 10 s.

| Escenario | Respuestas 200 registradas | Media (ms) | Mediana | p95 | Máx. |
|---|---|---|---|---|---|
| normal | 3.517 | 24 | 12 | 166 | 249 |
| notFound | 3.764 | 9 | 7 | 27 | 40 |
| error | 3.711 | 9 | 7 | 27 | 37 |
| slow | 2.913 | 137 | 11 | 2.030 | 2.044 |
| verySlow | 2.933 | 143 | 7 | 2.036 | 2.052 |

- Sin errores en la app. Tras la carga, los productos 1 a 4 devolvían los similares esperados.
- El p95 de `slow` y `verySlow` sigue en 2 s: cuando no hay fallo recordado (al empezar y al caducar), las peticiones esperan el timeout.
- No hubo timeouts en productos sanos, así que `max-connections` se queda en 1000.
- Cada omisión escribe un aviso en el log, también las recordadas: 17.600 líneas en la prueba. Conviene contarlas con métricas y bajar el nivel del log.

## Con métricas y logs ajustados (2026-12-30)

Mismas condiciones. 18.200 peticiones, 302 por segundo, p95 51 ms: sin cambio apreciable al exportar métricas. El log pasó de 17.600 avisos a 19 líneas, 5 de ellas `WARN`.

Durante la prueba la alerta de respuestas parciales saltó, como se esperaba: la mayoría de escenarios incluyen productos que fallan.

## En contenedor (2026-12-30)

Imagen del `Dockerfile`, puerto 5000, mock recién reiniciado: 18.200 peticiones, 301 por segundo, p95 59 ms. Sin errores en la app.
