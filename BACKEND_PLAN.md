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
- Gün 6'da tamamlandı: önerilen aciliyet zamanla güncellenir (`UrgencyRefresher`). Quadrant kuralı ve arşiv/silme davranışı sonradan SDD'ye göre değişti (Gün 6).

Plan:

- `POST/GET/PUT/PATCH/DELETE /tasks`, `POST /tasks/{id}/archive|unarchive`
- Hiyerarşi (≥3 seviye, döngü yasak), FR-20: `?includeSubtasks=true`
- Filtre + sıralama (JPA Specification): mission/sub-mission, context, tarih aralığı, status, `sort=dueAt|quadrant|createdAt`
- `GET /tasks/matrix` (4 quadrant'a gruplanmış), `PATCH /tasks/{id}/quadrant` (FR-26/27)
- `QuadrantSuggestionPolicy`: due date + effort ile aciliyet önerisi (FR-25), `POST /tasks/suggest-quadrant`
- Checklist: `POST/PATCH/DELETE /tasks/{id}/checklist[/itemId]` (FR-17)
- Reminder'lar: göreli/mutlak (FR-47)
- `GET /next-actions` context'e göre gruplanmış (FR-32)

## Gün 5 – GTD + ilerleme + Dashboard (FR-29–35, FR-42–46) ✅

- [x] Inbox: hızlı kayıt, işleme {TASK | SOMEDAY | TRASH}, sayaç
- [x] Tamamlanan Task ve Sub-mission → Achievement (domain event), `GET /achievements`
- [x] Timer (aynı anda tek) ve elle süre girişi, raporlar (DAY/WEEK/MONTH, kullanıcının saat dilimi)
- [x] Weekly Review: başlat/sürdür, gündem, adım + not, tamamla
- [x] `GET /dashboard` tek çağrı

## Gün 6 – Hatırlatıcı + takvim + senkronizasyon (FR-36–41, FR-47–52) ✅

- [x] Reminder ve haftalık review hatırlatması (30 sn), `GET /notifications`, canlı akış (SSE)
- [x] Google Calendar ve Outlook adapter'ları (OAuth + PKCE, artımlı senkron, çakışma, due date aktarımı), ICS içe/dışa aktarma
- [x] Cihaz senkronizasyonu: `GET/POST /sync`, alan bazında birleştirme, commit sıralı imleç (`V3`)
- [x] `GET /export?format=json|csv|ics`
- [x] SDD ile kod arasındaki davranış farkları SDD'ye göre kapatıldı: FR-20 `cascade`, FR-43, quadrant kuralı, `LoginThrottle`, parola kuralı, `restoreVersion`
- [ ] **Ekip:** Google Cloud / Microsoft Entra OAuth istemcisi açıp gerçek hesapla deneme (testler yerel sahte sunucuyla yapıldı)

## Gün 7 – Test, entegrasyon, teslim

- [x] RAD'daki 5 senaryo API üzerinden: `RadScenarioIntegrationTest`
- [x] 156 test geçiyor, satır kapsamı %94.5 (NFR-14 hedefi %70)
- [x] `docs/openapi.json` (85 işlem), demo verisi (`demo` profili)
- [x] Docker imajı PostgreSQL ile çalıştırılıp gerçek HTTP ile denendi: canlı bildirim, veritabanı kesintisi (503), düzgün kapanma
- [ ] **Ekip:** frontend kodunu repoya push'layıp API'ye bağlama (kaynak kodu bu depoda yok)

---

## Riskler ve önlemler

| Risk | Önlem |
|---|---|
| Google OAuth onayı / test kullanıcısı gecikmesi | Gün 2'de Google Cloud projesini ve test kullanıcısını oluşturun; olmazsa ICS + sahte adapter ile demo yapın |
| Frontend'in beklediği JSON alanları farklı | Frontend push'lanınca Gün 2'de DTO isimlerini eşleştirin; OpenAPI'den TypeScript tipi üretilebilir |
| Apple Calendar sunucu API'si yok (EventKit cihaz tarafında) | Apple → istemci tarafında EventKit; backend CalDAV/ICS ile sınırlı (RAD NFR-19 ile uyumlu) |
| Zaman yetmezse | Could'lar (FR-14, 27, 35, 38, 49, 52) Release 2'ye kalır (RAD Tablo 8) |
