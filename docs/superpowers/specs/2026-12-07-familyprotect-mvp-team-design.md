# FamilyProtect MVP demo: thiết kế chia việc cho 4 người

Ngày: 2026-12-07. Tài liệu gốc: "FamilyProtect — Kế hoạch sản phẩm & phương án kỹ thuật" (gọi tắt là "tài liệu kế hoạch").

## 1. Mục tiêu

Team 4 người làm xong một bản demo chạy thật trong 1-2 ngày. Mỗi người giao plan của mình cho AI chạy, sau đó gộp vào repo `nam10205/FamilyProtect` thành một APK.

Bản demo thành công khi cài APK lên máy, ghép cặp với Telegram của người con, rồi chạy được 4 luồng:

1. Số lạ gọi đến, cha mẹ bấm "TỪ CHỐI & GỌI CON": cuộc gọi bị ngắt, máy gọi con, Telegram của con nhận tin.
2. Tin nhắn chứa link lừa đảo đến: app cảnh báo và báo con.
3. Mở web lừa đảo trong trình duyệt: bị chặn, hiện màn "Đã chặn link".
4. Cài APK lạ xin quyền SMS: app báo đỏ và báo con.

Làm và test trên máy ảo trước, cuối cùng mới test máy thật.

### Không làm trong bản này

Nút BLE, trang quản trị Next.js, thanh toán VietQR/PayOS, Zalo ZNS, app cho người con, SOS Mức 2 (InCallService), AI giai đoạn 2, tiếng Indonesia, PostgreSQL, Redis, Cloudflare R2, Bloom filter.

### Ràng buộc từ tài liệu kế hoạch (giữ nguyên)

- Không dùng quyền Trợ năng (Accessibility) ở bất kỳ đâu.
- Không dùng `READ_SMS`. Đọc tin nhắn qua `NotificationListenerService`.
- Người con chỉ thấy cảnh báo, không thấy nội dung tin nhắn. Server chỉ nhận link, domain và tên luật bị khớp.
- Không tự gọi con với mọi số lạ. Chỉ tự từ chối số trong danh sách đen; số lạ thì cha mẹ tự bấm nút. Ngoại lệ: gọi dồn dập (mục 5.2).

## 2. Cấu trúc repo và người phụ trách

```
FamilyProtect/
  app/src/main/java/com/example/familyprotect/
    core/      Người 1: mẫu dữ liệu, interface, kho lưu, client gọi backend, GuardService
    ui/        Người 1: giao diện có sẵn, nối với dữ liệu thật
    call/      Người 2: cuộc gọi, SOS, gọi dồn dập, luật kết hợp
    shield/    Người 3: VPN-DNS, đọc thông báo, APK, bộ luật
  backend/     Người 4: FastAPI + SQLite + Telegram bot
  docs/        spec và plan
```

| Người | Nhánh | Được sửa |
|---|---|---|
| 1 (Nam) | `feat/core-ui` | `core/`, `ui/`, `MainActivity.kt`, gradle, manifest, `res/` |
| 2 | `feat/call-sos` | `call/`, file test của `call/` |
| 3 | `feat/shield` | `shield/`, `app/src/main/assets/shield/`, file test của `shield/`, `tools/scam-apk/` (project riêng tạo APK test) |
| 4 | `feat/backend` | `backend/` |

Ai cần sửa ngoài phần của mình (gradle, manifest, `core/`) thì nhắn Người 1 để Người 1 sửa trên `main`. Người 2 và 3 được thêm layout hoặc string riêng bằng tiền tố tên file `call_` và `shield_` trong `res/`.

## 3. Khung chung (Người 1 push lên `main` trước tiên)

Mọi người chỉ bắt đầu nhánh của mình sau khi commit "khung chung" có trên `main`. Riêng Người 4 bắt đầu ngay, vì backend chỉ phụ thuộc vào `backend/API.md` (Người 4 viết file này đầu tiên, theo đúng mục 3.6).

### 3.1. Gradle

Thêm một lần cho cả team:

- Plugin `org.jetbrains.kotlin.plugin.serialization`, thư viện `kotlinx-serialization-json`.
- `okhttp`, `kotlinx-coroutines-android`, `androidx.work:work-runtime-ktx`, `androidx.lifecycle:lifecycle-service`.
- `buildFeatures { buildConfig = true }` và `buildConfigField("String", "BACKEND_URL", "\"http://10.0.2.2:8000\"")` cho bản debug.
- Test: `junit`, `kotlinx-coroutines-test`.

### 3.2. Manifest

Khai báo sẵn toàn bộ quyền và thành phần, mỗi thành phần trỏ tới một class rỗng đã có trong package của người phụ trách.

Quyền: `INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`, `READ_PHONE_STATE`, `ANSWER_PHONE_CALLS`, `CALL_PHONE`, `READ_CONTACTS`, `SYSTEM_ALERT_WINDOW`, `PACKAGE_USAGE_STATS` (tools:ignore="ProtectedPermissions"), `QUERY_ALL_PACKAGES`.

Thành phần:

| Class | Loại | Người |
|---|---|---|
| `core.GuardService` | foreground service | 1 |
| `core.BootReceiver` | receiver `BOOT_COMPLETED` | 1 |
| `call.ScreeningService` | `CallScreeningService` | 2 |
| `call.OverlayService` | service vẽ lớp nổi, bong bóng | 2 |
| `call.CallActionReceiver` | receiver cho nút trên thông báo | 2 |
| `shield.DnsVpnService` | `VpnService` | 3 |
| `shield.NotifScanner` | `NotificationListenerService` | 3 |
| `shield.ApkWatcher` | receiver `PACKAGE_ADDED` | 3 |

### 3.3. Mẫu sự kiện: `core/Event.kt`

```kotlin
@Serializable
data class Event(
    val id: String,            // UUID
    val time: Long,            // epoch millis
    val type: EventType,
    val severity: Severity,
    val title: String,         // tiếng Việt, câu ngắn cho cha mẹ đọc
    val detail: String = "",
    val phone: String? = null,
    val url: String? = null,
    val pkg: String? = null,
)

enum class EventType { CALL_BLOCKED, CALL_SOS, CALL_BURST, COMBO_RISK, LINK_BLOCKED, MSG_SCAM, APK_RISK, A11Y_ENABLED, HEARTBEAT_LOST, TEST }
enum class Severity { INFO, WARN, DANGER }
```

`HEARTBEAT_LOST` chỉ backend tạo ra. `TEST` dùng cho nút gửi sự kiện thử.

### 3.4. Các object và interface trong `core/`

```kotlin
object EventBus {
    val events: StateFlow<List<Event>>      // mới nhất trước, giữ tối đa 500
    fun init(context: Context)
    fun report(event: Event)                // lưu file, cập nhật flow, gửi qua AlertSender
}

object AlertSender {                        // EventBus gọi, người khác không gọi trực tiếp
    fun send(event: Event)                  // gửi POST /events; lỗi mạng thì xếp hàng, WorkManager gửi lại
}

object FamilyStore {
    fun init(context: Context)
    val contacts: StateFlow<List<FamilyContact>>   // theo thứ tự gọi
    val whitelist: StateFlow<Set<String>>          // số người thân, không bao giờ cảnh báo
    fun setContacts(list: List<FamilyContact>)
    fun isWhitelisted(phone: String): Boolean
    fun blockFor24h(phone: String)
    fun isTempBlocked(phone: String): Boolean
    val deviceId: String                            // UUID tạo lần đầu
    var pairCode: String?                           // 6 số
    var paired: Boolean
    var comboMinSeconds: Int                        // mặc định 300, màn Cài đặt chỉnh được
}

object Phones {
    fun normalize(raw: String): String              // "+84 912-345-678" -> "0912345678"; bỏ khoảng trắng, dấu chấm, gạch
}

@Serializable data class FamilyContact(val name: String, val phone: String, val relation: String)

object Backend {                                    // OkHttp, gọi trên Dispatchers.IO
    suspend fun pair(code: String): Boolean
    suspend fun sendEvent(e: Event): Boolean
    suspend fun checkUrl(url: String): UrlVerdict
    suspend fun heartbeat(): Boolean
    suspend fun pairStatus(): PairStatus            // GET /pair/status
    suspend fun blocklist(since: Int): BlocklistDelta
}

@Serializable data class UrlVerdict(val finalUrl: String, val domain: String, val blocked: Boolean, val reason: String? = null)
@Serializable data class PairStatus(val paired: Boolean, val childName: String? = null)
@Serializable data class BlocklistDelta(val version: Int, val add: List<String>, val remove: List<String>)

interface CallController {                          // Người 2 cài đặt
    fun rejectRinging(): Boolean
    fun endActive(): Boolean
    fun callFamily(reason: String, phone: String? = null)   // gọi người thứ nhất, 20 giây sau chưa kết nối thì gọi người thứ hai
}

interface Blocklist {                               // Người 3 cài đặt
    fun isBlocked(domain: String): Boolean
    fun isPhoneBlocked(phone: String): Boolean
    val version: Int get() = 0                      // phiên bản danh sách đen đang có
    fun apply(delta: BlocklistDelta) {}             // GuardService gọi sau khi tải GET /blocklist
    fun check(text: String): Risk
}

data class Risk(val score: Int, val matched: List<String>, val urls: List<String>)

object Services {                                   // chỗ cắm cài đặt thật
    lateinit var call: CallController
    lateinit var blocklist: Blocklist
}
```

Trong khung chung, `Services.call` và `Services.blocklist` trỏ tới bản giả (chỉ ghi log) để app build và chạy được ngay. Người 2 và 3 thay bằng bản thật trong hàm `install(context)` của package mình: `call.CallModule.install(ctx)` và `shield.ShieldModule.install(ctx)`. `App.onCreate` của Người 1 gọi sẵn hai hàm này; trong khung chung hai hàm để trống.

Lớp `Application` (`FpApp`) do Người 1 tạo, gọi lần lượt: `FamilyStore.init`, `EventBus.init`, `CallModule.install`, `ShieldModule.install`, rồi bật `GuardService`.

### 3.5. Màn hình dùng chung

Giao diện đã có các màn `DontPay`, `Link` (đã chặn link), `Apk`, `Incoming`, `InCall`, `Calling`, `Zalo`. Người 1 thêm hàm mở màn hình từ ngoài Activity:

```kotlin
object Screens { fun open(context: Context, screen: Screen, args: Map<String, String> = emptyMap()) }
```

Hàm này mở `MainActivity` với extra `screen` và `args` (ví dụ số điện thoại, domain). Người 2 và 3 gọi hàm này, không tự sửa `ui/`.

### 3.6. Hợp đồng HTTP: `backend/API.md`

JSON, UTF-8. Mọi request từ app có header `X-Device-Id`.

| Method, path | Body | Trả về |
|---|---|---|
| `POST /pair` | `{"code":"123456"}` | `{"ok":true}`. Mã chờ con nhắn `/start 123456` cho bot. App hỏi lại `GET /pair/status` |
| `GET /pair/status` | | `{"paired":true,"childName":"Lan"}` |
| `POST /events` | `Event` (mục 3.3) | `{"ok":true}`. Gửi tin Telegram cho mọi `chat_id` đã ghép với máy |
| `POST /check-url` | `{"url":"https://bit.ly/x"}` | `UrlVerdict` |
| `POST /heartbeat` | `{}` | `{"ok":true}` |
| `GET /blocklist?since=0` | | `BlocklistDelta` |
| `GET /report/weekly` | | `{"linksBlocked":3,"callsFiltered":5,"messagesFlagged":2,"sos":1}` |

## 4. Người 1: khung chung, giao diện, gộp code

1. Push khung chung (mục 3) lên `main`, trong 1-2 giờ đầu.
2. `GuardService`: thông báo cố định "FamilyProtect đang bảo vệ", gửi heartbeat mỗi 60 giây, mỗi 6 giờ tải `GET /blocklist?since=${Services.blocklist.version}` rồi gọi `Services.blocklist.apply(delta)`. `BootReceiver` bật lại service khi khởi động máy.
3. Nối giao diện với dữ liệu thật:
   - Trang chủ: số link đã chặn, cuộc gọi đã lọc, tin đã cảnh báo lấy từ `EventBus.events`.
   - Màn Hoạt động: danh sách sự kiện thật.
   - Màn Gia đình: thêm, sửa, xóa, đổi thứ tự người thân qua `FamilyStore`.
   - Màn Cài đặt: danh sách quyền, mỗi quyền có trạng thái "Đã bật"/"Chưa bật" và nút mở đúng màn cấp quyền (gồm vai trò `ROLE_CALL_SCREENING` qua `RoleManager`, quyền VPN, quyền đọc thông báo, hiển thị trên ứng dụng khác, quyền truy cập dữ liệu sử dụng, tắt tối ưu pin). Thêm nút ẩn "Gửi sự kiện thử".
4. Lần đầu mở app: màn đồng ý (đã có) → cấp quyền từng bước → ghép cặp (hiện mã 6 số và hướng dẫn "Con mở Telegram, nhắn `/start 123456` cho @<tên bot>", chờ `GET /pair/status` báo đã ghép).
5. Giữ `DemoBus` để quay video.
6. Gộp PR theo thứ tự backend → shield → call-sos → core-ui, build APK, test 4 luồng (mục 1) trên máy ảo rồi máy thật, gắn tag `v0.1-demo`.

Xong khi: cài app mới, đi hết 3 bước và ghép được với Telegram; nút "Gửi sự kiện thử" làm sự kiện hiện trên trang chủ, màn Hoạt động và Telegram của con.

## 5. Người 2: cuộc gọi và SOS (`call/`)

### 5.1. Thành phần

- `ScreeningService`:
  - Số trong danh sách đen của server (`Services.blocklist.isPhoneBlocked`) hoặc `FamilyStore.isTempBlocked` → `setRejectCall`, `report(CALL_BLOCKED)`.
  - Số thuộc `FamilyStore.whitelist` → cho qua, không làm gì.
  - Số lạ → cho chuông reo, bật `OverlayService` với nút "TỪ CHỐI & GỌI CON". Lớp nổi không hiện được (máy khóa, thiếu quyền) → hiện thông báo full-screen có nút.
- `CallMonitor` (`TelephonyCallback`): biết lúc nào đang gọi, gọi với số nào, bao lâu. Khi đang gọi: hiện bong bóng "TẮT & GỌI CON" và nút trên thông báo (`CallActionReceiver`).
- `LegacyCallController : CallController`:
  1. `endCall()` (cần `ANSWER_PHONE_CALLS`).
  2. `placeCall()` tới người thân thứ nhất.
  3. 20 giây sau, nếu cuộc gọi chưa chuyển sang trạng thái đang nói thì gọi người thứ hai.
  4. `FamilyStore.blockFor24h(số kia)`.
  5. `Screens.open(DontPay)`.
  6. `report(CALL_SOS)` kèm số, thời lượng, các app đã mở trong lúc gọi.

### 5.2. Hai quy tắc (code thuần, có unit test)

- `BurstRule`: cùng một số gọi từ 3 lần trở lên trong 10 phút → `report(CALL_BURST)` và `callFamily()`.
- `ComboRule`: đang gọi với số lạ quá `comboMinSeconds` (mặc định 300, bản demo chỉnh được xuống 30 trong Cài đặt) và trong lúc gọi có mở app thuộc nhóm ngân hàng (Agribank, Vietcombank, BIDV, MB, VPBank, ACB, Techcombank, TPBank) hoặc điều khiển từ xa (AnyDesk, TeamViewer, RustDesk) → `report(COMBO_RISK)`. Đọc app đang mở bằng `UsageStatsManager`, kiểm tra mỗi 5 giây khi đang gọi.

Xong khi, trên máy ảo:
- `adb emu gsm call 0911222333` (số lạ) → hiện lớp nổi; bấm nút → cuộc gọi bị ngắt, máy gọi số của con, màn "Đừng chuyển tiền" hiện, Telegram nhận tin.
- Số trong danh sách đen bị từ chối tự động, có tin `CALL_BLOCKED`.
- Gọi 3 lần liên tiếp cùng một số → có `CALL_BURST`.
- Unit test `BurstRule`, `ComboRule` qua.

## 6. Người 3: chặn link và quét (`shield/`)

- `DnsVpnService`:
  - Chỉ đi qua VPN các gói DNS (route tới địa chỉ DNS ảo, cổng 53). Gói khác không đi vào VPN.
  - Domain bị chặn (`isBlocked`, so cả domain cha) → trả `0.0.0.0`, hiện thông báo mở `Screens.open(Link, domain)`, `report(LINK_BLOCKED)`. Không báo lặp cùng domain trong 1 phút.
  - Domain còn lại → chuyển tiếp tới DNS thật (8.8.8.8) qua socket đã `protect()`.
  - Chặn các domain DNS-over-HTTPS phổ biến (`dns.google`, `cloudflare-dns.com`, `one.one.one.one`, `dns.quad9.net`) để Chrome quay về DNS thường.
- `BlocklistImpl : Blocklist`: `assets/shield/blocklist.txt` (domain demo cộng nguồn mở) cộng phần cập nhật từ `GET /blocklist`, lưu trong `HashSet`. Có thêm nhóm số điện thoại đen trong `assets/shield/phones.txt`.
- `RuleEngine`: đọc `assets/shield/rules_vn.json` (có trường `version`). Luật gồm từ khóa (ví dụ "phạt nguội", "khóa sim", "chuẩn hóa thông tin", "VNeID mức 2", "hoàn thuế"), link kết thúc `.apk`, domain nhái (chứa `gov`, `vneid`, `dichvucong` nhưng không thuộc `.gov.vn`), punycode, domain trong danh sách đen. Mỗi luật có điểm; tổng từ 60 trở lên là lừa đảo.
- `NotifScanner`: đọc thông báo từ app Tin nhắn, Zalo (`com.zing.zalo`), Messenger (`com.facebook.orca`). Tách link; link rút gọn (bit.ly, tinyurl, t.ly, shorturl.at, s.id) gọi `Backend.checkUrl`. Vượt ngưỡng → `report(MSG_SCAM)` với `url` và tên luật, không kèm nội dung tin.
- Cuộc gọi Zalo: thấy thông báo cuộc gọi đến của Zalo → mở `Screens.open(Zalo)`. Màn này có sẵn nút "GỌI CON", Người 1 nối nút với `Services.call.callFamily`.
- `ApkWatcher`: `PACKAGE_ADDED` → `getInstallSourceInfo()`. Nguồn khác `com.android.vending` và app xin một trong các quyền `RECEIVE_SMS`, `READ_SMS`, `SYSTEM_ALERT_WINDOW`, `BIND_ACCESSIBILITY_SERVICE`, `BIND_DEVICE_ADMIN` → `report(APK_RISK, DANGER)` và `Screens.open(Apk)`.
- Kiểm tra trợ năng: mỗi 15 phút (WorkManager) đọc `AccessibilityManager.getEnabledAccessibilityServiceList()`, có service mới so với lần trước → `report(A11Y_ENABLED)`.

Xong khi, trên máy ảo:
- Bật VPN, mở Chrome vào domain demo → không vào được, có thông báo và màn "Đã chặn link".
- `adb emu sms send 0909 "Ban bi phat nguoi, nop tai https://vneid-gov.com"` → có cảnh báo `MSG_SCAM`.
- `adb install` APK test xin `RECEIVE_SMS` → báo đỏ.
- Cả 3 trường hợp có tin Telegram. Unit test `RuleEngine` và so khớp domain qua.

## 7. Người 4: backend (`backend/`)

- Python 3.11, FastAPI, SQLite (SQLAlchemy hoặc `sqlite3`), `python-telegram-bot` (chế độ polling, chạy chung process qua lifespan).
- Cấu hình qua `.env`: `TELEGRAM_BOT_TOKEN`, `HEARTBEAT_TIMEOUT_SEC` (mặc định 180). Có `.env.example`, không commit `.env`.
- Bảng: `devices(id, pair_code, last_seen)`, `links(device_id, chat_id, child_name)`, `events(...)`, `blocklist(domain, version, removed)`.
- Bot: `/start <mã>` ghép `chat_id` với máy có mã đó; `/baocao` trả báo cáo tuần.
- `POST /events`: lưu, gửi tin Telegram. Mẫu tin: biểu tượng theo mức độ (🔴 DANGER, 🟠 WARN, 🔵 INFO), dòng tiêu đề, giờ, số hoặc link, một câu gợi ý việc con nên làm (ví dụ "Gọi ngay cho bố/mẹ, dặn không chuyển tiền").
- `POST /check-url`: đi theo redirect tối đa 5 bước, timeout 5 giây, chỉ dùng `HEAD`/`GET` không tải nội dung lớn; đối chiếu domain cuối với danh sách đen.
- Job heartbeat: chạy mỗi 30 giây, máy đã ghép mà im quá `HEARTBEAT_TIMEOUT_SEC` → gửi "Máy của bố/mẹ mất kết nối, có thể app đã bị gỡ hoặc tắt" (một lần, gửi lại khi máy có tín hiệu rồi mất lần nữa).
- `scripts/fetch_blocklist.py`: gộp `seed.txt` (domain demo) với nguồn mở (danh sách của chongluadao trên GitHub, OpenPhish feed), chuẩn hóa về chữ thường, bỏ `www.`, loại trùng, tăng `version`. Nguồn nào lỗi thì bỏ qua và ghi log.
- Chạy: `uvicorn app.main:app --host 0.0.0.0 --port 8000`. Test máy thật thì mở ra ngoài bằng `cloudflared` hoặc `ngrok` và đổi `BACKEND_URL`.
- `README.md` trong `backend/`: tạo bot với BotFather, điền token, chạy, các lệnh `curl` mẫu.

Xong khi: `pytest` qua (pair, events, check-url với redirect giả, blocklist delta, heartbeat timeout); chạy các `curl` mẫu thì Telegram nhận đủ tin; dừng heartbeat 3 phút thì có tin mất kết nối.

## 8. Xử lý lỗi

- Mất mạng: `AlertSender` lưu sự kiện vào hàng đợi trên máy, WorkManager gửi lại khi có mạng. Không mất cảnh báo, không crash.
- Thiếu quyền: tính năng đó tự tắt, ghi log, màn Cài đặt hiện "Chưa bật". Mọi lời gọi API cần quyền đều kiểm tra quyền trước hoặc bắt `SecurityException`.
- `endCall()` trả `false`: vẫn gọi con và báo con, ghi rõ trong sự kiện "không ngắt được cuộc gọi".
- Backend lỗi khi mở link rút gọn: coi như chưa biết, chấm điểm theo phần còn lại của tin.
- Người thân thứ nhất chưa cài: gọi thẳng người thứ hai; danh sách rỗng thì chỉ báo Telegram và hiện màn "Đừng chuyển tiền".

## 9. Test

- Unit test cho code thuần: `RuleEngine`, so khớp domain, `BurstRule`, `ComboRule`, hàng đợi của `AlertSender`, toàn bộ backend.
- Phần dùng API hệ thống test theo mục "Xong khi" bằng lệnh `adb` trên máy ảo.
- Cuối ngày 2: Người 1 chạy 4 luồng ở mục 1 trên máy ảo, sau đó trên máy thật, theo danh sách test trên máy thật ở mục 3.9 của tài liệu kế hoạch (phần nào làm được).

## 10. Lịch

| Thời gian | Việc |
|---|---|
| Ngày 1, 2 giờ đầu | Người 1 push khung chung. Người 4 viết `API.md` rồi dựng backend. Người 2, 3 đọc plan, chuẩn bị máy ảo, APK test, file assets |
| Ngày 1 chiều đến ngày 2 trưa | 4 người làm song song trên nhánh riêng |
| Ngày 2 chiều | Mở PR, Người 1 gộp, build APK, test, sửa lỗi, gắn tag `v0.1-demo` |
