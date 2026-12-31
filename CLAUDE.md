# SPTM – Claude için proje bağlamı

Kullanıcıyla **Türkçe** konuş. SDD, kod, kod yorumları ve API mesajları **İngilizce** yazılır.
Son güncelleme: 2026-12-31 (§2, 4–12). §3 20 Aralık'taki SDD taslağını anlatır.

İçindekiler: 1 Proje · 2 Neredeyiz · 3 SDD görevi · 4 Mimari · 5 Alt sistemler · 6 Dağıtım · 7 Veri · 8 Güvenlik · 9 Kontrol akışı · 10 Sınır koşulları · 11 Kod–SDD farkları · 12 İzlenebilirlik · 13 Kodlama kuralları · 14 Çalıştırma

---

## 1. Proje

CSE443 (Object-Oriented Analysis and Design) dönem projesi: **Smart Personal Task Manager (SPTM)**.
Ekip "Dido Trio": Zeynep Etik, Sümeyye Dalga, İbrahim Agah Arslan.

SPTM, günlük Task'ları kişisel bir Mission Statement'a bağlar. Covey'in 7 Habits yaklaşımını (mission, 4 quadrant) David Allen'ın GTD yöntemiyle (Inbox, Context, Next Action, Weekly Review) birleştirir. Hedef: masaüstü ve mobilde çevrimdışı çalışan istemci, bulut backend, takvim entegrasyonu.

### Kaynaklar

| Kaynak | Yer | Not |
|---|---|---|
| Ödev tanımı | Ders duyurusu (Deliverable #2) | Teslim: **20 Aralık 2026, 23:59**, GitHub deposu olarak |
| SDD şablonu | Ders duyurusu | Bölüm yapısı buradan gelir |
| **Mevcut SDD taslağı** | `CSE443_Deliverable_2.zip` (**henüz depoda değil**, Zeynep'te) | 11 Aralık; docx + pdf (38 sayfa), 20 UML diyagramı (`diagrams/src/*.puml`) |
| **RAD** (FR-1..52, NFR-1..29, UC-1..20) | `CSE443_RAD_SPTM.pdf` / `.docx` | Gereksinimlerin asıl kaynağı. SDD taslağıyla çelişirse RAD geçerlidir |
| Problem tanımı | `Smart Personal Task Manager.docx` | |
| Plan | `BACKEND_PLAN.md` | Her gün bitince güncelle |
| API sözleşmesi | `backend/README.md` | Tüm uç noktalar ve DTO alanları |


⚠ Gün 1–4 kodu RAD metni elde olmadan yazıldı. Sonradan FR/NFR metinleriyle karşılaştırıldı; bulunan farklar §11'de.

---

## 2. Neredeyiz

7 günlük backend planının **backend tarafı bitti**; frontend bağlantısı kaynak kodu gelmediği için yapılmadı.

| Gün | Kapsam | Durum |
|---|---|---|
| 1 | Şema, entity'ler, repository'ler, hata yönetimi, OpenAPI, Docker | ✅ |
| 2 | JWT auth, refresh rotasyonu, profil, tercihler, hesap silme, alan şifreleme | ✅ |
| 3 | Mission + geçmiş + ilerleme, Sub-mission ağacı, Context | ✅ |
| 4 | Task CRUD/hiyerarşi/arşiv, filtre, matris, öneri, checklist, reminder tanımı, next actions | ✅ |
| 5 | Inbox, Achievement, timer, rapor, Weekly Review, Dashboard | ✅ |
| 6 | Reminder gönderimi, takvim (Google, Outlook, ICS), cihaz senkronizasyonu, dışa aktarma | ✅ (gerçek Google/Microsoft hesabıyla denenmedi) |
| 7 | OpenAPI dışa aktarma, demo verisi, Docker denemesi | ✅ · Frontend entegrasyonu ⬜ (kod depoda yok) |

**Son ölçüm (2026-12-31):** 156 test geçti, satır kapsamı %94.5, dal kapsamı %82.9, 85 API işlemi (`docs/openapi.json`).
Entegrasyon testlerinde PostgreSQL gerçektir, HTTP MockMvc'dir; takvim adapter'ları yerel sahte sunucuyla (`CalendarStub`) gerçek HTTP üzerinden konuşur. Docker imajı ayrıca PostgreSQL ile çalıştırılıp elle denendi (SSE bildirimi, veritabanı kesintisinde 503, düzgün kapanma). Frontend ile uçtan uca test **yapılmadı**.

**İstemci:** SDD taslağına göre React 19 + TypeScript + Vite + Tailwind prototipi var; veriyi bellekte tutuyor. Kaynak kodu bu depoda yok. Electron/Capacitor paketleme, SQLite ve istemci senkronizasyonu için burada kod yok.

---

## 3. SDD görevi

### Değerlendirmede istenenler
- Şablondaki bölümlerin tamamı
- Subsystem decomposition için UML **class** diyagramları, hardware/software mapping için UML **deployment** diyagramı
- Gereksinim, use case, paket ve sınıf adlarında **tutarlı isimlendirme**
- **Her gereksinim** en az bir alt sisteme ve sınıfa bağlanmalı
- UML'e uygun gösterim, açık etiketler

### Şablon bölümü → kaynak

| SDD bölümü | Bu dosyada | Taslaktaki şekiller |
|---|---|---|
| 1 Introduction (purpose, design goals, definitions, references, overview) | §1, aşağıdaki tasarım hedefleri | – |
| 2 Current software architecture | §2 "İstemci" | – |
| 3.1 Overview | §4 | Fig. 1 |
| 3.2 Subsystem decomposition | §5 | Fig. 2–11 |
| 3.3 Hardware/software mapping | §6 | Fig. 12 |
| 3.4 Persistent data management | §7 | Fig. 13–14 |
| 3.5 Access control and security | §8 | Fig. 15 |
| 3.6 Global software control | §9 | Fig. 16–18 |
| 3.7 Boundary conditions | §10 | Fig. 19–20 |
| 4 Subsystem services | §5 + `backend/README.md` | – |
| 5 Glossary of Terms | RAD sözlüğü + taslak Tablo 27 | – |
| 6 Traceability | §12 | – |

### Nasıl çalışılmalı
1. **Sıfırdan yazma.** Taslak bütün bölümleri dolduruyor; işi onu gözden geçirip kodla uzlaştırmak.
2. SDD **hedef sistemi** anlatır, bu yüzden yazılmamış parçalar (takvim, senkronizasyon, istemci) belgede kalabilir. Ama yapılmamış bir şeyi "implemented" diye yazma.
3. §11'deki her fark için ekip karar vermeli: belge mi değişecek, kod mu? Kendi başına karar verip sessizce değiştirme.
4. Metin değişirse ilgili `.puml` dosyası, PNG ve docx içindeki resim de güncellenmeli.

### Taslakta görülen düzeltilecek yerler
- Bölüm 1: "the backend has not been started" artık doğru değil.
- Sayfa başlığında şablondan kalan `<LOGO>` yer tutucusu duruyor.
- Fig. 2'de `RestApi → Notification` bağımlılığı yok, ama Tablo 17'deki `PUT /tasks/{id}/reminders` ve `POST /devices` `ReminderService`'i çağırıyor.

### Tasarım hedefleri (taslak Tablo 1, öncelik sırasıyla)
DG-1 güvenilirlik ve çevrimdışı çalışma · DG-2 güvenlik ve gizlilik · DG-3 yanıt süresi · DG-4 mevcut frontend'in yeniden kullanımı · DG-5 taşınabilirlik · DG-6 değiştirilebilirlik · DG-7 bakım ve test edilebilirlik · DG-8 erişilebilirlik (availability) · DG-9 kullanılabilirlik · DG-10 düşük maliyet ve lisans uyumu.
Performans hedefleri (1 sn UI, 10 sn senkron, 3 sn rapor, %99.5 erişilebilirlik) **ölçülmedi**; "sağlandı" diye yazma.

---

## 4. Mimari

İstemci/sunucu. Sunucu tek bir Spring Boot uygulamasıdır (modüler monolit, stateless).

```
api/          REST controller'lar (boundary); iş mantığı yok
application/  servisler (control) + DTO record'ları; transaction sınırı burada
domain/       entity'ler, enum'lar, iş kuralları (zengin model), policy/
persistence/  Spring Data repository'leri, TaskSpecifications
security/     SecurityConfig, TokenService, CurrentUser, RestAuthErrorHandler
common/       error (ApiException, GlobalExceptionHandler), crypto (AesGcmCipher, EncryptedString)
config/       CORS, OpenAPI, Clock, SptmProperties
integration/  calendar (Google, Outlook, ICS adapter'ları), notification (DeviceEventHub, SSE)
jobs/         ScheduledJobs (System Clock), StreamHeartbeat
demo/         DemoData (yalnızca `demo` profili)
```

Bağımlılık yönü: `api, jobs, demo → application → integration, persistence → domain → common`. `application`, `api`'yi import etmez. Katmanlama tam kapalı değildir: `application` hem `persistence`'ı hem `domain`'i kullanır.

**Kodda kullanılan kalıplar:** Repository, DTO, Specification (`TaskSpecifications`), zengin domain modeli, JPA `AttributeConverter` ile saydam şifreleme, Adapter (`CalendarProviderAdapter`), Observer (`domain/event` + `@EventListener`).
**SDD'de olup kodda olmayanlar:** Facade arayüzleri (servisler somut sınıf), Strategy (`QuadrantSuggestionPolicy` statik bir metottur).

**Sürümler:** Java 21, Spring Boot 3.5.8, PostgreSQL 16, springdoc 2.8.13, Testcontainers 1.21.4, JaCoCo 0.8.13, Flyway, Hibernate, Lombok, JUnit 5.

---

## 5. Alt sistemler

SDD 15 alt sistem tanımlar (5 istemci, 10 sunucu). Kod **katmana göre** paketlenmiştir; alt sistemler `application/` altındaki paketlere ancak kısmen karşılık gelir.

| SDD alt sistemi | Koddaki sınıflar | Durum |
|---|---|---|
| RestApi | `InboxController`, `WeeklyReviewController`, `TimeTrackingController`, `ReportController`, `DashboardController`, `NotificationController`, `CalendarAccountController`, `AppointmentController`, `SyncController`, `DataTransferController`; `AuthController`, `MeController`, `MissionController`, `SubMissionController`, `ContextController`, `TaskController`, `NextActionController`, `MetaController`, `GlobalExceptionHandler` | ✅ |
| AccountManagement | `AuthService`, `LoginThrottle`, `UserService`, `PasswordRule`, `TokenService`, `CurrentUser`; `User`, `Preferences`, `RefreshToken` | ✅ |
| MissionManagement | `MissionService`, `SubMissionService`; `MissionStatement`, `MissionVersion`, `SubMission` | ✅ |
| TaskManagement | `TaskService`, `TaskQuery`, `ContextService`, `QuadrantSuggestionPolicy`; `Task`, `ChecklistItem`, `Context` | ✅ (`restoreTask` yok) |
| GTDWorkflow | `InboxService`, `WeeklyReviewService`, `DashboardService`, `TaskService.nextActions`; `InboxItem`, `WeeklyReview` | ✅ |
| ProgressTracking | `TimeTrackingService`, `AchievementRecorder`, `ReportService`, `ReportQueries`, `MissionService.progress`; `TimeEntry`, `Achievement` | ✅ |
| Notification | `ReminderScheduler`, `WeeklyReviewPrompts`, `NotificationService`, `NotificationDispatcher`, `DeviceEventHub`; `Reminder`, `Notification` | ✅ uygulama içi + SSE; FCM/APNs yok |
| CalendarIntegration | `CalendarSyncControl`, `CalendarSyncService`, `ConflictDetector`, `EventMapper`, `AppointmentService`, `GoogleCalendarAdapter`, `OutlookGraphAdapter`, `IcsCodec`; `CalendarAccount`, `Appointment` | ✅ Google, Outlook, ICS; Apple/CalDAV yok |
| Synchronization | `DeviceSyncService`, `ChangeApplier`, `SyncHandlers`, `FieldMerger`, `ChangeFeedQuery`, `ExportService`, `UserChangeLock` | ✅ sunucu tarafı |
| Persistence | `persistence/*`, `EncryptedString`, Flyway V1–V3 | ✅ |
| UserInterface, ClientControl, LocalStorage, ClientSync, DeviceServices | – | Bu klasörde kod yok |

### Servis işlemleri (SDD Bölüm 4 için)

| Servis | İşlemler |
|---|---|
| `AuthService` | register, login, refresh, logout, logoutEverywhere |
| `UserService` | me, updateProfile, changePassword, deleteAccount, getPreferences, updatePreferences |
| `MissionService` | get, save, versions, restoreVersion, progress |
| `SubMissionService` | tree, get, create, update, delete |
| `ContextService` | list, get, create, update, delete |
| `TaskService` | list, get, create, replace, patch, delete, archive, unarchive, matrix, overrideQuadrant, suggestQuadrant, nextActions, addChecklistItem, patchChecklistItem, deleteChecklistItem, addReminder, deleteReminder |
| `InboxService` | listUnprocessed, capture, process, delete |
| `WeeklyReviewService` | startOrResume, history, agenda, saveStep, complete |
| `TimeTrackingService` | running, timeOf, startTimer, stopTimer, logManual, delete |
| `ReportService`, `DashboardService` | rapor, başarı listesi, ana ekran özeti |
| `AppointmentService` | list, get, create, update, delete, conflicts, resolve, createFollowUp, importIcs, exportIcs |
| `DeviceSyncService` | değişiklik çekme (pull) ve gönderme (push) |

---

## 6. Hardware/software mapping

**Bugün var olan:** `docker-compose.yml` ile iki container: `db` (postgres:16-alpine, 5432) ve `backend` (8080). İmaj çok aşamalı derlenir, JRE 21 Alpine üzerinde root olmayan `sptm` kullanıcısıyla çalışır. Sağlık kontrolü: `/actuator/health`.

**SDD'de hedeflenen, henüz yok:** Nginx + TLS, ayrı `sptm-worker` container'ı (`api`/`worker` profilleri), ShedLock, birden çok API kopyası, şifreli disk ve yedekleme, Electron/Capacitor istemcileri, Google/Microsoft/iCloud, FCM/APNs.
Zamanlanmış işler API ile aynı süreçte çalışır; `SPTM_JOBS_ENABLED=false` ile kapatılır. Reminder'lar satır kilidiyle, takvim hesapları kira (lease) ile alınır; bu yüzden birden çok sunucuda aynı iş iki kez yapılmaz. `LoginThrottle` ve SSE akışları ise tek sunucunun belleğindedir.

---

## 7. Persistent data management

Şemanın sahibi Flyway (`ddl-auto: none`). **19 tablo:** users, preferences, refresh_tokens, mission_statements, mission_versions, sub_missions, contexts, tasks, task_contexts, checklist_items, reminders, calendar_accounts, appointments, task_calendar_events, time_entries, achievements, inbox_items, weekly_reviews, notifications.

### Entity kalıtımı
```
AbstractEntity (id: UUID)              ← MissionVersion, Achievement, RefreshToken
└ AuditedEntity (createdAt, updatedAt) ← ChecklistItem
  └ VersionedEntity (version)          ← User
    └ OwnedEntity (user)               ← CalendarAccount, WeeklyReview
      └ SyncableEntity (deletedAt, syncSeq) ← MissionStatement, SubMission, Context, Task,
                                              Reminder, Appointment, TimeEntry, InboxItem
Preferences: ayrı; kimliği User ile ortak
```

### Çokluklar
User 1–1 Preferences · User 1–0..1 MissionStatement · MissionStatement 1–* MissionVersion, SubMission, Task · SubMission 0..1–* SubMission (parent) · SubMission 0..1–* Task · Task 0..1–* Task (parent) · Task 1–* ChecklistItem, TimeEntry · Task 0..1–* Reminder (yalnızca WEEKLY_REVIEW'da task yok) · Task *–* Context · Appointment 0..1–* Task (follow-up) · CalendarAccount 0..1–* Appointment

### Veritabanının koruduğu kurallar
- Her Task bir Mission'a bağlıdır (`mission_id NOT NULL`).
- `quadrant`, important/urgent'ten **üretilen sütundur**; ayrı saklanıp tutarsızlaşamaz.
- `COMPLETED` ⇔ `completed_at` dolu.
- Kullanıcı başına en fazla bir çalışan timer ve bir açık Weekly Review (kısmi unique index).
- Context adı kullanıcı başına, büyük/küçük harf duyarsız tekildir (silinmişler hariç).
- Achievement bir Task'a ya da bir Sub-mission'a bağlanır, ikisine birden değil.

### Tasarım kararları
- **İstemci üretimi UUID:** tekrar gönderilen kayıt upsert olur (NFR-7).
- **Tombstone (`deleted_at`):** silme diğer cihazlara aktarılabilsin diye. Temizleme işi yok.
- **`sync_seq`:** trigger'la artan değişiklik imleci; V3'ten beri kullanıcı başına kilitle commit sırasına uyar; ayrı bir `change_log` tablosu yok.
- **Optimistic locking (`version`):** istemcinin gönderdiği sürüm yalnızca Task, Appointment ve `POST /sync` isteklerinde kontrol edilir.

---

## 8. Access control and security

**Kimlik doğrulama:** HS256 JWT access token (15 dk; `sub` = userId, `roles`) + opak refresh token (30 gün, 256 bit). Refresh token tek kullanımlıktır, veritabanında SHA-256 özeti durur. Kullanılmış token tekrar gelirse o oturum ailesinin tamamı iptal edilir. Parolalar bcrypt ile saklanır. Hatalı girişte tek mesaj döner ve bilinmeyen e-postada da sahte hash karşılaştırması yapılır (FR-3).

**Yetkilendirme:** Kullanıcı kimliği yalnızca token'dan alınır (`CurrentUser`), sorgular `userId` ile filtrelenir. Başkasının kaydı **404** döner.

| Nesne | USER (kendi verisi) | USER (başkasının verisi) | ADMIN | Anonim |
|---|---|---|---|---|
| Auth, ping, health, API dokümanı | ✓ | – | ✓ | ✓ |
| Hesap, Preferences | oku, güncelle, hesabı sil | erişemez | 403 | 401 |
| Mission Statement | oku, kaydet, geçmiş, ilerleme | erişemez | 403 | 401 |
| Sub-mission, Context | oluştur, oku, güncelle, sil | 404 | 403 | 401 |
| Inbox, Weekly Review, süre, Appointment, takvim hesabı, bildirim, senkron, dışa aktarma | kendi verisinde tüm işlemler | 404 | 403 | 401 |
| Task, checklist, reminder | oluştur, oku, güncelle, sil; arşivle, quadrant seç | 404 | 403 | 401 |

ADMIN rolü tanımlıdır ama ADMIN'e açık bir işlem ya da ADMIN oluşturma yolu yoktur. System Clock = `ScheduledJobs`; Calendar Service = `integration/calendar`.

**Şifreleme (NFR-26):** AES-256-GCM, her değer için rastgele 96 bit IV, biçim `enc:v1:<base64(iv‖ciphertext‖tag)>`. Kapsam: Mission, Sub-mission, Task (başlık dahil), checklist, Inbox, Weekly Review, Achievement, Appointment metinleri ve OAuth token'ları. Context adı, kullanıcı adı ve e-posta açık metindir.
**Sonucu:** şifreli alanlarda SQL ile arama ve sıralama yapılamaz.

**Anahtarlar:** `SPTM_JWT_SECRET` ve `SPTM_CRYPTO_KEY` ortam değişkenlerinden ya da repo kökündeki `.env` dosyasından gelir. `.env` git'e girmez (şablon: `.env.example`). Varsayılan değer yoktur; anahtar yoksa uygulama açılmaz. Testler rastgele anahtar üretir. Koda, belgeye ya da teste asla gerçek anahtar yazma. İlk commit'teki eski geliştirme anahtarları herkese açık geçmişte kaldı, kullanma. Anahtar rotasyonu yok (yalnızca `v1` etiketi hazır).

**KVKK/GDPR:** kayıtta rıza zamanı saklanır; `DELETE /me` parola ister ve tüm veriyi cascade ile kalıcı siler. `GET /export` veriyi dışa aktarır.

---

## 9. Global software control

- **İstek güdümlü:** her REST isteği bir iş parçacığında, tek transaction içinde işlenir; sunucuda oturum durumu yok.
- **Zaman güdümlü:** `ScheduledJobs`: reminder 30 sn, takvim 5 dk, aciliyet 10 dk.
- **Olay güdümlü (sunucu):** domain event'leri (`TaskCompletedEvent` …) Achievement, timer ve cihaz bildirimlerini tetikler.
- **Olay güdümlü (istemci):** bu klasörde kod yok.

| Eşzamanlılık sorunu | Koddaki çözüm |
|---|---|
| İki cihaz aynı Task'ı düzenler | İstemci `version` gönderirse 409. Göndermezse son yazan kazanır |
| Aynı anda işlenen iki transaction | JPA `@Version` → 409 |
| Zaman aşımı sonrası tekrar gönderim | İstemci UUID'si ile upsert |
| Aynı Context adının yarışması | Unique index → 409 |
| Geç commit eden transaction'ın imleçte kaçması | Kullanıcı başına advisory lock (V3); testle doğrulandı |
| İki cihaz çevrimdışı aynı kaydı değiştirir | `FieldMerger`: farklı alanlar birleşir, aynı alan → CONFLICT |
| Timer, reminder ve takvim işlerinin çakışması | Unique index, satır kilidi, kira |

**Açık risk:** iki paralel refresh isteği için kilit yok.

---

## 10. Boundary conditions

- **Başlatma:** yapılandırma okunur → Flyway migration'ları → JPA → 8080. JWT anahtarı 32 bayttan kısaysa ya da AES anahtarı 32 bayt değilse uygulama açılmaz.
- **İlk kullanım:** `hasMissionStatement = false` ise istemci Mission Editor'ı açmalı (FR-5).
- **Kapatma:** projede özel ayar yok; Spring Boot 3.5 varsayılanı geçerli (graceful shutdown, aşama başına 30 sn). Kapanırken açık SSE akışları sonlandırılır; Docker'da denendi.
- **Hatalar:** tek biçim: `{timestamp, status, code, message, path, fieldErrors?}`.

| Durum | HTTP | `code` |
|---|---|---|
| Eksik/hatalı alan | 400 | `VALIDATION_FAILED` + `fieldErrors` |
| Yanlış giriş bilgisi | 401 | `INVALID_CREDENTIALS` |
| Token yok/geçersiz | 401 | `UNAUTHENTICATED` |
| Yetkisiz rol | 403 | `FORBIDDEN` |
| Kayıt yok ya da başkasının | 404 | `NOT_FOUND` |
| Sürüm çakışması, tekrar eden ad, silinmiş id | 409 | `CONFLICT` |
| İş kuralı ihlali | 422 | `BUSINESS_RULE` |
| Çok fazla hatalı giriş | 429 | `TOO_MANY_REQUESTS` |
| Veritabanı ya da takvim sağlayıcısı erişilemez | 503 | `SERVICE_UNAVAILABLE` |
| Beklenmeyen | 500 | `INTERNAL` (ayrıntı sızdırılmaz) |

---

## 11. Kod–SDD farkları

SDD "uygulama tasarıma uymuyorsa hedef tasarımdır" dediği için davranış farkları 2026-12-31'de **SDD'ye göre kodda kapatıldı**: quadrant kuralı (FR-25), `cascade` seçeneği (FR-20), arşivsiz ilerleme ve üst Task ilerlemesi (FR-43), `restoreVersion`, `LoginThrottle`, parola kuralı, 429/503 kodları. FR-10 yalnızca istemciyi ilgilendirir.
Kalan: `restoreTask` (silmeyi geri alma) yok, RAD istemiyor. SDD metni bu parçaları hâlâ "not implemented" diye anlatıyor olabilir; belgeyi güncellemek ekibin kararıdır.

### Güvenlik farkları

| Konu | SDD taslağı | Kod | Öneri |
|---|---|---|---|
| Parola hash'i | Argon2id | bcrypt | Belgeyi düzelt (NFR-26 ikisine de izin verir) |
| Sahiplik kontrolü | `AccessGuard.requireOwner()` | Kullanıcıya göre filtrelenen sorgular | Belgeyi düzelt |
| JWT filtresi | Özel `JwtAuthenticationFilter` | Spring Security resource server | Belgeyi düzelt |
| Anahtar yönetimi | KMS, yıllık rotasyon | Tek anahtar, ortam değişkeni | Hedef olarak bırak, belirt |
| Denetim kaydı | Giriş, iptal, silme kaydı | Yok | Hedef olarak bırak |

### Tasarlanıp yapılmayanlar

FCM/APNs bildirimi · Apple/CalDAV sunucu bağlantısı · tombstone temizleme işi · ShedLock ve ayrı worker (yerine kilit/kira) · denetim kaydı · anahtar rotasyonu · Nginx/TLS ve yedekleme · istemcinin tamamı.

### Yapı ve isim farkları

| Konu | SDD taslağı | Kod |
|---|---|---|
| Paketleme | Alt sistem başına paket + Facade arayüzü | Katman başına paket, somut servisler |
| Sınıf adları | `AccountService`, `PreferencesService`, `PrioritizationService`, `TaskValidator`, `QuadrantRule`, `ApiExceptionHandler`, `EncryptedStringConverter` | `AuthService` + `UserService`, `UserService`, `TaskService`, domain metotları, `QuadrantSuggestionPolicy`, `GlobalExceptionHandler`, `EncryptedString` |
| Auth yolları | `/auth/signup`, `/signin`, `/signout` | `/auth/register`, `/login`, `/logout` |
| Mission kaydı | `POST /mission/versions` | `PUT /mission` |
| Tercihler | `/preferences` | `/me/preferences` |
| Quadrant | `PUT /tasks/{id}/quadrant` | `PATCH` aynı yol |
| Geri alma / durum | `/restore`, `POST /tasks/{id}/status` | `/unarchive`, `PATCH /tasks/{id}` |
| Reminder | `PUT /tasks/{id}/reminders` (liste) | `POST` ve `DELETE` (tek tek) |
| Hata gövdesi | `{"error": {"code": "VALIDATION_ERROR", ...}}` | Düz yapı, `VALIDATION_FAILED` |
| Task listesi | `Page<Task>` | Sayfalamasız liste |
| Değişiklik akışı | `change_log`, `devices` tabloları | `sync_seq` sütunu, `devices` yok |
| Şifreli sütunlar | `_enc` / `bytea`; **başlık açık** | `TEXT`; **başlık da şifreli** |

Ödev tutarlı isimlendirme istediği için isim farkları önemlidir. Frontend gelmeden yol ve alan adlarını kesinleştirme.

---

## 12. İzlenebilirlik (backend durumu)

✅ var · 🟡 kısmi ya da kuralı farklı · ⬜ yok · 🖥 istemci

| FR | Konu | Durum | Sınıflar |
|---|---|---|---|
| 1–2 | Kayıt, giriş | ✅ | `AuthService`, `TokenService` |
| 3 | Bilgi sızdırmayan giriş hatası | ✅ | `AuthService`, `LoginThrottle` |
| 4 | Tercihler | ✅ | `UserService`, `Preferences` |
| 5–7 | Mission oluşturma, kaydetme, versiyon | ✅ | `MissionService`, `MissionStatement`, `MissionVersion` |
| 8 | Mission geçmişi | ✅ | `MissionService.versions/restoreVersion` (kelime farkı istemcide) |
| 9 | Sub-mission hiyerarşisi | ✅ | `SubMissionService`, `SubMission.moveUnder` |
| 10 | Task formunda/listesinde Mission'ı gösterme | 🖥 | `GET /mission` |
| 11 | Bağlı Task varken Sub-mission silinemez | ✅ | `SubMissionService.delete` |
| 12–13 | Task oluşturma, zorunlu mission bağı | ✅ | `TaskService.create` |
| 14 | Sesli giriş | 🖥 | `InboxSource.VOICE` hazır |
| 15–17 | Alt task, düzenleme, checklist | ✅ | `TaskService`, `Task.moveUnder`, `ChecklistItem` |
| 18 | Arşivleme | ✅ | `TaskService.archive/unarchive` |
| 19 | Onaylı kalıcı silme | ✅ | `TaskService.delete` (onay istemcide; sunucuda tombstone kalır) |
| 20 | Arşiv/silmede alt task seçimi | ✅ | `TaskService.archive/delete` (`cascade`) |
| 21 | Liste/matris görünümleri | 🖥 | `GET /tasks`, `/tasks/matrix` |
| 22–23 | Filtreleme, sıralama | ✅ | `TaskQuery`, `TaskSpecifications` |
| 24 | Tek quadrant | ✅ | `Quadrant`, üretilen sütun |
| 25 | Quadrant önerisi | ✅ | `QuadrantSuggestionPolicy`, `UrgencyRefresher` |
| 26–27 | Quadrant değiştirme, sürükleme | ✅ | `Task.overrideQuadrant` |
| 28 | Context'ler | ✅ | `ContextService` |
| 29–31 | Inbox | ✅ | `InboxService`, `DashboardService` |
| 32 | Next Actions | ✅ | `TaskService.nextActions` |
| 33–35 | Weekly Review | ✅ | `WeeklyReviewPrompts`, `WeeklyReviewService` |
| 36–41 | Takvim, randevular | 🟡 | `CalendarSyncService`, `AppointmentService`, adapter'lar (Apple yalnızca `.ics`; gerçek hesapla denenmedi) |
| 42 | Task ve Sub-mission durumu | ✅ | `Task.changeStatus`, `SubMissionService` |
| 43 | İlerleme oranı | ✅ | `MissionService.progress`, `TaskResponse.progressPercent` |
| 44–46 | Süre, başarı, rapor | ✅ | `TimeTrackingService`, `AchievementRecorder`, `ReportService` |
| 47 | Reminder tanımlama | ✅ | `TaskService.addReminder`, `Reminder` |
| 48–49 | Reminder gönderimi | 🟡 | `ReminderScheduler`, `NotificationService`, `DeviceEventHub` (uygulama kapalıyken push yok) |
| 50 | Çevrimdışı çalışma | 🖥 | sunucu tarafı hazır: `POST /sync` |
| 51 | Cihaz senkronizasyonu | ✅ | `DeviceSyncService`, `FieldMerger`, `ChangeFeedQuery` (istemci tarafı yok) |
| 52 | Dışa aktarma | ✅ | `ExportService` |

**NFR'ler için kodda kanıt olanlar:** NFR-7 (upsert testleri), 12 (katmanlar), 13 (`/api/v1`, OpenAPI), 14 (JaCoCo %94.5), 17 (PostgreSQL), 21 (`IcsCodec`), 24 (Docker imajı), 25 (rıza, hesap silme, dışa aktarma), 26 (alan şifreleme, bcrypt), 27 (sahiplik testleri). Diğerleri hedef düzeyinde.
UC ve NFR tablolarının tamamı taslağın 6. bölümünde (Tablo 28–30).

---

## 13. Kodlama kuralları

- **Sahiplik:** kimlik yalnızca `CurrentUser.id()`'den gelir. Her sorgu `userId` ile filtrelenir. Başkasının kaydı → 404; gövdede geçen yabancı `parentId`, `contextIds` gibi referanslar → 400 + `fieldErrors`.
- **Silme:** senkronize tablolarda `markDeleted()`; liste sorgularında `DeletedAtIsNull`.
- **ID:** POST gövdesinde isteğe bağlı `id`. Aynı id → güncelle (200), silinmiş id → 409.
- **Şifreleme:** kişisel serbest metne `@Convert(converter = EncryptedString.class)`.
- **Migration:** `V1`–`V3`'ü değiştirme; `V4__...sql` ekle.
- **Hatalar:** `ApiException.notFound/validation/businessRule/conflict`. Domain'den `IllegalArgumentException` → 422, `IllegalStateException` → 409.
- **Zaman:** yeni servislerde `Clock` bean'ini kullan. (Eski kod hâlâ `Instant.now()` kullanıyor.)
- **JSON:** `null` alanlar yazılmaz; testlerde `doesNotExist()`.
- **Testler:** domain kuralı için düz JUnit, uç nokta için `ApiIntegrationTestBase` (`signUp`, `signUpWithMission`, `createTask`, `insertTask`).
- **FR atıfları:** anlamından emin olmadığın numarayı yazma.
- İş bitince `BACKEND_PLAN.md`, `backend/README.md` ve bu dosyanın §2, §5, §11, §12 bölümlerini güncelle.

---

## 14. Çalıştırma

Gerekenler: Docker Desktop, JDK 21, Maven 3.9+.

```bash
cp .env.example .env                     # ilk kurulumda; anahtarları doldur (bkz. backend/README.md)
docker compose up -d db                  # proje kökünde
cd backend && mvn spring-boot:run        # http://localhost:8080/swagger-ui.html
cd backend && mvn verify                 # tüm testler; Docker açık olmalı
                                         # kapsam: target/site/jacoco/index.html
```

SDD diyagramları (`diagrams/src` içinde; `plantuml.jar` gerekir):
```bash
java -DPLANTUML_LIMIT_SIZE=8192 -jar plantuml.jar -tpng -o .. *.puml
```
