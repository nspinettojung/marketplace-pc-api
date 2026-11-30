# Progreso

**Estado:** en curso
**Actualizado:** 2026-11-30 17:10
**Rama:** main
**Sin commitear:** historia 5 (`order-service`, módulo en `pom.xml`, notas).

## Objetivo
Marketplace de componentes de PC del PRD (ARS, español, frontend externo vía `/api/v1`), en monorepo Maven. Alcance: MVP transaccional catálogo → pago. Historias 1, 2, 3, 4 y 5 terminadas.

## Dónde me quedé
Historia 5 (checkout y órdenes) terminada. Nuevo `order-service` (H2, puerto 8083): `POST /api/v1/orders` toma el carrito propio con Bearer, revalida cada ítem contra catálogo (precio, stock, disponibilidad), divide en subórdenes por vendedor y persiste en `PENDING_PAYMENT`; `GET /orders` (historial propio, más nuevas primero) y `GET /orders/{id}` (dueño 200, otro 403, inexistente 404). Conflicto de checkout devuelve 409 con `issues[]` (`PRICE_CHANGED`, `INSUFFICIENT_STOCK`, `UNAVAILABLE`) y no persiste. Suite: **46 tests (22 catálogo + 8 identidad + 7 carrito + 9 órdenes), 0 fallos, BUILD SUCCESS**. Checks HTTP reales de punta a punta: **27/27**. Nada a medias.

## Siguiente paso
`/story` historia 6 (pagos: transferencia bancaria y Mercado Pago sandbox con webhook idempotente).

## Pendiente
- [ ] `/story` historia 6 con visto bueno → `/pair`.
- [ ] Resto del backlog: historias 6 a 14.
- [ ] Deuda del checkout: `POST /orders` no es idempotente (repetirlo crea otra orden) y no vacía el carrito (la limpieza va con pagos, historia 6).
- [ ] Deuda del checkout: los clientes HTTP de `order-service` no tienen timeouts; el historial y el detalle no paginan.
- [ ] Deuda anotada: búsqueda del catálogo en memoria con N+1; agrupar params en `CatalogQuery`; evaluar Bean Validation; decidir formato del 401 (hoy sin body).
- [ ] `catalog-service`/`identity-service`/`cart-service`/`order-service` no arrancan sin perfil `local` (no hay datasource en properties base; solo `server.port`).
- [ ] `HttpCatalogClient` del carrito sin timeouts: si catálogo no responde, el carrito queda colgado.
- [ ] `POST /api/v1/carts` con token devuelve 201 aunque reutilice el carrito existente (semántica a ajustar, quizá 200).
- [ ] Token inválido en rutas públicas se ignora (se trata como invitado); decidir si debe ser 401.
- [ ] Concurrencia del carrito resuelta con `synchronized`: válido para una instancia, no para varias.

## Hecho
- [x] Backlog de 14 historias aprobado; historias 1 y 2 (19 tests + check HTTP de catálogo).
- [x] Historia 3: 5/5 ciclos TDD; check HTTP de identidad 7/7; bug de `/error` corregido.
- [x] Test de regresión con servidor real: rojo sin el fix, verde con él; cubre además el mensaje del 409.
- [x] Revisión de código: hallazgos aplicados y decisiones tomadas (filtro desconocido se ignora; mensajes expuestos).
- [x] Historia 4: 6 ciclos TDD (carrito vacío, ítems y totales, validaciones, PATCH/DELETE, auth y propiedad, merge); checks HTTP invitado y registrado; puertos separados.
- [x] Repo git inicializado: catálogo (historias 1-2), identidad (3) y carrito (4) en commits separados.
- [x] Historia 5: 7 ciclos TDD (orden de un vendedor, división por vendedor, precio, stock/disponibilidad, vacío/401, historial, detalle); checks HTTP reales 27/27; cuatro servicios corriendo juntos.

## Notas
- Puertos locales: identity 8080, catalog 8081, cart 8082, order 8083. `cart-service` apunta a `http://localhost:8081` por defecto (`CATALOG_URL` lo pisa); `order-service` a `http://localhost:8082` y `http://localhost:8081` (`CART_URL`/`CATALOG_URL`).
- Decisiones del checkout: solo compradores registrados (el invitado debe fusionar antes); no reserva stock, solo valida; si el precio cambió se rechaza la orden para que el comprador decida; el carrito no se vacía hasta integrar pagos (historia 6).
- Para levantar los servicios: `SPRING_PROFILES_ACTIVE=local` **y** perfil Maven `-Plocal` (el perfil Maven aporta H2 runtime).
- Decisiones del carrito: el precio se congela al agregar (el checkout lo revalida); el stock solo se valida al agregar (la reserva es la historia 7); sin Redis, H2 en modo PostgreSQL.
- Decisiones de catálogo: filtro de spec desconocido devuelve lista vacía (sin whitelist); `size` máximo 100 (400 si se excede); mensajes de error visibles.
- `server.error.include-message` está deprecado en Boot 4; la property válida es `spring.web.error.include-message`.
- No usar `@Component` en filtros agregados a la cadena: Boot los registra además en el contenedor. Se instancia en `SecurityConfig`.
- Check manual: Maven no está en PATH; usar `E:\Program Files\JetBrains\IntelliJ IDEA 2026.3.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd`. PowerShell rompe JSON inline a `curl.exe`: usar `--data-binary "@archivo.json"`.
- Seguridad: jjwt 0.12.5; BCrypt; filtro Bearer; expiración 3600 s; H2 en modo PostgreSQL porque Docker no está disponible.
- Boot 4: `@AutoConfigureMockMvc` en `org.springframework.boot.webmvc.test.autoconfigure`; `@LocalServerPort` en `org.springframework.boot.test.web.server`; Jackson 3 (`tools.jackson`); el `application.properties` de test tapa al de `main` (duplicar `jwt.*` en ambos).
