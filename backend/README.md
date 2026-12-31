# SPTM Backend

Spring Boot 3.5 / Java 21 / PostgreSQL 16. Plan: [`../BACKEND_PLAN.md`](../BACKEND_PLAN.md)

## Çalıştırma

İlk kurulumda anahtarlar için repo kökünde `.env` oluşturun. Bu dosya git'e girmez, herkes kendi anahtarını üretir:
```bash
cp .env.example .env
openssl rand -base64 32            # iki kez çalıştırıp çıktıları .env içindeki iki anahtara yazın
```

```bash
# 1) Veritabanı
docker compose up -d db            # repo kök dizininde

# 2) Backend (Maven + JDK 21 gerekli)
cd backend
mvn spring-boot:run                # http://localhost:8080

# veya her şeyi Docker ile
docker compose up --build
```

5432 ya da 8080 doluysa `.env` içinde `DB_PORT` / `BACKEND_PORT` değiştirilir (`mvn spring-boot:run` için `DB_URL` de).

**Demo verisi:** `.env` içine `SPRING_PROFILES_ACTIVE=demo` ve kendi seçeceğiniz `SPTM_DEMO_PASSWORD` yazılırsa ilk açılışta `demo@sptm.example` hesabı örnek Mission, Task, Inbox, randevu ve süre kayıtlarıyla oluşur. Herkese açık sunucuda kullanmayın.

**OpenAPI:** [`../docs/openapi.json`](../docs/openapi.json). Uç nokta değişince çalışan sunucudan yenileyin: `curl localhost:8080/v3/api-docs`. TypeScript tipi üretmek için: `npx openapi-typescript docs/openapi.json -o api.d.ts`.

Kontrol:
- `GET http://localhost:8080/api/v1/ping`
- Swagger UI: http://localhost:8080/swagger-ui.html
- Sağlık: http://localhost:8080/actuator/health

Testler (entegrasyon testleri için Docker açık olmalı):
```bash
mvn verify            # kapsam raporu: target/site/jacoco/index.html
```

## Ortam değişkenleri

| Değişken | Varsayılan |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/sptm` |
| `DB_USER` / `DB_PASSWORD` | `sptm` / `sptm` |
| `SPTM_JWT_SECRET` | **yok, zorunlu** (≥ 32 bayt) |
| `SPTM_CRYPTO_KEY` | **yok, zorunlu** (32 baytın base64 hali; değişirse eski veri okunamaz) |
| `SPTM_ACCESS_TTL` / `SPTM_REFRESH_TTL` | `15m` / `30d` |
| `CORS_ORIGINS` | `http://localhost:5173,http://localhost:3000,...` |
| `PORT` | `8080` |
| `SPTM_GOOGLE_CLIENT_ID` / `_SECRET` | boş: Google Calendar bağlanamaz |
| `SPTM_OUTLOOK_CLIENT_ID` / `_SECRET` | boş: Outlook bağlanamaz |
| `SPTM_JOBS_ENABLED` | `true`; `false`: zamanlanmış işler bu sunucuda çalışmaz |
| `SPTM_DEMO_PASSWORD` | yalnızca `demo` profilinde, zorunlu |

## API (frontend için)

Tüm hatalar aynı biçimde döner:
```json
{ "status": 400, "code": "VALIDATION_FAILED", "message": "...", "path": "/api/v1/...",
  "fieldErrors": { "email": "must be a well-formed email address" } }
```
`code` değerleri: `VALIDATION_FAILED, NOT_FOUND, BUSINESS_RULE, CONFLICT, INVALID_CREDENTIALS, UNAUTHENTICATED, FORBIDDEN, TOO_MANY_REQUESTS (429), SERVICE_UNAVAILABLE (503), INTERNAL`.
Mesajlar İngilizce; arayüzde Türkçe/İngilizce metni `code` ve `fieldErrors` anahtarlarına göre gösterin (NFR-4).

### Kimlik doğrulama (Gün 2)

| Metot | Yol | Gövde | Yanıt |
|---|---|---|---|
| POST | `/api/v1/auth/register` | `{name, email, password, acceptPrivacyPolicy, timeZone?, language?, deviceName?}` | 201 `AuthResponse` |
| POST | `/api/v1/auth/login` | `{email, password, deviceName?}` | 200 `AuthResponse` / 401 |
| POST | `/api/v1/auth/refresh` | `{refreshToken}` | 200 `AuthResponse` (yeni çift) / 401 |
| POST | `/api/v1/auth/logout` | `{refreshToken}` | 204 |
| GET | `/api/v1/me` | – | `{id, name, email, timeZone, createdAt, hasMissionStatement}` |
| PUT | `/api/v1/me` | `{name, timeZone}` | `Me` |
| POST | `/api/v1/me/password` | `{currentPassword, newPassword}` | 204 (diğer cihazların oturumu kapanır) |
| POST | `/api/v1/me/logout-all` | – | 204 |
| DELETE | `/api/v1/me` | `{password}` | 204 (hesap ve tüm veri silinir) |
| GET/PUT | `/api/v1/me/preferences` | `{language: en|tr, theme: LIGHT|DARK|SYSTEM, defaultView: LIST|MATRIX, weeklyReviewDay: MONDAY..SUNDAY, weeklyReviewTime: "HH:mm", notificationsEnabled}` | aynı yapı |

Parola kuralı: 8–72 karakter, en az bir rakam ve bir sembol. Aynı e-posta + IP için 15 dakikada 5 hatalı girişten sonra **429** döner.

`AuthResponse`: `{tokenType: "Bearer", accessToken, accessTokenExpiresAt, refreshToken, refreshTokenExpiresAt, user: Me}`

İstemci akışı:
1. Login/register sonrası `accessToken` bellekte, `refreshToken` güvenli depoda (masaüstü/mobil secure storage) tutulur.
2. Her istekte `Authorization: Bearer <accessToken>`.
3. 401 + `UNAUTHENTICATED` gelirse bir kez `/auth/refresh` çağrılır, istek tekrarlanır. Refresh de 401 dönerse login ekranına gidilir.
4. Refresh token tek kullanımlıktır: her yenilemede gelen **yeni** refresh token saklanmalıdır.
5. `user.hasMissionStatement == false` ise Dashboard yerine rehberli Mission Editor açılır (FR-5).

### Mission, Sub-mission, Context (Gün 3)

Genel kurallar:
- `null` alanlar yanıtta **hiç yer almaz** (`parentId` yoksa üst seviyededir).
- `POST` gövdesinde istemcinin ürettiği `id` (UUID) gönderilebilir (offline, NFR-7). Aynı `id` tekrar gelirse kayıt güncellenir ve **200** döner; ilk oluşturmada **201** döner. Silinmiş bir kaydın `id`'si tekrar gelirse **409** döner.
- Başka kullanıcının kaydı her zaman **404** döner (NFR-27).

| Metot | Yol | Gövde | Yanıt |
|---|---|---|---|
| GET | `/api/v1/mission` | – | `Mission` / 404 (henüz tanımlanmadı) |
| PUT | `/api/v1/mission` | `{text, valuesAnswer?, rolesAnswer?, visionAnswer?}` | ilk kayıtta 201, sonrakilerde 200 `Mission`. Metin değiştiyse eski metin geçmişe eklenir (FR-7) |
| GET | `/api/v1/mission/versions` | – | `[{versionNo, text, validFrom, validUntil?, current}]`, eskiden yeniye; son eleman güncel metindir (FR-8) |
| POST | `/api/v1/mission/versions/{versionNo}/restore` | – | `Mission`; eski metin yeni sürüm olarak geri gelir (FR-8) |
| GET | `/api/v1/mission/progress` | – | `{totalTasks, completedTasks, percent, subMissions: [SubMissionProgress]}` (FR-43) |
| GET | `/api/v1/sub-missions` | – | ağaç: `[{id, parentId?, title, description?, status, position, version, children: [...]}]` (FR-9) |
| GET | `/api/v1/sub-missions/{id}` | – | `SubMission` |
| POST | `/api/v1/sub-missions` | `{id?, parentId?, title, description?, status?, position?}` | 201 / 200 `SubMission`; Mission yoksa 422 |
| PUT | `/api/v1/sub-missions/{id}` | aynı (`id` yok sayılır) | `SubMission`; döngü → 422 |
| DELETE | `/api/v1/sub-missions/{id}` | – | 204; aktif Task veya alt Sub-mission varsa 422 (FR-11) |
| GET | `/api/v1/contexts` | – | `[{id, name, version, createdAt, updatedAt}]`, ada göre sıralı |
| GET | `/api/v1/contexts/{id}` | – | `Context` |
| POST | `/api/v1/contexts` | `{id?, name}` | 201 / 200; aynı ad (büyük/küçük harf fark etmez) → 409 + `fieldErrors.name` |
| PUT | `/api/v1/contexts/{id}` | `{name}` | `Context`; aynı ad → 409 |
| DELETE | `/api/v1/contexts/{id}` | – | 204; Context Task'lardan kaldırılır, Task'lar silinmez |

- `Mission`: `{id, text, valuesAnswer?, rolesAnswer?, visionAnswer?, currentVersionNo, version, createdAt, updatedAt}`
- `SubMission`: `{id, parentId?, title, description?, status, position, version, createdAt, updatedAt}`. `status`: `NOT_STARTED|IN_PROGRESS|COMPLETED|DEFERRED`. PUT'ta `status` veya `position` gönderilmezse eski değer kalır. `parentId` gönderilmezse Sub-mission üst seviyeye taşınır. Yeni kayıtta `position` gönderilmezse kardeşlerin sonuna eklenir.
- `SubMissionProgress`: `{id, parentId?, title, status, totalTasks, completedTasks, percent, children}`. Sayılara alt Sub-mission'ların Task'ları da dahildir. Arşivlenmiş ve silinmiş Task sayılmaz. `percent` aşağı yuvarlanır; hiç Task yoksa 0'dır.
- Context adı her zaman `@` ile başlar (`"home"` → `"@home"`). `@` dahil en fazla 50 karakter olabilir.

### Task yönetimi ve önceliklendirme (Gün 4)

| Metot | Yol | Gövde / parametreler | Yanıt |
|---|---|---|---|
| GET | `/api/v1/tasks` | Sorgu parametreleri aşağıda | `[Task]` |
| GET | `/api/v1/tasks/{id}` | – | `Task` |
| POST | `/api/v1/tasks` | `TaskRequest` | 201 / 200 (aynı `id` tekrar gelirse); Mission yoksa 422 (FR-13) |
| PUT | `/api/v1/tasks/{id}` | `TaskRequest` | `Task`. Gönderilmeyen isteğe bağlı alanlar temizlenir; `status`, `quadrant`, `nextAction` gönderilmezse eski değer kalır |
| PATCH | `/api/v1/tasks/{id}` | `TaskRequest` alanlarının herhangi bir alt kümesi (`id` ve `quadrant` hariç) | `Task`. Yalnızca gönderilen alanlar değişir; bir alanı temizlemek için PUT kullanın |
| DELETE | `/api/v1/tasks/{id}` | `?cascade=true\|false` (varsayılan `true`) | 204 (tombstone). `false`: alt task'lar kalır, bir üst seviyeye taşınır (FR-20) |
| POST | `/api/v1/tasks/{id}/archive` | `?cascade=true\|false` (varsayılan `true`) | `Task`. `false`: alt task'lar aktif kalır, bir üst seviyeye taşınır (FR-18, FR-20) |
| POST | `/api/v1/tasks/{id}/unarchive` | – | `Task`; üst task arşivdeyse 422 |
| GET | `/api/v1/tasks/matrix?subMissionId=&contextId=` | – | `{quadrants: {Q1_URGENT_IMPORTANT: [Task], Q2_…, Q3_…, Q4_…}}`: açık (tamamlanmamış, arşivlenmemiş) task'lar ve alt task'lar (FR-24) |
| PATCH | `/api/v1/tasks/{id}/quadrant` | `{quadrant}` | `Task`; kullanıcının seçimi, bundan sonra öneri uygulanmaz (FR-26/27) |
| POST | `/api/v1/tasks/suggest-quadrant` | `{dueAt?, estimatedEffortMinutes?, subMissionId?, important?}` | `{quadrant, important, urgent, reason: NO_DUE_DATE\|OVERDUE\|DUE_SOON\|NOT_DUE_SOON}` (FR-25); hiçbir şey kaydedilmez |
| POST | `/api/v1/tasks/{id}/checklist` | `{text}` | 201 `ChecklistItem` (sona eklenir) (FR-17) |
| PATCH | `/api/v1/tasks/{id}/checklist/{itemId}` | `{text?, done?, position?}` | `[ChecklistItem]`: tüm liste (taşıma diğerlerinin sırasını değiştirir) |
| DELETE | `/api/v1/tasks/{id}/checklist/{itemId}` | – | 204 |
| POST | `/api/v1/tasks/{id}/reminders` | `{id?, remindAt}` **ya da** `{id?, minutesBeforeDue}` | 201 `Reminder` (FR-47). Geçmiş zaman → 400. Due date olmadan göreli reminder → 422 |
| DELETE | `/api/v1/tasks/{id}/reminders/{reminderId}` | – | 204 |
| GET | `/api/v1/next-actions?contextId=` | – | `[{context?: {id, name}, tasks: [Task]}]`: Context adına göre sıralı, Context'i olmayanlar en sonda (FR-32) |

`TaskRequest`: `{id?, title, description?, subMissionId?, parentId?, dueAt?, location?, estimatedEffortMinutes?, quadrant?, status?, nextAction?, contextIds?, checklist?: [{id?, text, done}], version?}`
- `quadrant` gönderilirse kullanıcının seçimi sayılır (`quadrantOverridden: true`). Gönderilmezse Quadrant önerilir (FR-25, SDD): due date 2 gün içindeyse ya da geçmişse **acil**; bir Sub-mission'a bağlıysa ya da effort ≥ 45 dk ise **önemli**. Önerilen aciliyet zaman geçtikçe sunucuda güncellenir; kullanıcının seçimi değişmez.
- `version` (isteğe bağlı): istemcinin düzenlediği sürüm. Sunucudaki sürüm daha yeniyse **409** döner ve başka cihazdaki değişiklik ezilmez.
- `dueAt` değişince göreli reminder'lar da kayar. `dueAt` temizlenirse göreli reminder'lar silinir.

`Task`: `{id, subMissionId?, parentId?, title, description?, dueAt?, location?, estimatedEffortMinutes?, quadrant, important, urgent, quadrantOverridden, status, nextAction, archived, archivedAt?, completedAt?, contexts: [{id, name}], checklist: [{id, text, done, position}], reminders: [{id, kind: ABSOLUTE|RELATIVE, minutesBeforeDue?, remindAt, delivered}], subtaskCount, completedSubtaskCount, progressPercent?, followUpOfId?, version, createdAt, updatedAt}`

`GET /tasks` sorgu parametreleri (hepsi isteğe bağlı, AND ile birleşir):

| Parametre | Anlamı |
|---|---|
| `subMissionId` / `noSubMission=true` | Bir Sub-mission'ın task'ları / yalnızca Mission'a bağlı olanlar |
| `contextId` | Bu Context ile etiketlenmiş task'lar |
| `parentId` | Bir task'ın doğrudan alt task'ları |
| `includeSubtasks=true` | Alt task'ları da listeler. Varsayılan: yalnızca üst seviye |
| `status=IN_PROGRESS,COMPLETED` | Bir veya daha fazla durum |
| `quadrant=Q1_URGENT_IMPORTANT,…` | Bir veya daha fazla Quadrant |
| `dueFrom` / `dueTo` | ISO zaman (`2026-12-20T00:00:00Z`); `dueFrom` dahil, `dueTo` hariç |
| `archived=true` | Arşiv (varsayılan: aktif task'lar) |
| `nextAction=true\|false` | Next Action işaretine göre |
| `sort=dueAt\|quadrant\|createdAt`, `direction=asc\|desc` | Varsayılan `dueAt asc`: due date'i olmayanlar sonda |

Başlık ve açıklama şifreli saklandığı için (NFR-26) sunucu tarafında metin araması yapılamaz. Arama istemcide yapılmalı.

### Inbox, Weekly Review, süre, rapor, Dashboard (Gün 5)

| Metot | Yol | Gövde / parametreler | Yanıt |
|---|---|---|---|
| GET | `/api/v1/dashboard` | – | `{mission?, progress, nextActions, todaysAppointments, inboxCount, unreadNotifications, calendarConflicts, runningTimer?, weeklyReviewOpen}`; ana ekran için tek çağrı |
| GET | `/api/v1/inbox` | – | işlenmemiş `[InboxItem]`, eskiden yeniye |
| POST | `/api/v1/inbox` | `{id?, content, source?: TEXT\|VOICE, capturedAt?}` | 201 / 200 `InboxItem` (FR-29) |
| POST | `/api/v1/inbox/{id}/process` | `{outcome: TASK\|SOMEDAY\|TRASH, task?: TaskRequest}` | `{item, task?, remaining}` (FR-31). `task` yoksa başlık öğenin metni olur; `SOMEDAY` ertelenmiş Task oluşturur. İkinci kez işleme → 409 |
| DELETE | `/api/v1/inbox/{id}` | – | 204 |
| POST | `/api/v1/weekly-reviews` | – | 201 yeni / 200 yarım kalan review |
| GET | `/api/v1/weekly-reviews` | – | geçmiş |
| GET | `/api/v1/weekly-reviews/current/agenda` | – | `{review, mission?, subMissions, inbox, overdue, upcoming (7 gün), deferred, report}`; açık review yoksa 404 (FR-34) |
| PATCH | `/api/v1/weekly-reviews/{id}` | `{step?, notes?}` | `WeeklyReview` (yarıda bırakıp sürdürmek için) |
| POST | `/api/v1/weekly-reviews/{id}/complete` | `{notes?}` | `WeeklyReview` (FR-35) |
| POST | `/api/v1/weekly-reviews/postpone` | – | `{remindAt}`: hatırlatma 24 saat sonra tekrar gelir |
| GET | `/api/v1/timer` | – | çalışan `TimeEntry` / 204 |
| POST | `/api/v1/tasks/{id}/timer/start` · `/stop` | – | `TimeEntry`. Yeni timer çalışmakta olanı durdurur; Task tamamlanınca ya da arşivlenince timer durur (FR-44) |
| GET | `/api/v1/tasks/{id}/time-entries` | – | `{totalSeconds, entries: [TimeEntry]}` |
| POST | `/api/v1/tasks/{id}/time-entries` | `{id?, minutes (1–1440), startedAt?}` | 201 / 200 `TimeEntry` (elle giriş) |
| DELETE | `/api/v1/time-entries/{id}` | – | 204 |
| GET | `/api/v1/achievements?from=&to=` | ISO zaman, isteğe bağlı | `[{id, taskId?, subMissionId?, title, achievedAt, note?}]` (FR-45) |
| GET | `/api/v1/reports?period=DAY\|WEEK\|MONTH&date=2026-12-30` | `date` yoksa bugün | `{from, to, timeZone, completedCount, previousCompletedCount, completedTasks, trend: [{start, completed}], trackedMinutes, timeBySubMission, timeByContext}` (FR-46) |

- Rapor günleri kullanıcının saat dilimindedir; hafta pazartesi başlar.
- Birden çok Context'i olan Task'ın süresi her Context'te sayılır; `timeByContext` toplamı bu yüzden `trackedMinutes`'i aşabilir.

### Bildirimler (Gün 6)

| Metot | Yol | Yanıt |
|---|---|---|
| GET | `/api/v1/notifications?unreadOnly=` | `[{id, kind: TASK_REMINDER\|WEEKLY_REVIEW, taskId?, title, dueAt?, inAppOnly, createdAt, readAt?}]` |
| POST | `/api/v1/notifications/{id}/read` · `/api/v1/notifications/read-all` | `Notification` / 204 |
| GET | `/api/v1/sync/events` | Server-Sent Events: `connected`, `change` (→ `GET /sync` çağır), `notification` |

- Sunucu 30 saniyede bir vadesi gelen reminder'lara bakar. `inAppOnly: true` ise (bildirimler kapalı, FR-49) işletim sistemi bildirimi gösterilmez.
- Tarayıcının `EventSource` sınıfı `Authorization` başlığı gönderemez; akışı `fetch` ile okuyun. Akış 15 dakikada bir kapanır, istemci yeniden bağlanır. Kaçan olay kaybolmaz, listeden alınır.
- Uygulama kapalıyken bildirim (FCM/APNs) yoktur.

### Takvim (Gün 6)

| Metot | Yol | Gövde / parametreler | Yanıt |
|---|---|---|---|
| GET | `/api/v1/calendar/providers` | – | `[{provider: GOOGLE\|OUTLOOK\|APPLE, available, authorizationEndpoint?, clientId?, scopes}]` |
| POST | `/api/v1/calendar/accounts` | `{provider, authCode, codeVerifier, redirectUri}` | 201 `CalendarAccount` (OAuth 2.0 + PKCE, FR-36) |
| GET | `/api/v1/calendar/accounts` | – | `[{id, provider, accountEmail, syncEnabled, deadlineExportEnabled, lastSyncAt?, lastError?}]` |
| PATCH | `/api/v1/calendar/accounts/{id}` | `{syncEnabled?, deadlineExportEnabled?}` | due date'leri takvime yazma varsayılan olarak kapalıdır (FR-38) |
| DELETE | `/api/v1/calendar/accounts/{id}` | – | 204; içe aktarılan randevular SPTM'den kalkar, dış takvime dokunulmaz |
| POST | `/api/v1/calendar/accounts/{id}/sync` | – | `{created, updated, removed, conflicts, pushed, deadlines}`; ayrıca 5 dakikada bir kendiliğinden |
| GET | `/api/v1/appointments?from=&to=` | zorunlu, en fazla 400 gün | `[Appointment]` |
| POST / GET / PUT / DELETE | `/api/v1/appointments[/{id}]` | `{id?, title, description?, location?, startAt, endAt, allDay?, calendarAccountId?, version?}` | `Appointment` |
| GET | `/api/v1/appointments/conflicts` | – | `[{local, remote}]` (FR-39) |
| POST | `/api/v1/appointments/{id}/resolve` | `{keep: LOCAL\|REMOTE}` | `Appointment`; silinmiş uzak sürüm seçilirse 204 |
| POST | `/api/v1/appointments/{id}/follow-up-task` | `{title?, dueAt?, …}` | 201 `Task` (`followUpOfId` ile bağlı, FR-40) |
| POST | `/api/v1/import/ics` | `Content-Type: text/calendar`, dosyanın kendisi | `{created, updated, skipped, recurring}`; aynı dosya tekrar yüklenince çift oluşmaz (NFR-21) |

Google/Outlook için ekip bir OAuth istemcisi açmalı (Google Cloud Console / Microsoft Entra), istemcinin `redirectUri` adresini kaydetmeli ve değerleri `.env`'e yazmalıdır. Apple için sunucu bağlantısı yoktur; `.ics` kullanılır. Tekrarlayan `.ics` etkinliklerinin yalnızca ilki alınır (`recurring` sayısı).

### Cihaz senkronizasyonu ve dışa aktarma (Gün 6)

| Metot | Yol | Gövde / parametreler | Yanıt |
|---|---|---|---|
| GET | `/api/v1/sync?since=0&limit=` | son `cursor` | `{cursor, hasMore, changes: [{type, id, seq, deleted, data?}]}` |
| POST | `/api/v1/sync` | `{changes: [{type, id, op: UPSERT\|DELETE, baseVersion?, data?, base?}]}` | `{results: [{id, status: APPLIED\|MERGED\|CONFLICT\|REJECTED, version?, conflictingFields?, server?, serverDeleted?, fieldErrors?, …}]}` |
| GET | `/api/v1/export?format=json\|csv\|ics` | – | dosya (`csv`: ZIP) (FR-52) |

Çevrimdışı istemci için akış:
1. Kullanıcının değişikliği yerel veritabanına ve sıraya (outbox) yazılır. Yeni kaydın UUID'sini istemci üretir.
2. Bağlantı gelince sıra `POST /sync` ile gönderilir. `data` yalnızca değişen alanları, `base` bunların eski değerlerini içerir.
3. Yanıt gelmezse aynı istek aynen tekrarlanır; çift kayıt oluşmaz (NFR-7).
4. `MERGED`: başka cihaz farklı alanları değiştirmişti, ikisi birleşti. `CONFLICT`: aynı alan değişmiş; kullanıcı seçer, sonuç `server.version` ile yeniden gönderilir.
5. Ardından `GET /sync?since=<cursor>` çağrılır; `cursor` ancak değişiklikler kaydedildikten sonra saklanır.

## Güvenlik

- Şifreler bcrypt ile tuzlanmış hash olarak saklanır (NFR-26).
- Mission, Sub-mission, Task, checklist, Inbox, Weekly Review notları, Achievement, Appointment metinleri ve OAuth token'ları veritabanında **AES-256-GCM ile şifreli** durur (`enc:v1:...`). Context adları (`@home`) kullanıcı başına tekillik kontrolü için açık metindir.
- Her sorgu token'daki kullanıcı kimliğiyle filtrelenir; istek gövdesindeki kimliklere sahiplik için güvenilmez (NFR-27). `ADMIN` rolü API'deki içerik uç noktalarına erişemez.
- HTTPS (NFR-20) ters vekil sunucuda (nginx/Caddy) sonlandırılır; uygulama `X-Forwarded-*` başlıklarına güvenir.

## Paketler ↔ analiz modeli (RAD Tablo 6)

| Paket | İçerik | Analiz nesnesi |
|---|---|---|
| `api` | REST controller'lar, DTO'lar | Boundary (frontend ekranlarının karşılığı) |
| `application` | Servisler | Control nesneleri (CreateTaskControl …) |
| `domain.model`, `domain.enums` | Entity'ler, Quadrant, TaskStatus | Entity nesneleri (Figure 4) |
| `persistence` | Repository'ler | – |
| `integration` | Takvim adapter'ları, bildirim | CalendarServiceAdapter, NotificationService |
| `security` | JWT, `CurrentUser`, 401/403 yanıtları | – |
| `common.crypto` | AES-256-GCM, JPA converter | – |

## Veritabanı kuralları (V1 şeması)

| Kural | Gereksinim | Nasıl |
|---|---|---|
| Her Task bir Mission'a bağlı | FR-13 | `tasks.mission_id NOT NULL` |
| Her Task tam olarak bir Quadrant'ta | FR-24 | `quadrant` = important/urgent'ten üretilen sütun |
| Kullanıcı başına bir Mission Statement | Domain kısıtı | `UNIQUE(user_id)` |
| Completed ⇔ tamamlanma zamanı | FR-42/45 | CHECK |
| Aynı anda tek çalışan timer | FR-44 | kısmi unique index |
| Senkronda çift Appointment yok | NFR-7 | `UNIQUE(calendar_account_id, external_id)` |
| Achievement → tek Task *ya da* tek Sub-mission | FR-45 | CHECK |
| Tek açık Weekly Review (devam edilebilir) | UC-12 | kısmi unique index |
| Değişiklik imleci | FR-51 | `sync_seq` + trigger; aynı kullanıcının yazmaları commit sırasına girer (V3) |

Şema değişikliği yapmak için mevcut dosyaları (V1–V3) düzenlemeyin, `V4__...sql` gibi yeni bir migration ekleyin.
