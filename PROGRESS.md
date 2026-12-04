# Progreso

**Estado:** en curso
**Actualizado:** 2026-12-04 09:11
**Rama:** main
**Sin commitear:** nada.

## Objetivo
Marketplace de componentes de PC del PRD (ARS, español, frontend externo vía `/api/v1`), en monorepo Maven. Alcance: MVP transaccional catálogo → pago. Historias 1 a 8 terminadas.

## Dónde me quedé
Historia 8 (vendedores) terminada. Nuevo `seller-service` (H2, puerto 8086): alta de vendedor autenticado con razón social y CUIT, estado `PENDING → APPROVED`, consulta del perfil propio, aprobación por endpoint interno con `X-Internal-Api-Key` y publicación/actualización/listado de ofertas propias. Solo un vendedor `APPROVED` puede publicar; una oferta por vendedor + producto maestro existente. El catálogo sumó endpoints internos protegidos con `X-Internal-Api-Key`: `POST /api/v1/catalog/offers`, `PUT /api/v1/catalog/offers/{offerId}` (valida dueño) y `GET /api/v1/catalog/sellers/{sellerId}/offers`. Suite completa: **110 tests (34 catálogo + 8 identidad + 7 carrito + 19 órdenes + 15 pagos + 11 inventario + 16 vendedor), 0 fallos**. Checks HTTP reales de identidad + catálogo + vendedor: **47/47**. Nada a medias.

## Siguiente paso
Seguir con `/story` historia 9 (armador: compatibilidad CPU/motherboard/RAM con niveles ERROR/WARNING/INFO).

## Pendiente
- [ ] Resto del backlog: historias 9 a 14.
- [ ] Deuda de vendedores: sin suspensión/baja, comisiones, vinculación OAuth con Mercado Pago ni reputación (RF-011 a RF-015); sin alta de producto maestro ni carga masiva (RF-022 completa/RF-023); la aprobación usa clave interna en lugar de un rol ADMIN real; las ofertas semilla del catálogo (`seller-1`) no tienen perfil en seller-service.
- [ ] Deuda de inventario: confirmar una reserva ya expirada devuelve 409 y deja la orden en `PENDING_PAYMENT` (definir compensación o reintento); confirmación multi-ítem no es atómica si el catálogo falla a mitad; el scheduler y `synchronized` solo protegen una instancia (sin lock distribuido).
- [ ] Deuda de pagos: al rechazar se cancela la orden, así que no se puede reintentar el pago (coherente con liberar la reserva); sin split (depende de vendedores), sin reembolsos/conciliación/retención (RF-054/055/056), sin verificar la llamada real a Mercado Pago.
- [ ] Deuda del checkout: `POST /orders` no es idempotente y no vacía el carrito; clientes HTTP sin timeouts; historial sin paginar.
- [ ] Deuda anotada: catálogo en memoria con N+1; agrupar params en `CatalogQuery`; evaluar Bean Validation; formato del 401 sin body.
- [ ] Los servicios no arrancan sin perfil `local`; `POST /carts` autenticado devuelve 201 al reutilizar; token inválido en rutas públicas se ignora.

## Hecho
- [x] Historias 1-2: catálogo con búsqueda, filtros y paginación; 22 tests + check HTTP.
- [x] Historia 3: identidad con registro, login JWT y consulta propia; 8 tests + check HTTP 7/7.
- [x] Historia 4: carrito de invitado/registrado con merge; 7 tests + checks HTTP.
- [x] Historia 5: checkout con subórdenes por vendedor y conflicto 409; 9 tests; suite total 46 en verde; check HTTP 27/27; commit `ecb216c`.
- [x] Historia 6: pagos por transferencia y Mercado Pago, webhook firmado e idempotente, callback interno; 15 tests de pagos + 13 de órdenes; suite total 65; check HTTP 46/46; commit `9ef7301`.
- [x] Historia 7: reservas de stock con TTL, confirmación/liberación y expiración automática; checkout reserva y los webhooks confirman/liberan; 11 tests de inventario; suite total 82; check HTTP 64/64; commit `8860adb`.
- [x] Historia 8: alta y aprobación de vendedores, publicación/actualización de ofertas y stock con integración al catálogo; 16 tests de vendedor + 9 de catálogo; suite total 110; check HTTP 47/47; commit `feat(seller)`.
- [x] Repo git inicializado; cada historia commiteada por separado.

## Notas
- Puertos: identity 8080, catalog 8081, cart 8082, order 8083, payment 8084, inventory 8085, seller 8086.
- Decisiones de vendedores: el JWT identifica al usuario por email y la autorización de vendedor sale del perfil en seller-service (no se agregó rol nuevo a identidad); aprobación con `X-Internal-Api-Key`; solo ofertas sobre productos maestros existentes; una oferta por vendedor + producto (repetir devuelve 409); precio > 0 y stock >= 0; seller-service es el dueño del perfil y el catálogo de las ofertas.
- Decisiones de inventario: reservas por `orderId`; el catálogo sigue siendo la fuente de verdad del stock; TTL configurable (15 min); expiración sin Redis con `@Scheduled`; endpoints internos protegidos con `X-Internal-Api-Key`; reutilizar una reserva `ACTIVE`/`CONFIRMED` es idempotente y una reserva `RELEASED`/`EXPIRED` bloquea reintentos con el mismo `orderId`.
- Decisiones de pagos: gateway abstracto (`MERCADOPAGO_ACCESS_TOKEN` vacío → sandbox local); webhook normalizado `{eventId,paymentId,status}` con firma HMAC; idempotencia por `eventId`; callback interno a `order-service` con `X-Internal-Api-Key`; sin split todavía.
- Para levantar: `SPRING_PROFILES_ACTIVE=local` **y** perfil Maven `-Plocal` (H2 runtime y datos de ejemplo del catálogo). Maven está en `E:\Program Files\JetBrains\IntelliJ IDEA 2026.3.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd`.
- Boot 4: `@LocalServerPort` en `org.springframework.boot.test.web.server`; Jackson 3; el `application.properties` de test tapa al de `main` (duplicar properties). Los `.jar` no se repackage solos: para checks HTTP usar `spring-boot:run` o repackage explícito.
