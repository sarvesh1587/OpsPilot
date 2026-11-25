# Milestone 0 walkthrough: what we built and why

Sarvesh, yeh file Milestone 0 ka "class notes" hai. Read it with the code open side by side.
Interview mein agar koi pooche "how did you set up your project?", answer isi file se nikalna chahiye.

---

## 1. Why a monorepo with four folders?

| Folder | Kyun hai |
|--------|----------|
| `backend/` | Spring Boot API. Saara business logic aur security yahan. |
| `frontend/` | React app. Sirf UI; it never decides who is allowed to do what. |
| `infrastructure/` | Docker Compose today, Terraform + CI later. "Code jo servers banata hai." |
| `docs/` | Decisions and design. Real teams write *why*, not only *what*. |

One repo means one pull request can change the API, the UI that uses it, and the docs together.

---

## 2. `backend/pom.xml`: dependencies

- **`spring-boot-starter-parent`**: a "version manager". Hum har library ka version khud nahi likhte;
  Boot ka tested combination use hota hai. That's why most dependencies have no `<version>`.
- **Boot 4 change:** auto-configuration is now split into small modules. So it is
  `spring-boot-starter-webmvc` (pehle `-web` tha) and `spring-boot-starter-flyway` (pehle sirf `flyway-core`
  add karte the). Agar tum purane Boot 3 tutorials follow karoge, yeh difference yaad rakhna.
- **`flyway-database-postgresql`**: Flyway 10+ keeps each database's support in a separate jar.
- **`postgresql` with `<scope>runtime`**: our code never imports driver classes, only JDBC uses it at runtime.
- **Lombok `optional` + `annotationProcessorPaths`**: Lombok generates code at *compile time*.
  Java compiler ko explicitly batana padta hai ki Lombok processor run kare, warna `@Getter` silently kaam nahi karega.
- **Testcontainers**: tests start a real PostgreSQL in Docker. H2 (in-memory DB) PostgreSQL jaisa behave
  nahi karta, especially constraints. Multi-tenancy bugs constraints mein hi pakde jaate hain.

`mvnw` (Maven Wrapper): anyone can build without installing Maven, and everyone uses the same Maven version.

---

## 3. `OpsPilotApplication.java`

```java
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class OpsPilotApplication {
```

- `@SpringBootApplication` = configuration + auto-configuration + component scan of `com.opspilot` **and all sub-packages**.
  Isliye main class root package mein rakhi hai: `com.opspilot.customer` etc. automatically scan honge.
- `exclude = UserDetailsServiceAutoConfiguration.class`: by default Spring Security creates a fake user
  "user" with a random password printed in logs. We don't want a fake user; real users come from the DB in the auth milestone.

---

## 4. `common/config/SecurityConfig.java`

```java
.csrf(AbstractHttpConfigurer::disable)
.sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
.formLogin(AbstractHttpConfigurer::disable)
.httpBasic(AbstractHttpConfigurer::disable)
.authorizeHttpRequests(auth -> auth
        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
        .requestMatchers("/api/v1/system/ping").permitAll()
        .anyRequest().denyAll());
```

Line by line:
1. **CSRF off**: CSRF attacks misuse the browser's *cookies*. Hum JWT `Authorization` header use karenge, cookies nahi, so CSRF protection ka kaam nahi.
2. **STATELESS**: server koi `HttpSession` nahi banayega. Every request carries its own token. This is what lets us run 3 backend instances behind a load balancer later.
3. **formLogin / httpBasic off**: yeh API hai, HTML login page ya browser popup nahi chahiye.
4. **permitAll** only for health and ping.
5. **`anyRequest().denyAll()`**: "deny by default". Agar kal koi naya controller banaye aur security bhool jaaye, it is still blocked. Secure by default > secure by remembering.

Interview line: *"Until authentication existed, my security config was deny-by-default so no endpoint could be accidentally public."*

---

## 5. `system/PingController.java`

A tiny public endpoint returning `{service, status, timestamp}`. Why not only Actuator? Actuator checks
infrastructure (DB, disk). Ping checks the **frontend → Vite proxy → backend** path, the same path every real API call will use.

---

## 6. `application.yml` and `application-local.yml`

```yaml
datasource:
  url: ${DB_URL}
  username: ${DB_USERNAME}
  password: ${DB_PASSWORD}
```
`${...}` = "read from environment". Password code mein kabhi nahi likha. In prod, AWS will inject these.

```yaml
jpa:
  hibernate:
    ddl-auto: validate
  open-in-view: false
```
- `validate`: Hibernate tables **create/alter nahi karega**, sirf check karega ki entity aur table match karte hain. Schema banane ka kaam Flyway ka hai.
- `open-in-view: false`: by default Spring keeps the DB session open until the JSON response is written, so lazy fields can silently fire extra queries from the controller (hidden N+1). We switch it off so all DB work happens inside `@Transactional` service methods.

`application-local.yml`:
```yaml
spring:
  config:
    import: optional:file:../.env[.properties]
```
Local profile repo-root ki `.env` file padhta hai. `optional:` = file na ho to crash mat karo. `[.properties]` = treat the file as `KEY=VALUE` properties.
`spring.profiles.default: local` means: if nobody sets a profile, use `local`. Prod will set `SPRING_PROFILES_ACTIVE=prod`.

---

## 7. Flyway: `db/migration/V1__baseline.sql`

Naming rule: `V<version>__<description>.sql` (double underscore). On startup Flyway:
1. Creates `flyway_schema_history` if missing.
2. Runs every migration not yet recorded, in version order.
3. Stores a checksum. **Agar tumne applied migration edit ki, next startup fail hoga.** Changes = new file (V2, V3...).

V1 creates nothing on purpose: we proved Flyway works without inventing tables before the schema is designed.

---

## 8. `infrastructure/docker/docker-compose.yml`

- `${POSTGRES_PASSWORD:?...}`: variable missing ho to compose **fail** karega instead of starting with an empty password.
- `127.0.0.1:5432:5432`: DB sirf tumhare laptop se reachable, poore Wi-Fi network se nahi.
- Named volume `opspilot-postgres-data`: `docker compose down` ke baad bhi data rehta hai; `down -v` deletes it.
- `healthcheck` with `pg_isready`: Docker knows when Postgres is actually ready to accept connections, not just "container started".

---

## 9. Tests: `FoundationIntegrationTest`

| Test | Proves |
|------|--------|
| `healthEndpointIsPublicAndUp` | App boots, DB connection works, health is public |
| `flywayAppliedBaselineMigration` | Flyway ran and is at version 1 |
| `pingEndpointIsPublic` | Our controller + security rule work |
| `unknownEndpointsAreDeniedByDefault` | `/api/v1/customers` → 403 (deny by default) |

`@ServiceConnection` on the container bean: Spring Boot automatically points the DataSource at the
throwaway container, so tests never touch your dev DB.

---

## 10. Frontend structure

```
src/app/AppProviders.tsx   QueryClientProvider + RouterProvider (global "wrappers")
src/app/router.tsx         route table (/, /about, * → 404)
src/layouts/RootLayout.tsx header + <Outlet/> (child route renders here)
src/shared/api/httpClient.ts  one Axios instance (JWT interceptor goes here later)
src/features/system/api/ping.ts  Zod schema + fetch function + useQuery hook
src/features/system/components/BackendStatusCard.tsx  UI using the hook
src/pages/                 route-level pages
```

Key ideas:
- **Feature-based**: jab "customers" feature banega, uska API code, hooks aur components `features/customers/` mein honge, poore project mein bikhre nahi.
- **TanStack Query** handles loading/error/caching. Tum `useState + useEffect + fetch` manually nahi likhoge.
- **Zod `.parse()`**: TypeScript types sirf compile time pe hain. Backend ne galat JSON bheja to Zod runtime pe pakdega.
- **Vite proxy** (`vite.config.ts`): browser `localhost:5173/api/...` call karta hai, Vite use `localhost:8080` forward karta hai. Same origin, so no CORS headache in dev.
- **Tailwind v4**: `@import "tailwindcss";` in `index.css` + `@tailwindcss/vite` plugin. No `tailwind.config.js` needed anymore.

---

## 11. Practice task (try before asking for the solution)

**Task: add a "build info" endpoint the professional way.**

1. Expose Actuator's `info` endpoint publicly (it's already in `management.endpoints.web.exposure.include`, but security blocks it). Which line in `SecurityConfig` do you change?
2. Make `/actuator/info` return the app name and version. Hint: look up `management.info.env.enabled` and `info.app.*` properties, or the `build-info` goal of `spring-boot-maven-plugin`.
3. Add a test in `FoundationIntegrationTest` that calls `/actuator/info` and asserts the version is `0.0.1-SNAPSHOT`.
4. Run `./mvnw test`. All 5 tests should pass.

**Bonus questions (answer in your own words, interview practice):**
- Why `denyAll()` and not `authenticated()` for unknown URLs right now?
- What happens if you edit `V1__baseline.sql` after it has run? Try it, read the error, then undo it.
- Stop the Postgres container and call `/actuator/health`. What changes, and which HTTP status code do you get? Why is that useful for a load balancer?
