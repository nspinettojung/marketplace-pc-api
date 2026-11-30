# Progreso

**Estado:** en curso
**Actualizado:** 2026-11-30 16:40
**Rama:** main
**Sin commitear:** nada; historias 1-2, 3 y 4 quedaron en tres commits locales.

## Objetivo
Marketplace de componentes de PC del PRD (ARS, español, frontend externo vía `/api/v1`), en monorepo Maven. Alcance: MVP transaccional catálogo → pago. Historias 1, 2, 3 y 4 terminadas.

## Dónde me quedé
Historia 4 (carrito) terminada. Nuevo `cart-service` (H2, puerto 8082): carrito de invitado por id (capability), un carrito por comprador registrado con JWT, ítems por `offerId` que acumulan cantidad, PATCH/DELETE, validación contra catálogo (400 cantidad, 404 oferta, 409 no disponible/sin stock) y merge del carrito invitado al del comprador con revalidación y borrado del invitado. En catálogo se agregó el endpoint interno `GET /api/v1/catalog/offers/{offerId}`. Suite: **37 tests (22 catálogo + 8 identidad + 7 carrito), 0 fallos, BUILD SUCCESS**. Checks HTTP: invitado 10/10 y registrado/merge 10/10. Nada a medias.

## Siguiente paso
`/story` historia 5 (checkout: orden y subórdenes por vendedor con revalidación de precio y stock).

## Pendiente
- [ ] `/story` historia 5 con visto bueno → `/pair`.
- [ ] Resto del backlog: historias 5 a 14.
- [ ] Deuda anotada: búsqueda del catálogo en memoria con N+1; agrupar params en `CatalogQuery`; evaluar Bean Validation; decidir formato del 401 (hoy sin body).
- [ ] `catalog-service`/`identity-service`/`cart-service` no arrancan sin perfil `local` (no hay datasource en properties base; solo `server.port` en catálogo).
- [ ] `HttpCatalogClient` sin timeouts: si catálogo no responde, el carrito queda colgado.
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

## Notas
- Puertos locales: identity 8080, catalog 8081, cart 8082. `cart-service` apunta a `http://localhost:8081` por defecto (`CATALOG_URL` lo pisa).
- Decisiones del carrito: el precio se congela al agregar (el checkout revalidará); el stock solo se valida al agregar (la reserva es la historia 7); sin Redis, H2 en modo PostgreSQL.
- Decisiones de catálogo: filtro de spec desconocido devuelve lista vacía (sin whitelist); `size` máximo 100 (400 si se excede); mensajes de error visibles.
- `server.error.include-message` está deprecado en Boot 4; la property válida es `spring.web.error.include-message`.
- No usar `@Component` en filtros agregados a la cadena: Boot los registra además en el contenedor. Se instancia en `SecurityConfig`.
- Check manual: Maven no está en PATH; usar `E:\Program Files\JetBrains\IntelliJ IDEA 2026.3.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd`. PowerShell rompe JSON inline a `curl.exe`: usar `--data-binary "@archivo.json"`.
- Seguridad: jjwt 0.12.5; BCrypt; filtro Bearer; expiración 3600 s; H2 en modo PostgreSQL porque Docker no está disponible.
- Boot 4: `@AutoConfigureMockMvc` en `org.springframework.boot.webmvc.test.autoconfigure`; `@LocalServerPort` en `org.springframework.boot.test.web.server`; Jackson 3 (`tools.jackson`); el `application.properties` de test tapa al de `main` (duplicar `jwt.*` en ambos).
