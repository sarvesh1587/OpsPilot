# Milestone 15 walkthrough: CI, containers, observability

Ab tak OpsPilot "mere laptop pe chalta hai" tha. Is milestone ka goal: **koi bhi machine pe same tarah build ho, same
tarah chale, aur chalte waqt dikhe ki andar kya ho raha hai.** Abhi kuch bhi deploy nahi hua (woh Milestone 16, aur
pehle permission).

```
push ──> GitHub Actions: backend tests ─┐
                     frontend lint+build ├─> docker build (no push)
                                         ┘
docker compose --profile app --profile observability
   backend:8080 (API, public) ── backend:8081 (metrics, internal) <── Prometheus :9090 <── Grafana :3000
```

---

## 1. Dockerfile: multi-stage + layers

```dockerfile
FROM eclipse-temurin:21-jdk-alpine AS build      # Maven + JDK: bada image, sirf build ke liye
COPY mvnw pom.xml ./
RUN ./mvnw dependency:go-offline                  # yeh layer tab tak cached jab tak pom.xml same
COPY src/ src/
RUN ./mvnw package -DskipTests && java -Djarmode=tools -jar target/*.jar extract --layers --launcher ...

FROM eclipse-temurin:21-jre-alpine                # sirf JRE: chhota, kam attack surface
COPY --from=build /extracted/dependencies/ ./     # 60 MB, kabhi kabhi badalta hai
COPY --from=build /extracted/application/ ./      # kuch 100 KB, har commit pe badalta hai
USER opspilot                                      # root nahi
```

**Kyun layers?** Docker har `COPY` ko alag layer banata hai aur sirf badli hui layer dobara upload/download hoti hai.
Fat jar ek hi layer hota toh har code change pe poora 60+ MB jaata.

**`-XX:MaxRAMPercentage=75`:** container ko 1 GB diya toh heap ~750 MB. Fixed `-Xmx` container limit se bada ho jaye toh
kernel JVM ko maar deta hai (OOMKilled) bina kisi Java error ke.

**Honest note:** is sandbox mein container ke andar se Maven Central tak network nahi tha (proxy certificate), isliye
stage 1 yahan nahi chala. Runtime stage same rakh ke host pe bana jar use kiya aur woh image chala ke check kiya. Poora
multi-stage build CI mein chalega.

---

## 2. Compose profiles

```bash
docker compose ... up -d                                        # sirf PostgreSQL (pehle jaisa)
docker compose ... --profile app up -d --build                  # + backend container
docker compose ... --profile app --profile observability up -d  # + Prometheus + Grafana
```

Container ke andar `localhost` matlab **wahi container**. Isliye `DB_URL=jdbc:postgresql://postgres:5432/...`: service
name hi hostname hai.

**Ek galti jo pehli try mein hui:** `${GRAFANA_ADMIN_PASSWORD:?...}` likha tha. Compose `:?` ko profile off hone par bhi
check karta hai, toh normal DB-only `up` fail ho gaya. Fix: `:-` aur Grafana ka entrypoint khud mana kare agar password
khaali hai (warna Grafana chupchap `admin/admin` le leta).

---

## 3. Metrics aur cardinality

Spring Boot Actuator + Micrometer free mein deta hai: har route ka latency histogram, JVM memory, DB pool. Humne business
counters add kiye:

```java
metrics.counter("opspilot.logins", "result", "failure").increment();
```

Prometheus mein: `opspilot_logins_total{result="failure"} 1.0`.

**Tenant id label kyun nahi?** Har label value ek nayi time series hai. `result` ke 3 values = 3 series. `tenant_id` ke
1,000 values × 10 metrics × 3 = 30,000 series: Prometheus ki memory khatam. Aur metrics operators dekhte hain, unhe
business data nahi dikhna chahiye. Per-tenant numbers = reports (Milestone 13).

---

## 4. Management port: metrics public nahi

Prod mein `/actuator/**` port 8081 pe hai, jo internet pe expose hi nahi. Phir bhi `SecurityConfig` check karta hai ki
request sach mein management port pe aayi (defence in depth: agar koi galti se 8081 khol de, ya path 8080 pe aa jaye).

Test random ports pe dono servers start karta hai:
```
GET :management/actuator/prometheus → 200, contains opspilot_logins_total{result="failure"}
GET :api/actuator/prometheus        → 401
GET :api/readyz                     → 200   (load balancer ka health check)
```

Pehli try fail hui: `/actuator/health` API port pe 404 tha, kyunki management port alag hone par actuator wahan hota hi
nahi. Isliye Boot ke `/livez` `/readyz` aliases on kiye.

---

## 5. CI pipeline

`.github/workflows/ci.yml` (abhi GitHub pe nahi gaya, repo ka remote hi nahi hai):
- `permissions: contents: read`: CI token repo mein kuch likh nahi sakta.
- `concurrency ... cancel-in-progress`: naya push purane run ko cancel karta hai.
- Backend `./mvnw verify` real PostgreSQL ke saath (Testcontainers runner ka Docker use karta hai), frontend lint + build,
  phir image build. **Push/deploy nahi**: registry credentials aur AWS Milestone 16 mein, permission ke baad.

---

## Practice tasks

1. `docker history opspilot-backend:local` chalao. Kaunsi layer sabse badi hai? Ek controller mein comment badlo, rebuild
   karo, aur dekho kaunsi layers "CACHED" aayi.
2. Grafana mein ek panel banao: `rate(http_server_requests_seconds_count{uri="/api/v1/auth/login"}[5m])` by `status`.
3. Ek counter add karo `opspilot.work_orders.completed` aur test mein scrape karke check karo. Label mein kya **nahi**
   daaloge, aur kyun?
4. CI mein ek step add karo jo `docker run` karke `/livez` check kare (hint: Postgres service container chahiye).

## Interview questions

- Multi-stage Docker build kya hai aur image chhota kyun hota hai?
- Container mein JVM memory kaise set karte ho? `-Xmx` vs `MaxRAMPercentage`.
- Liveness aur readiness probe mein farak? Readiness DOWN ho toh kya hota hai, liveness DOWN ho toh?
- Metrics mein high-cardinality labels kyun khatarnak hain? Example do.
- Actuator endpoints ko secure kaise karoge? (separate port, network, auth; kya expose karna hai kya nahi)
- `X-Forwarded-For` blindly trust karna kyun galat hai?
- CI pipeline mein secrets kaise handle karte ho? Pull request from fork ko secrets milne chahiye?
