# Marketplace PC API

[![CI](https://github.com/nspinettojung/marketplace-pc-api/actions/workflows/ci.yml/badge.svg)](https://github.com/nspinettojung/marketplace-pc-api/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-25-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-brightgreen)

Backend de un marketplace multi-vendedor de componentes de PC para Argentina, expuesto como API REST sobre microservicios Spring Boot. Incluye catálogo, carrito, órdenes con subórdenes por vendedor, pagos con Mercado Pago y transferencia, inventario con reservas, armador de PC con validación de compatibilidad, envíos, reseñas, facturación y reportes de backoffice.

Proyecto de portfolio: el foco está en el modelado del dominio, la consistencia entre servicios y la calidad del código (validación, idempotencia, tests de integración y CI).

## Funcionalidades

- **Catálogo**: productos maestros, ofertas por vendedor, búsqueda, filtros por especificaciones, rango de precio, paginación y descuento de stock batch atómico e idempotente.
- **Identidad**: registro, login con JWT y consulta de datos propios.
- **Carrito**: invitado y registrado, ítems por oferta, cantidades, total en ARS, fusión al iniciar sesión y reemplazo atómico del carrito.
- **Órdenes**: checkout idempotente (`Idempotency-Key`), subórdenes por vendedor, historial paginado, detalle y cancelación.
- **Inventario**: reservas con TTL, confirmación, re-adquisición de stock al confirmar una reserva vencida y liberación automática.
- **Pagos**: Mercado Pago sandbox, transferencia bancaria, webhook idempotente con verificación de firma HMAC, reintento de pago tras un rechazo y cola durable de facturación pendiente.
- **Vendedores**: alta con datos fiscales, aprobación y publicación/actualización de ofertas con precio y stock.
- **Armador**: reglas de compatibilidad CPU/motherboard/RAM con severidad `ERROR`/`WARNING`/`INFO`, cálculo de potencia, guardado, duplicado, enlace compartible y conversión de la build al carrito en una sola operación.
- **Envíos**: cotización por zona y peso, etiquetas PDF, tracking, retiro en sucursal/local y webhooks idempotentes.
- **Reseñas**: calificación de productos con compra verificada.
- **Facturación**: factura de venta y comisión del marketplace, PDF, e idempotencia por orden.
- **Backoffice**: reportes de GMV, órdenes, conversión, comisiones, monto a liquidar, top productos y top vendedores, con exportación CSV.
- **Seguridad**: validación de IDs, textos y cantidades; RBAC con roles `BUYER/SELLER/ADMIN/SUPPORT`; clave interna comparada en tiempo constante; `401` uniforme para `Bearer` inválido o vencido y `403` para permisos insuficientes; secretos obligatorios por entorno en Docker y guard de arranque que rechaza los defaults de desarrollo.

## Arquitectura

- `api-gateway` en 8080 como punto de entrada único + 13 servicios Spring Boot y el módulo compartido `security-common`.
- Una base de datos por servicio (PostgreSQL en Docker, H2 en local/tests) y migraciones Flyway.
- Comunicación síncrona por REST entre servicios; sin broker de mensajes por ahora.
- Seguridad con JWT propio (HS256) y `X-Internal-Api-Key` para llamadas servicio a servicio; el gateway propaga la request pero no reemplaza esas defensas.
- CORS configurable, límite de tamaño de request y rate limiting por IP en memoria en el gateway.
- Contratos bajo `/api/v1`, montos en ARS y mensajes en español.

### Servicios y puertos

| Servicio | Responsabilidad | Puerto |
|---|---|---|
| `api-gateway` | Punto de entrada único, CORS, rate limit y ruteo | 8080 |
| `identity-service` | Registro, login, JWT y datos del comprador | 8100 |
| `catalog-service` | Productos, ofertas, búsqueda y stock | 8081 |
| `cart-service` | Carrito invitado y registrado | 8082 |
| `order-service` | Órdenes, subórdenes y estados | 8083 |
| `payment-service` | Mercado Pago, transferencia y webhooks | 8084 |
| `inventory-service` | Reservas y liberación de stock | 8085 |
| `seller-service` | Vendedores y ofertas | 8086 |
| `compatibility-service` | Reglas de compatibilidad | 8087 |
| `builder-service` | Builds, potencia y conversión al carrito | 8088 |
| `shipping-service` | Cotización, etiquetas y tracking | 8089 |
| `review-service` | Reseñas con compra verificada | 8090 |
| `invoicing-service` | Facturas y comisión | 8091 |
| `backoffice-service` | Reportes y exportaciones | 8092 |

## Stack

- Java 25
- Spring Boot 4.2
- Spring Data JPA, Spring Security, Spring Web, Spring Cloud Gateway WebMVC
- Maven (multi-módulo)
- H2 para local y tests; PostgreSQL 17 para Docker
- Flyway
- JUnit 5, MockMvc y AssertJ
- Docker, Docker Compose y GitHub Actions

## Cómo ejecutar

### Tests

```bash
mvn test
```

La suite completa corre en CI con Java 25 en cada push a `main` y en cada pull request.

### Local

Cada servicio usa el perfil `local` (H2 en runtime) y el perfil Maven `-Plocal` para datos de ejemplo:

```powershell
$env:SPRING_PROFILES_ACTIVE = "local"
mvn -pl catalog-service -Plocal spring-boot:run
```

Repetir con el módulo que se quiera levantar. `identity-service` también requiere `-Plocal` y escucha en 8100. Para entrar por el gateway, levantar primero `identity-service` y después `api-gateway`:

```powershell
mvn -pl identity-service -Plocal spring-boot:run   # 8100
mvn -pl api-gateway spring-boot:run               # 8080
```

Las URLs de destino del gateway se pueden sobreescribir con `IDENTITY_URL`, `CATALOG_URL`, etc.

### Docker Compose

```bash
cp .env.example .env
# Reemplazar los tres valores por secretos propios de al menos 32 caracteres.
docker compose up --build
```

Sin `.env`, Compose falla a propósito (`${VAR:?}`). La imagen final corre con un usuario no root (`app`) y el guard de `security-common` rechaza los secretos de desarrollo en el perfil `docker`.

## API

- Base recomendada: `http://localhost:8080/api/v1` (gateway); cada servicio también sigue respondiendo en su puerto directo.
- Autenticación: `Authorization: Bearer <jwt>`; el JWT incluye `roles` (`BUYER`, `SELLER`, `ADMIN`, `SUPPORT`) y conserva `role` por compatibilidad. `POST /api/v1/sellers/{id}/approve` exige `ROLE_ADMIN` y asigna `SELLER` al vendedor; `backoffice-service` acepta `ADMIN`/`SUPPORT` o clave interna.
- Llamadas internas entre servicios: `X-Internal-Api-Key: <clave>` (incluye `POST /internal/users/{email}/role` en `identity-service`)
- Errores uniformes en JSON, con validación de entrada y límites explícitos.
- Devoluciones (`order-service`): `POST /api/v1/orders/{orderId}/sub-orders/{subOrderId}/returns` (comprador dueño), `GET /api/v1/orders/returns` (propias), `GET /api/v1/orders/returns/{id}` (dueño o `ADMIN`/`SUPPORT`) y `POST /api/v1/orders/returns/{id}/approve` o `/reject` (`ROLE_ADMIN`/`ROLE_SUPPORT`). Ventana configurable con `RETURNS_WINDOW_DAYS` (default 10 días desde `DELIVERED`); `OrderResponse` incluye `deliveredAt` e historial de estados por suborden. Aprobar deja la devolución en `REFUND_PENDING` hasta que `payment-service` confirme el reembolso (`REFUNDED`); reintento interno en `POST /api/v1/orders/internal/returns/refunds/retry` (`X-Internal-Api-Key`).
- Reembolsos (`payment-service`, uso interno con `X-Internal-Api-Key`): `POST /api/v1/payments/internal/refunds` (idempotente por `idempotencyKey`, valida pago aprobado y tope por pago), `GET /api/v1/payments/internal/refunds/{id}`, `POST /api/v1/payments/internal/refunds/{id}/retry`, `GET /api/v1/payments/internal/refunds/payment/{paymentId}`, `POST /api/v1/payments/internal/refunds/retry` y `GET /api/v1/payments/internal/by-order/{orderId}`. Los reembolsos `MERCADO_PAGO` pasan por el gateway (sandbox local sin `MERCADOPAGO_ACCESS_TOKEN`); los de `TRANSFER` se registran manualmente como `REFUNDED`.
- Conciliación diaria (`payment-service`, uso interno con `X-Internal-Api-Key`): `POST /api/v1/payments/internal/reconciliation/run?date=YYYY-MM-DD` (default ayer ART) compara pagos aprobados y reembolsos confirmados de Mercado Pago contra los movimientos del proveedor y guarda un reporte por fecha (`MATCH`, `DIFFERENCE` o `FAILED`, con `localTotalArs`, `providerTotalArs`, `differenceArs`, faltantes e `attempts`); `GET /api/v1/payments/internal/reconciliation` lista los reportes y `GET /api/v1/payments/internal/reconciliation/{date}` consulta uno. El scheduler corre a las 03:00 ART (`RECONCILIATION_CRON`, `-` desactiva); un reporte `FAILED` se reintenta sobre la misma fila al ejecutarlo de nuevo, mientras que `MATCH`/`DIFFERENCE` son inmutables. Sin `MERCADOPAGO_ACCESS_TOKEN` los movimientos del proveedor son un stub local sobre la BD.
- Liquidación (`order-service`, uso interno con `X-Internal-Api-Key`): `GET /api/v1/orders/internal/settlement?from&to` calcula por suborden si está elegible (`DELIVERED` y `deliveredAt + SETTLEMENT_HOLDING_DAYS <= now`, excluyendo devueltas/reembolsadas) y devuelve `amountToSettleArs`, `eligibleAt` y `eligibleTotalArs`. `backoffice-service` expone ese total como `amountToSettleArs` en `/api/v1/backoffice/reports/summary` y como fila `a_liquidar` en `summary.csv`. Solo cálculo y reporte: no se ejecuta payout.
- Comisiones y vinculación Mercado Pago (`seller-service`): `PUT /api/v1/sellers/me/commission` (`{"rate":0.025}`, 0..1), `POST /api/v1/sellers/me/mercadopago/authorize` (devuelve URL con `state` de un solo uso), `GET /api/v1/sellers/me/mercadopago/callback?state&code` (400 state inválido, 409 replay, 502 fallo del proveedor) y `GET /api/v1/sellers/internal/{id}/commission?category=` (`X-Internal-Api-Key`; precedencia `SELLER > CATEGORY > GLOBAL`, default 5%, GPU/CPU 4%, MOTHERBOARD 4.5%). `SellerResponse` incluye `commissionRate`, `mpUserId` y `mpConnectionStatus`. Sin `MP_AUTH_CLIENT_ID`/`MP_AUTH_CLIENT_SECRET` el canje usa un adaptador sandbox local (`mp-<code>`).
- Split (`payment-service`): al crear un pago `MERCADO_PAGO` se calcula la comisión por suborden con la fuente de `seller-service` y se envía `items` con `marketplace_fee` y `split` al gateway (`GET /api/v1/payments/internal/split/{paymentId}`, con `X-Internal-Api-Key`, expone las líneas persistidas). Si algún vendedor no está vinculado, `MP_UNLINKED_POLICY=BLOCK` (default) responde `409` y `ALLOW` crea el pago sin split pero persiste la comisión con `splitApplied=false`. `invoicing-service` consulta la misma tasa para la factura de comisión (respaldo `invoicing.commission-rate`).
- Documentación interactiva por servicio: `http://localhost:<puerto>/v3/api-docs` (OpenAPI 3.1) y `http://localhost:<puerto>/swagger-ui.html`. Los endpoints `/internal/**` no aparecen en la spec pública.
- Observabilidad por servicio: `GET /actuator/health` es público; `GET /actuator/prometheus` y el resto de `/actuator/**` requieren `X-Internal-Api-Key`. Toda respuesta lleva `X-Correlation-Id` (se propaga o se genera) y los logs del perfil `docker` son JSON ECS con ese ID.
- Gateway: el gateway propaga el correlation ID al servicio destino y responde preflight CORS. Los orígenes permitidos se configuran con `GATEWAY_CORS_ALLOWED_ORIGINS` (default `http://localhost:3000,http://localhost:5173`); el límite por IP usa `GATEWAY_RATE_LIMIT_RPS`/`GATEWAY_RATE_LIMIT_BURST` y devuelve `429` con `Retry-After`; `GATEWAY_MAX_REQUEST_SIZE` (default `1MB`) limita el cuerpo. La cabecera `X-Gateway-Route` identifica el servicio elegido.

## Estado del proyecto

- Historias 1 a 14 del MVP: completas.
- Fases 1 a 3.3: reproducibilidad con Postgres/Flyway/Docker/CI, facturación resiliente, reservas vencidas, reintento de pago, atomicidad/idempotencia, validación de entrada, hardening de tokens y secretos.
- Fase 4.1: OpenAPI 3.1 y Swagger UI en los 13 servicios, con los endpoints internos excluidos de la spec pública.
- Fase 4.2: correlation ID, logs ECS en `docker`, actuator/Prometheus protegido y métricas de negocio (pagos, stock, facturas pendientes y reservas).
- Fase 4.3: `api-gateway` en 8080 con ruteo a los 13 servicios, CORS configurable, rate limiting por IP, límite de request y correlación propagada; `identity-service` en 8100.
- Fase 4.4: RBAC base (roles compartidos, `roles` + `role` en JWT, asignación interna de roles, aprobación `ROLE_ADMIN` → `SELLER` y matriz 401/403). Fase 4 completa.
- Fase 5.1: devoluciones y arrepentimiento con `deliveredAt`, historial de estados por suborden, ventana configurable de 10 días y resolución `ADMIN`/`SUPPORT`.
- Fase 5.2: reembolsos totales/parciales idempotentes en `payment-service` (gateway Mercado Pago + sandbox local, registro manual para transferencia) y orquestación desde `order-service` con `REFUND_PENDING`, reintento programado y sin reposición de stock.
- Fase 5.3: retención configurable (`SETTLEMENT_HOLDING_DAYS`, default 15 días) y cálculo de elegibilidad por suborden con endpoint interno en `order-service` y columna `a_liquidar` en el resumen/CSV del backoffice (sin payout real).
- Fase 5.4: conciliación diaria en `payment-service` (`reconciliation_reports`, interfaz de movimientos con MP y stub local, scheduler a las 03:00 ART, endpoints internos idempotentes y reporte `FAILED` reintenable).
- Fase 5.5: OAuth de vendedores con Mercado Pago y comisiones configurables en `seller-service` (`SELLER > CATEGORY > GLOBAL`), categoría en `order-service`, split por suborden con `items`/`marketplace_fee`/`split` y `MP_UNLINKED_POLICY` en `payment-service`, y facturación de comisión desde la misma fuente en `invoicing-service`.
- Fase 6.1: búsqueda, filtros y paginación del catálogo en SQL (`Product.minPriceArs` denormalizado, `JpaSpecificationExecutor` + `Pageable`, `CatalogSpecifications`, `V4__catalog_search.sql` con backfill e índices y `sort` opcional `PRICE_ASC`/`PRICE_DESC`/`NEWEST`/`RELEVANCE` sin cambios de contrato).
- Suite: **386 tests, 0 fallos**.
- Próximas fases (6.2 a 7): categorías y atributos obligatorios, moderación, carga masiva de ofertas, comparador, media-service; nota de crédito; refresh tokens, login con Google, datos fiscales y administración.

## Limitaciones conocidas

- Las integraciones externas (Mercado Pago, ARCA y operadores logísticos) están simuladas o en sandbox; no hay validación productiva.
- La relevancia del catálogo es básica por coincidencia (sin ANALYZE ni sinónimos), los filtros de specs son exactos y no tipados, y el orden por reputación de vendedores queda para cuando exista esa señal.
- Sin Kafka/RabbitMQ, Redis, Elasticsearch ni trazas distribuidas por ahora: hay correlation ID y métricas por servicio, sin colector central.
- La spec OpenAPI se genera en runtime sin descripciones ni ejemplos por campo; Swagger UI sigue sirviéndose desde cada servicio y el gateway no lo expone.
- Los defaults de desarrollo de JWT y clave interna están versionados solo para local/test; el perfil `docker` los rechaza.
- Los reembolsos no reponen stock automáticamente ni emiten nota de crédito (5.3), y no tienen tope de reintentos ni dead-letter; la integración real con Mercado Pago usa `payment.getProviderReference()` (hoy `preferenceId`, pendiente de mapear al ID de pago del proveedor).
- La liquidación (5.3) usa un período fijo global desde `deliveredAt`, sin retención de fondos ni payout real, sin historial de liquidaciones y sin deducción de comisión del monto `a_liquidar`.
- La conciliación (5.4) solo registra diferencias: no ajusta pagos ni dispara reembolsos automáticos, el adaptador HTTP a Mercado Pago no está validado con credenciales reales (búsqueda sin paginación) y sin token el stub refleja la BD local.
- El OAuth y el split de Mercado Pago (5.5) no están validados con credenciales sandbox reales: sin `MP_AUTH_CLIENT_ID`/`MP_AUTH_CLIENT_SECRET` ni `MERCADOPAGO_ACCESS_TOKEN` funcionan los adaptadores locales; la comisión por subcategoría/vendedor y la política `MP_UNLINKED_POLICY` no contemplan cambios históricos ni re-cálculo sobre pagos ya creados.

## Documentación

- `BACKLOG.md`: historias, fases y deuda técnica.
- `PROGRESS.md`: estado, decisiones y próximos pasos.
