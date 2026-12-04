# Progreso

**Estado:** en curso
**Actualizado:** 2026-12-04 08:28
**Rama:** main
**Sin commitear:** nada.

## Objetivo
Marketplace de componentes de PC del PRD (ARS, español, frontend externo vía `/api/v1`), en monorepo Maven. Alcance: MVP transaccional catálogo → pago. Historias 1 a 6 terminadas; la 6 queda por commitear.

## Dónde me quedé
Historia 6 (pagos) terminada. Nuevo `payment-service` (H2, puerto 8084): `POST /api/v1/payments` crea pagos por transferencia (alias/CBU/vencimiento a 48 h) y por Mercado Pago (`preferenceId`/`initPoint` vía `MercadoPagoGateway`; `LocalSandboxGateway` si no hay token). `GET /api/v1/payments/{id}` con control de dueño. Webhook público `POST /api/v1/payments/webhooks/mercadopago` con firma HMAC-SHA256 del manifiesto `id:<paymentId>;request-id:<requestId>;ts:<ts>;`, idempotencia por `eventId`, aprobación/rechazo del pago y callback interno a `order-service`. En `order-service`: `POST /api/v1/orders/{id}/payment` con `X-Internal-Api-Key`, idempotente, pasa la orden y sus subórdenes a `PAID`. Suite completa: **65 tests (22 catálogo + 8 identidad + 7 carrito + 13 órdenes + 15 pagos), 0 fallos**. Checks HTTP reales con los cinco servicios: **46/46**. Nada a medias.

## Siguiente paso
Seguir con `/story` historia 7 (stock: reservas con TTL y liberación automática).

## Pendiente
- [ ] Resto del backlog: historias 7 a 14.
- [ ] Deuda del checkout: `POST /orders` no es idempotente y no vacía el carrito; clientes HTTP sin timeouts; historial sin paginar.
- [ ] Deuda de pagos: sin split (depende de vendedores), sin reembolsos/conciliación/retención (RF-054/055/056), sin verificar la llamada real a Mercado Pago.
- [ ] Deuda anotada: catálogo en memoria con N+1; agrupar params en `CatalogQuery`; evaluar Bean Validation; formato del 401 sin body.
- [ ] Los servicios no arrancan sin perfil `local`; `POST /carts` autenticado devuelve 201 al reutilizar; token inválido en rutas públicas se ignora.

## Hecho
- [x] Historias 1-2: catálogo con búsqueda, filtros y paginación; 22 tests + check HTTP.
- [x] Historia 3: identidad con registro, login JWT y consulta propia; 8 tests + check HTTP 7/7.
- [x] Historia 4: carrito de invitado/registrado con merge; 7 tests + checks HTTP.
- [x] Historia 5: checkout con subórdenes por vendedor y conflicto 409; 9 tests; suite total 46 en verde; check HTTP 27/27; commit `ecb216c`.
- [x] Historia 6: pagos por transferencia y Mercado Pago, webhook firmado e idempotente, callback interno; 15 tests de pagos + 13 de órdenes; suite total 65; check HTTP 46/46; commit `feat(payment)`.
- [x] Repo git inicializado; cada historia commiteada por separado.

## Notas
- Puertos: identity 8080, catalog 8081, cart 8082, order 8083, payment 8084.
- Decisiones de pagos: gateway abstracto (`MERCADOPAGO_ACCESS_TOKEN` vacío → sandbox local); webhook normalizado `{eventId,paymentId,status}` con firma HMAC; idempotencia por `eventId`; callback interno a `order-service` con `X-Internal-Api-Key`; sin split todavía.
- Para levantar: `SPRING_PROFILES_ACTIVE=local` **y** perfil Maven `-Plocal` (H2 runtime). Maven está en `E:\Program Files\JetBrains\IntelliJ IDEA 2026.3.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd`.
- Boot 4: `@LocalServerPort` en `org.springframework.boot.test.web.server`; Jackson 3; el `application.properties` de test tapa al de `main` (duplicar properties).
