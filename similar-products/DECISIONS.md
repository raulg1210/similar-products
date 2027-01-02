# Decisiones de diseño

Qué se ha decidido, por qué y qué se descartó. Implementado: base (E1), funcionalidad (E2), resiliencia (E3), caché y observabilidad (E4) y entrega (E5).

## 0. Alcance

`GET /product/{productId}/similar` en el puerto 5000, según `similarProducts.yaml`, consumiendo las dos APIs de `existingApis.yaml`. Se evalúa claridad y mantenibilidad, rendimiento y resiliencia. Nos ceñimos a lo pedido; lo demás queda como evolución.

## 1. Concurrencia: Spring MVC con hilos virtuales (Java 21)

- **Por qué:** el servicio pasa casi todo el tiempo esperando a otra API. Los hilos virtuales abaratan esa espera y mantienen un código secuencial, fácil de leer y depurar.
- **Descartado:** pool de hilos clásico (se agota con dependencias lentas); WebFlux (potente, pero el código reactivo es más difícil de leer y mantener).
- **Contrapartida:** los hilos virtuales no limitan nada, así que las conexiones salientes tienen un máximo configurable (Apache HttpClient, sin reintentos automáticos). El valor inicial, 1000, se ajustará con k6.
- **Versiones:** Spring Boot 4.2.1, Java 21, Maven Wrapper.

## 2. Fallos y contrato

| Caso | Respuesta |
|---|---|
| El producto consultado no existe (`similarids` da 404) | `404` |
| Un similar da 404, 500 o supera el timeout | se omite |
| Fallan todos los similares | `200` con `[]` |
| Falla `similarids` (500 o timeout) | `502` |

- Timeout de lectura de 2 s, configurable.
- **Por qué:** un similar es información complementaria; es mejor devolver parte que nada. Si no se sabe cuáles son, devolver `[]` sería falso.
- Cuando se omite algo se añade la cabecera `X-Partial-Response: true`, sin cambiar el cuerpo del contrato.
- El orden de similitud se conserva y no hay duplicados. Los IDs llegan como número y el contrato los define como texto.
- **Contrapartida:** con 2 s se descartan productos que tardan 5 s o más.

## 3. Observabilidad

- Logs estructurados (JSON, formato ECS) con ID de traza, también devuelto en `X-Trace-Id`.
- Cada fallo real se registra como `WARN` en el adaptador, con producto y causa. Las omisiones por petición, con el producto pedido, quedan en `DEBUG`; así los fallos recordados no llenan el log.
- La duración no va en los logs: se mide como métrica.
- Panel `Similar products`: respuestas parciales, omitidos por causa, latencia y llamadas a la API existente. Alerta si más del 10 % de las respuestas son parciales, visible en Grafana (sin canal de envío).
- Métricas de omitidos por causa, latencias y errores, enviadas al InfluxDB del `docker-compose`, con panel y alerta en Grafana.
- Los IDs de producto van en logs, no en etiquetas de métricas (dispararían el número de series).
- **Evolución:** aviso por Slack o correo y trazabilidad distribuida (OpenTelemetry).

## 4. Caché: Caffeine

- Configurable en YAML: activable, TTL de 30 s para datos correctos, `max-size`.
- Peticiones simultáneas al mismo ID generan una sola llamada.
- **Por qué:** un solo servicio y datos que caducan en segundos; no hay nada que compartir.
- **Descartado:** Redis (añade un servicio que operar). Tendría sentido con muchas instancias que deban ver el mismo dato o con invalidación al cambiar un precio.
- **Contrapartida:** precio y disponibilidad pueden tener hasta 30 s de antigüedad.
- Se implementa como decorador con `AsyncCache`: con hilos virtuales en Java 21, cargar dentro de una caché síncrona puede bloquear el hilo portador.
- Medido con k6: de 94 a 302 peticiones por segundo (ver `PERFORMANCE.md`).

## 5. Productos que fallan: recordar el fallo 10 s

- Un similar que da timeout, 404 o 500 se omite directamente durante 10 s (`failure-ttl`; `0s` lo desactiva).
- **Por qué:** evita esperar 2 s una y otra vez y no carga una API que ya va mal. La entrada solo guarda ID y causa.
- **Es una mitigación, no una solución:** el problema está en la API existente.
- **Descartado por ahora:** circuit breaker (uno global puede bloquear productos sanos; se valorará si las métricas muestran caídas de toda la API) y carga en segundo plano.

## 6. Estructura: hexagonal ligera en un módulo

```
api/             SimilarProductsController, ErrorHandler
application/     GetSimilarProducts
domain/          Product, ProductCatalog (puerto)
infrastructure/  HttpProductCatalog, CachedProductCatalog, configuración, métricas
```

- Patrones: puertos y adaptadores, adaptador, decorador (caché) e inyección por constructor.
- Principios: SOLID, KISS y YAGNI. No se añaden patrones sin un caso real.
- **Descartado:** capas clásicas (la lógica queda ligada a HTTP) y varios módulos Maven (excesivo para un endpoint).
- La hexagonal ayuda a que crezca el código; el tráfico depende de no tener estado, la concurrencia, la caché, los límites y los recursos.

## 7. Tests

- Unitarios (JUnit 5, catálogo falso) con TDD en el caso de uso.
- Integración con WireMock: 200 en orden, omitidos, timeout, 404, 502 y caché.
- Carga con el k6 dado. k6 no comprueba el contenido, así que las respuestas se revisan aparte.
- **Evolución:** umbral de cobertura en un futuro CI/CD.

## 8. Entrega: Dockerfile opcional

- **Por qué:** quien evalúa ya necesita Docker para los mocks y k6; así puede ejecutar la app sin instalar Java 21.
- Dos fases, para que la imagen final lleve solo el entorno de ejecución, y usuario sin privilegios.
- **No se exige:** `./mvnw spring-boot:run` funciona igual.
- **Descartado:** añadir la app al `docker-compose` dado, para no modificarlo.

## 9. Forma de trabajo

Al ser una prueba hecha por una sola persona, los commits van directos a `main`, uno por épica. **Con un equipo real** se trabajaría por ramas de forma organizada:

- `main` protegida y siempre desplegable; nadie sube directamente.
- Una rama corta por tarea (`feature/…`, `fix/…`), ligada a su ticket.
- Pull request con revisión de al menos una persona antes de integrar.
- CI en cada pull request: compilación y tests; como evolución, umbral de cobertura y análisis estático.
- Commits pequeños con mensajes convencionales (`feat:`, `fix:`, `perf:`, `docs:`), como los de este repositorio.
- Versiones etiquetadas y despliegue desde `main`.

## 10. Complejidad algorítmica

Criterio: ninguna operación supera O(n), siendo `n` el número de similares que devuelve la API.

| Operación | Dónde | Tiempo |
|---|---|---|
| Quitar IDs repetidos (`distinct`, con conjunto hash) | `GetSimilarProducts` | O(n) |
| Lanzar las llamadas, esperar los resultados y descartar los fallidos | `GetSimilarProducts` | O(n) |
| Leer, guardar y expulsar en caché (tabla hash) | `CachedProductCatalog` | O(1) |
| Métricas y cabeceras | controlador y métricas | O(1) |
| Clasificar un error recorriendo sus causas (unas pocas) | `HttpProductCatalog` | O(1) en la práctica |

- **Por petición: O(n) en tiempo y en memoria.** Son pasadas consecutivas, sin bucles anidados ni ordenaciones: el orden de similitud ya viene de la API.
- **O(1) en la caché es el caso medio**; con muchas colisiones, el mapa de Java baja a O(log n).
- **Trabajo no es espera:** las `n` llamadas van en paralelo, así que se tarda aproximadamente lo que la más lenta.
- **Memoria de la caché:** acotada por `max-size` en cada una de las dos cachés.
- **`n` no tiene tope:** miles de similares serían miles de llamadas, frenadas solo por el límite de conexiones. Si fuera un caso real, se limitaría.

## Comportamiento observado en los mocks (E1)

| Llamada | Resultado |
|---|---|
| `similarids` de 1 a 5 | 200, lista de números |
| `similarids` de un producto inexistente (99) | 404 |
| detalle 1, 2, 4 | 200, inmediato |
| detalle 3 / 100 / 1000 | 200 a los 0,1 s / 1 s / 5 s |
| detalle 10000 | sin respuesta en 3 s (el mock define 50 s) |
| detalle 5 / 6 | 404 / 500 |

## Entorno local

- El puerto 5000 debe estar libre. En macOS suele ocuparlo el receptor AirPlay.
- El panel y la alerta están en `shared/grafana/dashboards/similar-products.json`, junto al de k6. El Grafana del `docker-compose` usa el puerto 3000, que debe estar libre.
