# Similar products

`GET /product/{productId}/similar` en el puerto 5000: el detalle de los productos similares a uno dado, ordenados por similitud. El enunciado está en el [readme de la raíz](../readme.md).

## Arrancar

Necesitas Docker y el puerto 5000 libre (en macOS suele ocuparlo el receptor AirPlay). Todos los comandos se ejecutan **desde la raíz del repositorio**.

```bash
docker compose up -d simulado influxdb grafana
docker build -t similar-products similar-products
docker run --rm -p 5000:5000 --add-host=host.docker.internal:host-gateway \
  -e SIMILARPRODUCTS_API_BASEURL=http://host.docker.internal:3001 \
  -e MANAGEMENT_INFLUX_METRICS_EXPORT_URI=http://host.docker.internal:8086 \
  similar-products
```

Con Java 21 instalado, en lugar de los dos últimos comandos: `cd similar-products && ./mvnw spring-boot:run`.

El `Dockerfile` existe para poder ejecutar la app solo con Docker, que el enunciado ya requiere, sin instalar Java 21. Es opcional.

## Probar

```bash
curl -i localhost:5000/product/1/similar
docker compose run --rm k6 run scripts/test.js
cd similar-products && ./mvnw verify   # tests; requieren Java 21
```

## Qué responde

| Caso | Respuesta |
|---|---|
| Todo va bien | `200` con los similares |
| Algún similar falla o tarda más de 2 s | `200` sin él y cabecera `X-Partial-Response: true` |
| El producto no existe | `404` |
| No se pueden obtener los similares | `502` |

Timeouts, conexiones y caché se configuran en [application.yml](src/main/resources/application.yml).

## Observabilidad

En Grafana (puerto 3000): paneles [k6](http://localhost:3000/d/Le2Ku9NMk/k6-performance-test) y [Similar products](http://localhost:3000/d/similar-products/similar-products), este último con una alerta de respuestas parciales. Los logs son JSON y cada respuesta lleva `X-Trace-Id`.

## Más detalle

- [DECISIONS.md](DECISIONS.md): qué se decidió, por qué y qué se descartó.
- [PERFORMANCE.md](PERFORMANCE.md): mediciones antes y después de la caché.
