# SPTM Backend – 7 Günlük Uygulama Planı

**Süre:** 7 çalışma günü (Gün 1: 10 Ara, Gün 2: 18 Ara; sonraki günler takvim tarihine bağlı değil)
**Teknoloji (NFR-17):** Java 21, Spring Boot 3.5, PostgreSQL 16, Flyway, JPA, JWT, springdoc-openapi, Testcontainers, Docker
**Kural:** Önce **Must** gereksinimler (RAD Tablo 9). **Should** olanlar kalan zamana göre yapılır, **Could** olanlar en sona kalır.

## Mimari (NFR-12)

```
api/            REST controller + DTO          (boundary – frontend ekranlarına karşılık gelir)
application/    servisler = analiz modelindeki control nesneleri
                CreateTaskControl→TaskService, ProcessInboxControl→InboxService,
                CalendarSyncControl→CalendarSyncService, WeeklyReviewControl→WeeklyReviewService,
                ReminderControl→ReminderScheduler, ReportControl→ReportService
domain/         entity + enum + iş kuralları  (RAD Figure 4)
persistence/    Spring Data repository'ler (her sorgu user_id ile filtreli – NFR-27)
integration/    CalendarProviderAdapter arayüzü + Google/Outlook/ICS adapter'ları, NotificationService
```

Senkronizasyon tasarımı (FR-50/51, NFR-7, NFR-10):
- ID'ler UUID'dir. Offline istemci ID'yi kendisi üretir, sunucu aynı ID ile gelen kaydı upsert eder. Böylece tekrar gönderilen kayıt çift oluşturmaz.
- Senkronize edilen tablolarda `sync_seq` (trigger ile artan sayaç) ve `deleted_at` (tombstone) var. İstemci `GET /sync?since=N` ile yalnızca değişiklikleri çeker.
- `version` sütunu (optimistic lock) iki cihazdan çakışan düzenlemeyi yakalar.

---

## Gün 1 – Perşembe 10 Ara: Altyapı + şema + domain ✅

- [x] Maven projesi, katmanlı paket yapısı
- [x] Flyway `V1__init_schema.sql`: domain modelin tamamı ve iş kuralları DB kısıtı olarak (FR-13, FR-24, FR-44, FR-45, NFR-7…)
- [x] 15 JPA entity, domain metotları (mission versiyonlama, quadrant override, status, inbox işleme, timer)
- [x] 15 repository, global hata yönetimi (`ApiError` + `fieldErrors`), CORS, OpenAPI, `/api/v1/ping`
- [x] Dockerfile + docker-compose, unit test + Testcontainers entegrasyon testi
- [ ] **Ekip:** `mvn verify` çalıştırıp derlemeyi doğrulayın, frontend kodunu repoya push'layın

## Gün 2 – Kimlik doğrulama, kullanıcı, tercihler (FR-1–4, NFR-25–27) ✅ (18 Ara)

- [x] Spring Security + JWT (HS256, access 15 dk), refresh token rotasyonu + tekrar kullanımda oturum ailesini iptal (`V2`)
- [x] `POST /auth/register|login|refresh|logout`, bcrypt, FR-3 tek tip hata mesajı (zamanlama farkı da yok)
- [x] `GET/PUT /me`, `POST /me/password`, `POST /me/logout-all`, `DELETE /me` (KVKK/GDPR: tek SQL + cascade)
- [x] `GET/PUT /me/preferences`
- [x] `CurrentUser`: kullanıcı kimliği yalnızca token'dan alınır
- [x] AES-256-GCM JPA converter: tüm kişisel metin alanları (NFR-26)
- [x] Testler: 6 şifreleme birim testi + 13 HTTP entegrasyon testi + şifreli saklama testi
- [ ] **Ekip:** `mvn verify` ile doğrulama

## Gün 3 – Mission + Sub-mission + Context (FR-5–11, FR-28, FR-43) ✅ (18 Ara)

- [x] Ortam: JDK 21 + Maven 3.10.3 kuruldu, Gün 1–2 kodu `mvn verify` ile doğrulandı (değişiklik gerekmedi)
- [x] `GET/PUT /mission`: ilk kayıt 201, sonrakiler 200; rehberli soru cevapları (values/roles/vision, FR-5)
- [x] `GET /mission/versions` (FR-8): tüm metinler `validFrom/validUntil` aralığıyla, güncel metin sonda
- [x] `GET/POST/PUT/DELETE /sub-missions`: ağaç yanıtı, döngü kontrolü (`SubMission.moveUnder`, 422), FR-11: aktif Task **veya alt Sub-mission** varken silme → 422, tombstone
- [x] `GET/POST/PUT/DELETE /contexts`: `@` normalizasyonu, büyük/küçük harf duyarsız tekillik (409), silinince `task_contexts` bağları kaldırılır
- [x] `GET /mission/progress` (FR-43): tek SQL ile Sub-mission başına sayım, ağaçta yukarı toplanır
- [x] POST'ta istemci UUID'si ile idempotent upsert (NFR-7), sahiplik 404 (NFR-27)
- [x] Testler: 4 domain birim testi + 24 HTTP entegrasyon testi (toplam 59 test geçiyor, satır kapsamı %85.2)
- Not: yeni migration gerekmedi (V1 şeması yeterli).

## Gün 4 – Task yönetimi + önceliklendirme (FR-12–28, FR-32) ✅ (18 Ara)

- [x] `POST/GET/PUT/PATCH/DELETE /tasks`, `archive|unarchive` (arşiv ve silme alt task'lara da uygulanır)
- [x] Hiyerarşi: sınırsız derinlik, `Task.moveUnder` ile döngü → 422; `includeSubtasks`, `parentId` filtresi
- [x] JPA Specification ile filtreler (`TaskSpecifications`), `sort=dueAt|quadrant|createdAt`
- [x] `GET /tasks/matrix`, `PATCH /tasks/{id}/quadrant`, `QuadrantSuggestionPolicy` (48 saat - effort kuralı), `POST /tasks/suggest-quadrant`
- [x] Checklist ekle/düzenle/taşı/sil; reminder (mutlak/göreli, due date ile kayar)
- [x] `GET /next-actions` Context'e göre gruplu
- [x] İstemci `version` gönderirse eski sürüm → 409 (iki cihaz çakışması)
- [x] `Clock` bean'i, `default_batch_fetch_size: 50` (liste yanıtlarında N+1 önlemi)
- [x] Testler: 6 domain + 27 HTTP entegrasyon testi (toplam 92 test, satır kapsamı %91.7)
- Açık konular: önerilen aciliyet task kaydedilirken hesaplanır, zaman geçtikçe kendiliğinden güncellenmez (Gün 6 scheduler'ı yenileyebilir). Status değişimi → Achievement Gün 5'te.

Plan:

- `POST/GET/PUT/PATCH/DELETE /tasks`, `POST /tasks/{id}/archive|unarchive`
- Hiyerarşi (≥3 seviye, döngü yasak), FR-20: `?includeSubtasks=true`
- Filtre + sıralama (JPA Specification): mission/sub-mission, context, tarih aralığı, status, `sort=dueAt|quadrant|createdAt`
- `GET /tasks/matrix` (4 quadrant'a gruplanmış), `PATCH /tasks/{id}/quadrant` (FR-26/27)
- `QuadrantSuggestionPolicy`: due date + effort ile aciliyet önerisi (FR-25), `POST /tasks/suggest-quadrant`
- Checklist: `POST/PATCH/DELETE /tasks/{id}/checklist[/itemId]` (FR-17)
- Reminder'lar: göreli/mutlak (FR-47)
- `GET /next-actions` context'e göre gruplanmış (FR-32)

## Gün 5 – GTD + ilerleme + Dashboard (FR-29–35, FR-42–46)

- `POST /inbox`, `GET /inbox`, `POST /inbox/{id}/process` {TASK | SOMEDAY | TRASH} (FR-29–31)
- Status değişimi → Achievement kaydı (FR-45), `GET /achievements`
- Timer: `POST /tasks/{id}/timer/start|stop`, `POST /tasks/{id}/time-entries` (FR-44)
- `GET /reports?period=DAY|WEEK|MONTH&date=` (tamamlanan, sub-mission/context başına süre, trend; tek SQL ile < 3 sn, NFR-11)
- Weekly Review: `POST /weekly-reviews` (başlat/devam et), `PATCH .../{id}` (adım + notlar), `POST .../{id}/complete`, `GET /weekly-reviews/current/agenda` (gecikmiş / 7 gün / ertelenmiş task'lar)
- `GET /dashboard`: mission, bugünün next action'ları, bugünün appointment'ları, inbox sayısı (tek çağrı)

## Gün 6 – Hatırlatıcı + takvim + senkronizasyon (FR-36–41, FR-47–52)

- `ReminderScheduler` (@Scheduled, 30 sn): vadesi gelen reminder'lar → NotificationService (önce in-app, `GET /notifications`), haftalık review hatırlatması (FR-33, FR-48/49)
- `CalendarProviderAdapter` arayüzü + **Google Calendar** adapter (OAuth, incremental sync token), diğerleri için ICS içe/dışa aktarma (NFR-21). Outlook adapter'ı zaman kalırsa yapılır.
- `POST /calendar/accounts`, `POST /calendar/accounts/{id}/sync`, çakışma: `GET /appointments/conflicts`, `POST /appointments/{id}/resolve` {LOCAL|REMOTE} (FR-39)
- `POST /appointments/{id}/follow-up-task` (FR-40), `GET /appointments?from&to`
- Cihaz senkronizasyonu: `GET /sync?since=N` (değişiklikler + tombstone'lar), `POST /sync` (toplu upsert, idempotent)
- `GET /export?format=json|csv` (FR-52)

## Gün 7 – Test, entegrasyon, teslim

- Frontend ile uçtan uca entegrasyon: RAD'daki 5 senaryo (setUpMissionAndFirstTask, captureAndProcessIdea, syncMeetingAndFollowUp, sundayWeeklyReview, offlineUpdate)
- JaCoCo ile kapsam ≥ %70 (NFR-14): eksik servis testleri
- OpenAPI dokümanını dışa aktarma (`/v3/api-docs` → `docs/openapi.json`)
- Docker image, README, demo verisi (seed)
- Hata payı: Gün 4–6'dan kalanlar

---

## Riskler ve önlemler

| Risk | Önlem |
|---|---|
| Google OAuth onayı / test kullanıcısı gecikmesi | Gün 2'de Google Cloud projesini ve test kullanıcısını oluşturun; olmazsa ICS + sahte adapter ile demo yapın |
| Frontend'in beklediği JSON alanları farklı | Frontend push'lanınca Gün 2'de DTO isimlerini eşleştirin; OpenAPI'den TypeScript tipi üretilebilir |
| Apple Calendar sunucu API'si yok (EventKit cihaz tarafında) | Apple → istemci tarafında EventKit; backend CalDAV/ICS ile sınırlı (RAD NFR-19 ile uyumlu) |
| Zaman yetmezse | Could'lar (FR-14, 27, 35, 38, 49, 52) Release 2'ye kalır (RAD Tablo 8) |
