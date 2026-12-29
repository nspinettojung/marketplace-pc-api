# Backlog — Marketplace de componentes de PC

Estados: ✅ hecha · 🚧 en curso · ⬜ pendiente

Las historias 1 a 4 son las acordadas en la conversación. Las 5 a 14 están **reconstruidas desde el PRD** porque el backlog original solo existía en el historial de chat: confirmar antes de tomarlas como definitivas.

| # | Historia | Servicio(s) | Estado |
|---|---|---|---|
| 1 | Catálogo: listado de componentes con ofertas disponibles y precio más barato | catalog-service | ✅ |
| 2 | Catálogo: búsqueda por nombre, filtros por specs y rango de precio, paginación | catalog-service | ✅ |
| 3 | Identidad: registro, login JWT y consulta de datos propios | identity-service | ✅ |
| 4 | Carrito: invitado y registrado, ítems por oferta, cantidades, total en ARS y fusión al iniciar sesión | cart-service | ✅ |
| 5 | Checkout: orden y subórdenes por vendedor con revalidación de precio y stock | order-service | ✅ |
| 6 | Pagos: transferencia bancaria y Mercado Pago sandbox con webhook idempotente | payment-service | ✅ |
| 7 | Stock: reservas con TTL y liberación automática | inventory-service | ✅ |
| 8 | Vendedor: alta y publicación de ofertas con precio y stock | seller-service | ✅ |
| 9 | Armador: compatibilidad CPU/motherboard/RAM con niveles ERROR/WARNING/INFO | compatibility-service | ✅ |
| 10 | Armador: consumo de fuente, guardado y enlace compartible de builds | builder-service | ✅ |
| 11 | Envíos: cotización, etiquetas y tracking | shipping-service | ✅ |
| 12 | Reseñas y calificaciones con compra verificada | review-service | ✅ |
| 13 | Facturación electrónica y comisión del marketplace | invoicing-service | ✅ |
| 14 | Backoffice: reportes de GMV, órdenes y comisiones | backoffice-service | ✅ |

## Fases post-MVP

| Fase | Alcance | Estado |
|---|---|---|
| 1 | Reproducibilidad: Postgres + Flyway, Docker Compose y CI | ✅ |
| 2.1 | Facturación resiliente: cola de pendientes y reintento programado | ✅ |
| 2.2 | Reserva expirada: re-adquisición de stock al confirmar y re-reserva de una vencida | ✅ |
| 2.3 | Reintento de pago: el rechazo mantiene orden y reserva, y se puede pagar de nuevo | ✅ |
| 2.4 | Atomicidad/idempotencia: descuento batch en catálogo y conversión del armador al carrito en una sola operación | ✅ |
| 3.1 | Validación de IDs, textos y cantidades: límites por campo, topes de colección y 400 uniforme en los 13 servicios | ✅ |
| 3.2 | Seguridad de endpoints y tokens: comparación en tiempo constante de la clave interna y 401 uniforme para `Bearer` inválido/vencido | ✅ |
| 3.3 | Contenedores y secretos: usuario no root, secretos obligatorios por entorno (sin defaults productivos) y `.env.example` | ✅ |
| 4.1 | OpenAPI por servicio: `/v3/api-docs` y Swagger UI en los 13 servicios, paths internos excluidos de la spec pública | ✅ |
| 4.2 | Correlation ID, logs estructurados y métricas con actuator/Micrometer | ✅ |
| 4.3 | `api-gateway` con ruteo a los 13 servicios, CORS configurable, rate limiting por IP, límite de request y correlación | ✅ |
| 4.4 | RBAC base: roles BUYER/SELLER/ADMIN/SUPPORT en el JWT, aprobación ADMIN → SELLER y matriz 401/403 | ✅ |
| 5.1 | Devoluciones y arrepentimiento: historial de estados, `deliveredAt`, ventana configurable y aprobación/rechazo ADMIN/SUPPORT | ✅ |
| 5.2 | Reembolsos: `Refund` en payment-service (total/parcial, idempotente, gateway + sandbox, manual para transferencia) y orquestación desde order-service con `REFUND_PENDING` y reintento | ✅ |
| 5.3 | Retención y elegibilidad de liquidación: cálculo por suborden tras el período de retención, endpoint interno y columna `a_liquidar` en el backoffice (sin payout real) | ✅ |
| 5.4 | Conciliación diaria: `reconciliation_reports`, interfaz de movimientos con MP y stub local, scheduler, endpoints internos y reintento idempotente por fecha | ✅ |
| 5.5 | Split y comisiones configurables: OAuth de vendedores con MP, fuente única de comisión (`SELLER > CATEGORY > GLOBAL`), split por suborden con `items`/`marketplace_fee`/`split`, política `MP_UNLINKED_POLICY` y facturación de comisión consistente | ✅ |
| 6.1 | Búsqueda, filtros y paginación en SQL: `Product.minPriceArs` denormalizado, `JpaSpecificationExecutor` + `Pageable`, migración con índices y relevancia/orden en SQL sin cambios de contrato | ✅ |

## Deuda técnica saldada

- Timeouts en los clientes HTTP internos y en el gateway de Mercado Pago.
- 401 con body JSON uniforme en todos los servicios con seguridad.
- Checkout idempotente (`Idempotency-Key`) con vaciado del carrito.
- Historial de órdenes paginado (`page`/`size`).
- Catálogo sin N+1 al listar componentes.
- Emisión de facturas con cola durable de pendientes y reintento programado.
- Confirmación de reservas vencidas con re-adquisición de stock y re-reserva de una reserva expirada.
- Reintento de pago tras un rechazo sin liberar la reserva ni cancelar la orden.
- Descuento de stock multi-ítem atómico e idempotente por `operationId` (ledger `stock_decrements`).
- Conversión del armador al carrito en una sola operación atómica e idempotente (`PUT /api/v1/carts`).
- Validación de IDs, textos y cantidades con límites explícitos y topes de colección en todos los servicios.
- Clave interna comparada en tiempo constante y `Bearer` inválido/vencido rechazado con 401 uniforme (también en rutas públicas).
- Contenedor con usuario no root y secretos de Compose obligatorios por entorno (`.env`), con guard de arranque para los defaults de desarrollo.
- OpenAPI 3.1 y Swagger UI en los 13 servicios, con los endpoints `/internal/**` fuera de la spec pública y las rutas de documentación permitidas sin aflojar la validación de `Bearer`.
- Correlation ID en MDC y respuesta, logs ECS con perfil `docker`, health público y métricas/Prometheus internas protegidas por clave, con contadores de pagos/conflictos y gauges de facturas pendientes y reservas activas.
- Punto de entrada único en 8080 con `api-gateway`: ruteo a los 13 servicios, timeouts HTTP, CORS por entorno, límite de tamaño, rate limiting por IP con `429`/`Retry-After` y propagación del correlation ID; `identity-service` movido a 8100.
- RBAC base: roles `BUYER/SELLER/ADMIN/SUPPORT` compartidos, JWT con `roles` + `role` legacy, endpoint interno de asignación de roles, aprobación de vendedores con `ROLE_ADMIN` que asigna `SELLER` en identidad y matriz 401/403 en identidad, vendedores y backoffice.
- Devoluciones (5.1): `deliveredAt` e historial de estados por suborden, `ReturnRequest` con ventana configurable `RETURNS_WINDOW_DAYS` (10 días), una solicitud abierta por suborden, transiciones `DELIVERED → RETURN_REQUESTED → REFUNDED` (o vuelta a `DELIVERED` al rechazar) y resolución restringida a `ADMIN`/`SUPPORT`.
- Reembolsos (5.2): `Refund` con total/parcial, motivo, estado, referencia y clave de idempotencia; endpoints internos protegidos con `X-Internal-Api-Key`, validación de pago aprobado y tope por pago, gateway Mercado Pago + sandbox local, registro manual para transferencias, y orquestación desde la aprobación con `REFUND_PENDING`, reintento programado y sin reposición de stock.
- Retención y elegibilidad de liquidación (5.3): retención configurable `SETTLEMENT_HOLDING_DAYS` (15 días desde `deliveredAt`), `GET /api/v1/orders/internal/settlement` que calcula por suborden (`DELIVERED` y retención cumplida, excluyendo devueltas/reembolsadas), y `amountToSettleArs` / fila `a_liquidar` en el resumen y CSV del backoffice (solo cálculo, sin payout).
- Conciliación diaria (5.4): tabla `reconciliation_reports` por fecha ART con totales, diferencia, faltantes, estado y reintentos; `MercadoPagoMovementsGateway` con adaptador HTTP y stub local; scheduler diario y endpoints internos protegidos e idempotentes por fecha, con reporte `FAILED` si el proveedor no responde.
- Split y comisiones configurables (5.5): `sellers.commission_rate`/`mp_user_id` y `seller_mp_connections` con `state` de un solo uso; OAuth authorize/callback con adaptador HTTP o sandbox; consulta interna de comisión con precedencia `SELLER > CATEGORY > GLOBAL` (default 5%, GPU/CPU 4%, MOTHERBOARD 4.5%); `category` en subórdenes y `payment_split_lines` por suborden; payload de preferencia MP con `marketplace_fee` y `split` solo si todos los vendedores están vinculados, `MP_UNLINKED_POLICY=BLOCK|ALLOW` y facturación de comisión desde la misma fuente con respaldo fijo.
- Catálogo en SQL (6.1): `Product.minPriceArs` denormalizado y sincronizado con las ofertas, `JpaSpecificationExecutor` + `Pageable`, búsqueda por nombre/marca/categoría, filtros exactos por specs y rango de precio, orden por precio/novedad y relevancia básica, `sort` opcional sin cambios de contrato, `@BatchSize` y migración `V4__catalog_search.sql` con backfill e índices.
- Postgres + Flyway, Docker Compose y CI para reproducir el entorno.

Quedan pendientes las Fases 6.2 a 7 del plan (categorías y atributos obligatorios, moderación, carga masiva, comparador, media, cuentas y administración), validar `docker compose up --build` con Docker real y el OAuth/split con credenciales sandbox de Mercado Pago, y el resto de la deuda por historia anotada en `PROGRESS.md`.

## Referencias del PRD

- 1-2: RF-020, RF-021, RF-024, RF-025
- 3: RF-001, RF-002, RF-003
- 4: RF-040
- 5: RF-041 a RF-046
- 6: RF-050 a RF-056
- 7: RF-030, RF-031
- 8: RF-010, RF-022, RF-030
- 9-10: RF-080 a RF-087
- 11: RF-060 a RF-062
- 12: RF-070, RF-071
- 13: RF-063, RF-064
- 14: RF-073, RF-074
