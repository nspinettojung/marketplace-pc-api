# Progreso

**Estado:** en curso
**Actualizado:** 2026-12-05 09:48
**Rama:** main
**Sin commitear:** nada.

## Objetivo
Marketplace de componentes de PC del PRD (ARS, español, frontend externo vía `/api/v1`), en monorepo Maven. Alcance: MVP transaccional catálogo → pago. Historias 1 a 11 terminadas.

## Dónde me quedé
Historia 11 (envíos) terminada. Nuevo `shipping-service` (puerto 8089, H2 + JWT): `POST /api/v1/shipping/quotes` (público, zonas CABA/GBA/interior, tarifa base + kg real/volumétrico), `POST/GET /api/v1/shipping/shipments`, `GET /{id}/label` (PDF con OpenPDF), `GET /api/v1/shipping/tracking/{trackingNumber}` (público), `PATCH /{id}/status` (solo el vendedor dueño) y `POST /api/v1/shipping/webhooks/tracking` (`X-Internal-Api-Key`, idempotente por `eventId`). Operadores sandbox `CORREO_ARGENTINO`, `ANDREANI`, `PICKUP_BRANCH` y `PICKUP_SELLER`; el retiro en sucursal/local salta de `READY_FOR_PICKUP` a `DELIVERED`. `order-service` sumó `GET /api/v1/orders/sub-orders/{id}` y `PATCH /api/v1/orders/sub-orders/{id}/status` (internos, idempotentes) y sincroniza el estado global de la orden; el retiro puede entregar directo desde `PREPARING` sin pasar por `SHIPPED`. Se sembraron `seller-1`/`seller-2` aprobados en seller-service. Suite completa: **174 tests (34 catálogo + 8 identidad + 7 carrito + 24 órdenes + 15 pagos + 11 inventario + 16 vendedor + 19 compatibilidad + 21 builder + 19 envíos), 0 fallos**. Checks HTTP reales de envíos end-to-end: **72/72**. Nada a medias.

## Siguiente paso
Seguir con `/story` historia 12 (reseñas y calificaciones con compra verificada).

## Pendiente
- [ ] Resto del backlog: historias 12 a 14.
- [ ] Deuda del armador: la conversión al carrito no es atómica (crea el carrito y agrega ítems uno a uno), no es idempotente y no vacía el carrito previo; el precio no se persiste; sin borrado de builds ni paginación del listado; la potencia es una estimación por TDP declarado y no cubre otros consumos.
- [ ] Deuda de compatibilidad: reglas v1 en JSON sin backoffice ni edición en caliente; solo CPU/motherboard/RAM (faltan GPU, fuente, gabinete, coolers y almacenamiento de §8.2); sin filtrado de opciones compatibles (RF-081), sin consumo/potencia (RF-083) ni alternativas (RF-086); no se midió el p95 < 200 ms; specs libres sin validar al publicar; endpoint público sin rate limiting y cliente del catálogo sin timeouts.
- [ ] Deuda de vendedores: sin suspensión/baja, comisiones, vinculación OAuth con Mercado Pago ni reputación (RF-011 a RF-015); sin alta de producto maestro ni carga masiva (RF-022 completa/RF-023); la aprobación usa clave interna en lugar de un rol ADMIN real; los perfiles semilla `seller-1`/`seller-2` solo existen en el perfil local.
- [ ] Deuda de inventario: confirmar una reserva ya expirada devuelve 409 y deja la orden en `PENDING_PAYMENT` (definir compensación o reintento); confirmación multi-ítem no es atómica si el catálogo falla a mitad; el scheduler y `synchronized` solo protegen una instancia (sin lock distribuido).
- [ ] Deuda de pagos: al rechazar se cancela la orden, así que no se puede reintentar el pago (coherente con liberar la reserva); sin split (depende de vendedores), sin reembolsos/conciliación/retención (RF-054/055/056), sin verificar la llamada real a Mercado Pago.
- [ ] Deuda de envíos: operadores simulados sin integración real con Correo Argentino/Andreani; sin devoluciones ni reembolsos logísticos; sin listado paginado de envíos; peso y dimensiones se informan manualmente; webhooks sin reintentos ni cola; el retiro se entrega con el mismo estado `DELIVERED` que un envío a domicilio.
- [ ] Deuda del checkout: `POST /orders` no es idempotente y no vacía el carrito; clientes HTTP sin timeouts; historial sin paginar.
- [ ] Deuda anotada: catálogo en memoria con N+1; agrupar params en `CatalogQuery`; evaluar Bean Validation; formato del 401 sin body.
- [ ] Los servicios con H2 no arrancan sin perfil `local`; `POST /carts` autenticado devuelve 201 al reutilizar; token inválido en rutas públicas se ignora.

## Hecho
- [x] Historias 1-2: catálogo con búsqueda, filtros y paginación; 22 tests + check HTTP.
- [x] Historia 3: identidad con registro, login JWT y consulta propia; 8 tests + check HTTP 7/7.
- [x] Historia 4: carrito de invitado/registrado con merge; 7 tests + checks HTTP.
- [x] Historia 5: checkout con subórdenes por vendedor y conflicto 409; 9 tests; suite total 46 en verde; check HTTP 27/27; commit `ecb216c`.
- [x] Historia 6: pagos por transferencia y Mercado Pago, webhook firmado e idempotente, callback interno; 15 tests de pagos + 13 de órdenes; suite total 65; check HTTP 46/46; commit `9ef7301`.
- [x] Historia 7: reservas de stock con TTL, confirmación/liberación y expiración automática; checkout reserva y los webhooks confirman/liberan; 11 tests de inventario; suite total 82; check HTTP 64/64; commit `8860adb`.
- [x] Historia 8: alta y aprobación de vendedores, publicación/actualización de ofertas y stock con integración al catálogo; 16 tests de vendedor + 9 de catálogo; suite total 110; check HTTP 47/47; commit `feat(seller)`.
- [x] Historia 9: motor de compatibilidad CPU/motherboard/RAM con reglas versionadas en JSON y severidades ERROR/WARNING/INFO; 19 tests; suite total 129; check HTTP 52/52; commit `feat(compatibility)`.
- [x] Historia 10: armador con builds guardadas, edición/duplicado, visibilidad compartible, precio y consumo recalculados, y conversión al carrito por vendedor más barato o vendedor único; 21 tests; suite total 150; check HTTP 69/69; commit `feat(builder)`.
- [x] Historia 11: envíos con cotización pública por zona, envío con etiqueta PDF, seguimiento público, retiro en sucursal/local y actualización de tracking por vendedor o webhook interno idempotente; endpoints internos de suborden en order-service; 19 tests de envíos; suite total 174; check HTTP 72/72.
- [x] Repo git inicializado; cada historia commiteada por separado.

## Notas
- Puertos: identity 8080, catalog 8081, cart 8082, order 8083, payment 8084, inventory 8085, seller 8086, compatibility 8087, builder 8088, shipping 8089.
- Decisiones de compatibilidad: endpoint público y stateless; el catálogo es la fuente de las specs; reglas declarativas en `compatibility-rules.json` versionadas como `v1`; build parcial permitida (solo CPU + motherboard); una respuesta `200` con `valid`/`issues` representa el resultado de negocio, mientras faltantes/errores de datos son `400`, componente inexistente `404` y catálogo caído `502`; issues ordenados ERROR → WARNING → INFO. Se agregaron motherboards y RAMs de ejemplo con specs normalizadas a `data-local.sql`.
- Decisiones del armador: el JWT identifica al dueño por email; `PRIVATE`/`PUBLIC` con token de compartir estable (no se regenera al ocultar); el precio y la compatibilidad se recalculan en cada lectura contra catálogo/compatibilidad (no se persisten); `ERROR` bloquea solo la conversión al carrito, no el guardado; `CHEAPEST` toma la oferta más barata con stock y `SINGLE_SELLER` el vendedor común más barato (si no hay, `409`); `PSU_INSUFFICIENT_WATTAGE` es un `WARNING` agregado por el builder; margen de fuente configurable en `builder.psu-margin` (25%).
- Decisiones de vendedores: el JWT identifica al usuario por email y la autorización de vendedor sale del perfil en seller-service (no se agregó rol nuevo a identidad); aprobación con `X-Internal-Api-Key`; solo ofertas sobre productos maestros existentes; una oferta por vendedor + producto (repetir devuelve 409); precio > 0 y stock >= 0; seller-service es el dueño del perfil y el catálogo de las ofertas.
- Decisiones de inventario: reservas por `orderId`; el catálogo sigue siendo la fuente de verdad del stock; TTL configurable (15 min); expiración sin Redis con `@Scheduled`; endpoints internos protegidos con `X-Internal-Api-Key`; reutilizar una reserva `ACTIVE`/`CONFIRMED` es idempotente y una reserva `RELEASED`/`EXPIRED` bloquea reintentos con el mismo `orderId`.
- Decisiones de pagos: gateway abstracto (`MERCADOPAGO_ACCESS_TOKEN` vacío → sandbox local); webhook normalizado `{eventId,paymentId,status}` con firma HMAC; idempotencia por `eventId`; callback interno a `order-service` con `X-Internal-Api-Key`; sin split todavía.
- Decisiones de envíos: cotización pública y tarifa base + kg facturable (el mayor entre peso real y volumétrico `L×W×H/5000`), con multiplicador por zona (CABA 1000-1499, GBA 1500-1999, interior el resto); operadores sandbox y precio redondeado a ARS. El retiro en sucursal usa una dirección fija por zona y el retiro en el vendedor exige `pickupAddress`; la etiqueta PDF se genera con OpenPDF. El vendedor sale de `/api/v1/sellers/me` y solo el dueño de la suborden puede crear/actualizar el envío; el comprador o el vendedor pueden leerlo y el tracking es público. El webhook interno se protege con `X-Internal-Api-Key` y es idempotente por `eventId`; el estado global de la orden se recalcula cuando todas las subórdenes despachan/entregan, y el retiro puede pasar de `PREPARING` a `DELIVERED` sin `SHIPPED`. `seller-1`/`seller-2` se siembran aprobados en `seller-service/data-local.sql` para los checks locales.
- Para levantar: `SPRING_PROFILES_ACTIVE=local` **y** perfil Maven `-Plocal` (H2 runtime y datos de ejemplo del catálogo). Maven está en `E:\Program Files\JetBrains\IntelliJ IDEA 2026.3.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd`.
- Boot 4: `@LocalServerPort` en `org.springframework.boot.test.web.server`; Jackson 3; el `application.properties` de test tapa al de `main` (duplicar properties). Los `.jar` no se repackage solos: para checks HTTP usar `spring-boot:run` o repackage explícito.
