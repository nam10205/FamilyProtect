# FamilyProtect — Product Differentiation, Architecture & Innovation Plan

**Phiên bản tài liệu:** 1.0 (hậu Release Hardening Tracks A–D)  
**Nhánh làm việc:** `feat/ux-ui-redesign-and-fixes`  
**Đối chiếu nền tảng hiện tại:** [RELEASE_HARDENING_ARCHITECTURE.md](file:///Users/buivan/Documents/nexus/FamilyProtect/docs/RELEASE_HARDENING_ARCHITECTURE.md) · [API.md](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/API.md) · [FamilyProtect-Bao-Cao-San-Pham.docx](file:///Users/buivan/Documents/nexus/docs/design/FamilyProtect-Bao-Cao-San-Pham.docx) · [Nhận xét về FamilyCare v2.docx](file:///Users/buivan/Documents/nexus/docs/Nh%E1%BA%ADn%20x%C3%A9t%20v%E1%BB%81%20FamilyCare%20v2.docx)

---

## 1. Executive Critique & Positioning Verdict (Phân tích phản biện & Định vị lại)

### 1.1. Đánh giá thẳng thực trạng hiện tại của FamilyProtect

Sau đợt Release Hardening, FamilyProtect đã có nền tảng kỹ thuật nghiêm túc hơn hẳn một bản demo/prototype đồ án thông thường:
- **Android (`:app:testDebugUnitTest`):** `51` suites, `227/227` tests **PASSED**, biên dịch sạch cả 3 biến thể `debug`, `staging`, `release` (R8 + `lintVitalRelease`, tắt OTP giả/cleartext HTTP/demo mode ở `release`).
- **VietnameseRiskEngine (`VietnameseRiskHeldOutEvalTest`):** `Macro-F1 = 0.900`, `Precision = 0.857`, `Recall = 0.947`, `FPR = 0.143`, `Explanation Accuracy = 0.944`, `Abstention/Partial Rate = 0.100`, độ trễ `p50 = 0.145ms / p95 = 0.239ms` trên `40` mẫu held-out tách biệt.
- **RiskSessionEngine (`RiskSessionCorrelationBenchmarkTest`):** Đạt `Precision = 1.000`, `Recall = 1.000`, `MisMergeRate = 0.000` (so với `1.000` ở baseline trùng thời điểm) trong benchmark `16` phiên mô phỏng.
- **Backend (`pytest -v`):** `59/60 PASSED` (test còn lại fail do môi trường build thiếu `python-telegram-bot`).

Tuy nhiên, đối chiếu với yêu cầu đồ án/cuộc thi sản phẩm và thị trường tháng 12/2026:
1. **Tính mới theo chức năng đơn lẻ (*Feature Novelty*) chưa đủ mạnh:** Kiểm tra URL, QR/VietQR, OCR tin nhắn, tra cứu SĐT, chặn DNS, hay thậm chí "gọi người thân / từ bí mật / hỏi ý kiến trước khi chuyển tiền" đều đã xuất hiện trên **Truecaller Family Protection**, **Trend Micro ScamCheck**, **ScamShield**, **nTrust**, **AskFirst Family**, **PonchoGuard** và **Double Check**.
2. **Định vị hiện tại bị dàn trải:** Ôm đồng thời "kiểm tra đa công cụ + diệt virus nhẹ + gia cố + lịch sử + bảo vệ gia đình" khiến sản phẩm phải đối đầu trực diện cả những ứng dụng có dữ liệu cộng đồng/nhà nước khổng lồ (**nTrust**, **ScamShield**) lẫn quyền hệ điều hành/ngân hàng (**Android native scam protection**, **SIMO**).
3. **Bằng chứng thực nghiệm chưa đủ để bảo vệ lợi thế cạnh tranh:** `40` mẫu held-out và `16` phiên mô phỏng mới chứng minh *tính đúng của logic*, chưa chứng minh hiệu quả cải thiện **quyết định an toàn của người lớn tuổi** so với cảnh báo thông thường hoặc đối thủ.
4. **Ràng buộc thực tế (Blocker Gate):** Connected Family Mode hiện đang **NO-GO** vì thiếu kiểm thử E2E với `python-telegram-bot` thật, chưa có cổng Auth/OTP thật cho bản release, chưa chạy trên hạ tầng HTTPS production và chưa kiểm thử thực địa trên phần cứng thật (Camera/OCR, TalkBack, TTS, GSM call + banking app).

### 1.2. Định vị đề xuất & Điểm phản biện kỹ thuật bắt buộc

Chuyển định vị từ **Scam Detection App** (*"Tin nhắn/link này có phải lừa đảo không?"*) sang:

> **Family Decision Protection** — *"Khi chưa chắc chắn, hãy xác minh cùng người thân."*  
> Giúp người lớn tuổi tại Việt Nam và người thân **kiểm chứng đúng đối tượng, đúng mục đích yêu cầu, và đúng kênh nhận tiền/chính thức** ngay trước thời điểm ra quyết định có thể gây thiệt hại, mà **không cần giám sát đời tư** và vẫn hoạt động có giá trị kể cả khi thiếu dữ liệu hoặc mất Internet.

**Ba điểm phản biện kỹ thuật bổ sung (không được bỏ qua trước khi code tính năng mới):**

1. **Gate 0 là điều kiện tiên quyết:** Không thể xây **Collaborative Verification** (chỉ đạo con cái xác minh chéo) lên một Connected Family Mode còn đang `NO-GO`. Phải đóng xong blocker `python-telegram-bot` + HTTPS staging + luồng Auth thực tế + E2E Telegram thật ở Phase 0 trước khi mở UI mới.
2. **Tuân thủ cảnh báo của giảng viên về câu hỏi bí mật ([Nhận xét về FamilyCare v2.docx](file:///Users/buivan/Documents/nexus/docs/Nh%E1%BA%ADn%20x%C3%A9t%20v%E1%BB%81%20FamilyCare%20v2.docx)):** Giảng viên đã chỉ rõ *"việc qua Tele lấy câu hỏi bảo mật vẫn rất lấn cấn"*. Vì vậy, câu hỏi/từ xác minh gia đình **tuyệt đối không gửi hoặc lưu trên Telegram/server** — phải lưu cục bộ trên máy (mã hóa bằng Android Keystore / `EncryptedSharedPreferences` hoặc file cục bộ không xuất ra ngoài), và trả lời đúng từ bí mật **không bao giờ** được xem là bằng chứng xác thực danh tính độc lập.
3. **Ranh giới Google Play Policy & Stalkerware:** Mọi mở rộng của **Contextual Intervention** không được xin thêm quyền nhạy cảm (tránh lạm dụng `AccessibilityService`, không đọc `READ_SMS` hay `READ_CALL_LOG`, không thêm cơ chế điều khiển/ngắt cuộc gọi từ xa hay theo dõi ngầm như Truecaller/stalkerware). Giữ triết lý **Local-first · Explicit User Action · Zero Covert Tracking**.

---

## 2. Competitive Gap Analysis (Đối chiếu đối thủ & Hệ điều hành/Ngân hàng)

| Nhóm / Sản phẩm | Năng lực nổi bật (tới 12/2026) | Khoảng trống so với bài toán gia đình VN | Chiến lược của FamilyProtect |
|---|---|---|---|
| **Truecaller Family Protection** | CSĐL số rác lớn, nhận diện cuộc gọi, cảnh báo/kết thúc cuộc gọi từ xa | Trọng tâm là Caller ID & chặn cuộc gọi từ xa; chưa tách *Identity / Intent / Recipient* cho tin nhắn Zalo/chuyển khoản người thân | **Không** chạy đua Caller ID hay remote call termination; tập trung xác minh có cấu trúc quanh UC2 |
| **Trend Micro ScamCheck** | Kiểm tra đa phương thức, Scam Radar, Family Circle | Mạnh phát hiện lừa đảo tổng quát, chưa tối ưu bản địa hóa sâu tình huống người cao tuổi VN (VietQR, VNeID, BHXH, sinh trắc học) & thiếu quy trình xác minh chéo từng phần | Giữ phát hiện tiếng Việt tại máy làm *tín hiệu đầu vào*, chuyển trọng tâm sang **Adaptive Verification & Intervention** |
| **ScamShield / nTrust** | Tra cứu miễn phí URL/SĐT/STK/QR/APK với dữ liệu cơ quan chức năng & cộng đồng | Có lợi thế tuyệt đối về blacklist/tra cứu. Tuy nhiên khi SĐT/URL/STK **mới tạo, chưa bị báo cáo**, công cụ tra cứu dễ dừng ở *"chưa ghi nhận dấu hiệu"* | **Không** đối đầu quy mô CSĐL; tập trung giải quyết chính *"vùng xám khi chưa đủ bằng chứng"* bằng quy trình xác minh độc lập |
| **AskFirst Family** | Định vị bảo vệ bố mẹ/ông bà, hỗ trợ tiếng Việt, từ bí mật, nhờ hỗ trợ & hướng dẫn sau sự cố | Rất gần định vị tổng thể — cho thấy không thể nhận *"bảo vệ người lớn tuổi + từ bí mật + hỏi con"* là ý tưởng độc quyền | Dịch chuyển trọng tâm novelty sang **Adaptive Situation Verification**, **Risk Session + Intervention Policy**, và kiểm chứng thực nghiệm |
| **PonchoGuard (Cosign) / Double Check** | Hỏi gia đình trước khi chuyển tiền (Cosign), hướng dẫn từng bước & hạn chế theo dõi | Nặng về *"gửi nhờ xem rồi trả lời"* đơn tuyến; chưa quản lý rõ thông tin nào đã xác minh vs chưa xác minh, chưa có fallback xác minh chéo khi 1 người không liên lạc được | Nâng cấp `UC8` từ *Sent/Acknowledged* thành **Structured Cross-Verification** có trạng thái bằng chứng & người hỗ trợ dự phòng |
| **Android OS & Ngân hàng VN (SIMO)** | Android cảnh báo mở app ngân hàng khi đang gọi + chia sẻ màn hình; ngân hàng tích hợp SIMO + thời gian chờ | OS/Ngân hàng chỉ thấy tại thời điểm cuối (khi sắp chuyển tiền hoặc đang gọi + mở app) và **không biết ngữ cảnh gia đình** (con đang du học, đổi số thật hay giả, ai là người thân tin cậy để hỏi chéo) | Đóng vai trò **lớp xác minh gia đình trước khi giao dịch**; **không** giả làm cổng duyệt giao dịch ngân hàng |

### Phân loại tính năng theo năng lực cạnh tranh

- **Table-stakes (Cơ bản phải có, KHÔNG dùng làm luận điểm khác biệt chính):** Kiểm tra URL (`UrlReputationChecker`), Quét QR/VietQR (`QrPayloadAnalyzer`), OCR tin nhắn (`ScreenshotOcr`), Kiểm tra SĐT (`checkPhoneNumber`), Chặn DNS (`DnsVpnService`), Gia cố điện thoại (`DeviceSafetyCheckup`), Nhật ký/Báo cáo tuần (`ActivityCenterScreens`), Từ bí mật đơn lẻ.
- **High-Potential Differentiators (Đầu tư sâu làm trụ cột sản phẩm & nghiên cứu):**
  1. **Adaptive Family Verification Engine** — Xác minh thích ứng theo tình huống, tách **Identity / Intent / Recipient / Official Channel / Cross-Verification**, theo dõi rõ dữ liệu *đã xác minh* vs *chưa kiểm chứng*.
  2. **Contextual Risk Session + Adaptive Intervention Engine** — Tách bài toán ước lượng nguy cơ \(r_t\) khỏi chính sách chọn can thiệp \(a_t = \pi(r_t, u_t, c_t)\), chống gộp nhầm sự kiện trùng thời điểm (`MisMergeRate = 0%`) và giảm gián đoạn sai.
  3. **Collaborative Cross-Verification** — Nâng cấp luồng nhờ hỗ trợ (`UC8`) từ *"Đã xác nhận xem"* thành phản hồi xác minh có cấu trúc kèm cơ chế *Fallback Supporter* (hỏi chéo người thứ hai khi người thứ nhất không nghe máy).
  4. **Trusted Verification Directory (VN)** — Danh mục kênh xác minh chính thức (Ngân hàng, DVCQG, VNeID, BHXH, EVN, 113) có nguồn trích dẫn và ngày kiểm định, xử lý trực diện kịch bản lừa đảo sinh trắc học/APK tại Việt Nam.

---

## 3. Phân khúc mục tiêu & Giá trị cốt lõi (Value Proposition)

- **Nhóm được bảo vệ:** Bố mẹ / ông bà dùng smartphone Android, Zalo, SMS và ngân hàng số — cần trải nghiệm bình thường, cỡ chữ lớn, đọc thành tiếng, ít thao tác nhập liệu và **không có cảm giác bị giám sát**.
- **Nhóm quyết định cài đặt & đồng hành:** Con cái sống xa bố mẹ — muốn nhận hỗ trợ khi bố mẹ chủ động gửi hoặc gặp tình huống rủi ro cao được cho phép, **không muốn đọc trộm tin nhắn hay theo dõi lịch sử điện thoại bố mẹ**.
- **Thông điệp cốt lõi:** *"FamilyProtect không cố thay bạn kết luận mọi cuộc gọi hay tin nhắn đều là lừa đảo; khi chưa đủ chắc chắn, FamilyProtect giúp bạn và người thân xác minh đúng thứ cần kiểm tra trước khi chuyển tiền hoặc cài ứng dụng."*

---

## 4. Chốt phạm vi: Nên triển khai vs Tạm hoãn vs Loại bỏ

| Hạng mục | Khác biệt | Giá trị UX | Độ phức tạp | Quyết định |
|---|---|---|---|---|
| **Gate 0: Đóng 5 Release Blockers Connected Mode** | Điều kiện bắt buộc | Bắt buộc | Trung bình | **BẮT BUỘC LÀM TRƯỚC** |
| **Adaptive Family Verification Engine (UC2 + UC1/3/4)** | Rất cao | Rất cao | Trung bình | **ƯU TIÊN 1** |
| **Trusted Verification Directory (Danh mục chính thức VN)** | Trung bình | Rất cao | Thấp–TB | **ƯU TIÊN 1 (kèm P1)** |
| **Collaborative Verification (Nâng cấp UC8 + Fallback Supporter)** | Cao | Rất cao | Trung bình–Cao | **ƯU TIÊN 2** |
| **Adaptive Intervention Engine (Tách \(r_t\) và \(a_t\))** | Cao | Rất cao | Trung bình | **ƯU TIÊN 3** |
| **Evaluation Suite 3 phần (250+ mẫu, 4-arm A/B/C/D, đối thủ)** | Chứng minh novelty | Cốt lõi đồ án | Trung bình–Cao | **ƯU TIÊN 4** |
| **Trải nghiệm người hỗ trợ trực tiếp trong app (2 vai trò)** | Trung bình | Cao | Cao | **TẠM HOÃN** (chỉ mở rộng sau khi Telegram E2E ổn định) |
| Nhập liệu giọng nói (Voice Check tối ưu hơn) | Thấp–TB | Cao | Trung bình | **SAU** |
| Nhận diện Deepfake giọng nói | Có tiềm năng | Cao | Rất cao | **KHÔNG ƯU TIÊN** (rủi ro dữ liệu & audio Android) |
| Chatbot AI hỏi đáp chống lừa đảo | Thấp | Trung bình | Trung bình | **LOẠI BỎ** (rườm rà cho người già) |
| Tự xây CSĐL triệu SĐT lừa đảo / Theo dõi đa thiết bị (`UC5`) | Thấp | Thấp–Không rõ | Rất cao | **LOẠI BỎ** (đối đầu trực diện nTrust/Truecaller; trái nhận xét thầy về `UC5`) |

---

## 5. Technical Specifications, Architecture & State Machines

### 5.1. Kiến trúc hợp nhất 4 Engine trên 4 Tab hiện có

Không thêm tab thứ 5, giữ nguyên `Trang chủ — Kiểm tra — Gia đình — Hoạt động`. Toàn bộ năng lực mới gắn trực tiếp vào luồng hiện tại:

```mermaid
flowchart TD
    IN["Tín hiệu đầu vào: Tin nhắn / Ảnh OCR / URL / QR-VietQR / Cuộc gọi / Ngữ cảnh"] --> RE["1. VietnameseRiskEngine + UrlReputationChecker + QrPayloadAnalyzer"]
    IN --> SE["2. RiskSessionEngine (Tương quan có bằng chứng, MisMerge=0)"]

    RE -->|"r_t, AnalysisStatus, ScenarioType, Claims"| IE["3. AdaptiveInterventionEngine: a_t = pi(r_t, u_t, c_t)"]
    SE -->|"SessionState, ActiveCall, BankAppContext"| IE

    IE -->|"Nhắc nhẹ / Xin thêm ngữ cảnh"| CHECK_UI["Tab Kiểm tra & CheckResultView"]
    IE -->|"Mở xác minh thích ứng"| AVE["4. AdaptiveVerificationEngine (Identity / Intent / Recipient / Official / Cross)"]
    IE -->|"Khẩn cấp đã thiệt hại"| INC["Màn Xử lý sự cố (BankHotlines + 113)"]

    AVE -->|"Gọi số tin cậy"| DIAL["TrustedContactDialUseCase (contactId + version check)"]
    AVE -->|"Kênh tổ chức chính thức"| DIR["TrustedVerificationDirectory (Nguồn kiểm chứng + Ngày cập nhật)"]
    AVE -->|"Không liên hệ được / Cần hỏi chéo"| CV["CollaborativeVerification (SupportRequestRepository + Structured TG Response + Fallback)"]

    DIR --> SEC["PrivacyPolicyEngine (Local-first, Keystore-encrypted secret, Consent Version)"]
    CV --> SEC
```

---

### 5.2. Đặc tả 1 — Adaptive Verification Engine

Mở rộng từ luồng xác minh đơn giản (`chọn người thân → gọi số đã lưu`) trong [WarmScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/WarmScreens.kt) (`VerifyScreen`) thành bộ máy phân tích tình huống và theo dõi bằng chứng từng phần:

#### A. Bảng định tuyến chiến lược theo tình huống

| Tình huống suy ra | Các đối tượng cần xác minh (`VerificationCheckItem`) | Kênh độc lập đề xuất | Phương án dự phòng (`Fallback`) |
|---|---|---|---|
| **Nghi giả danh người thân (`FAMILY_IMPERSONATION`)** | 1. **Identity:** Có đúng người thân nhắn/gọi không?<br>2. **Intent:** Có đúng họ đang cần khoản tiền/yêu cầu đó không?<br>3. **Recipient:** Tên & STK nhận (nếu là tài khoản bên thứ 3) có khớp không? | Gọi lại qua [TrustedContactDialUseCase.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/TrustedContactDialUseCase.kt) (`contactId`) + câu hỏi xác minh lưu cục bộ | Gửi **Cross-Verification** tới người thân khác đã liên kết; tạm dừng mọi giao dịch nếu `UNREACHABLE` |
| **Giả danh công an / cơ quan nhà nước (`AUTHORITY_PRESSURE`)** | 1. **Official Channel:** Cơ quan có làm việc/yêu cầu chuyển tiền hoặc kết bạn Zalo không?<br>2. **Cross-Verification:** Nhờ con/cháu kiểm chứng thông báo | Hướng tới Công an xã/phường trực tiếp, số `113`, hoặc [TrustedVerificationDirectory] (`bocongan.gov.vn`, `dichvucong.gov.vn`) | Gửi tóm tắt nhờ người hỗ trợ xem và khẳng định nguyên tắc: không cơ quan nào bắt chuyển tiền/cài APK qua điện thoại |
| **Giả danh ngân hàng / sinh trắc học (`BANK_BIOMETRIC_OR_CREDENTIAL`)** | 1. **Official Channel:** App ngân hàng chính thức trên máy có hiện thông báo tương tự không?<br>2. **Recipient/Link:** Tên miền có nằm trong `OFFICIAL_SAFE_DOMAINS` không? | Mở trực tiếp app ngân hàng từ màn hình chính hoặc gọi tổng đài trong `TrustedVerificationDirectory` | Nhờ con/cháu kiểm tra trước khi bấm; ra quầy giao dịch nếu cần làm sinh trắc học |
| **Yêu cầu chuyển tiền / VietQR (`MONEY_OR_VIETQR`)** | 1. **Intent:** Lý do chuyển tiền có thật không?<br>2. **Recipient:** Tên chủ tài khoản trong VietQR / yêu cầu có khớp người được nhắc không? | Kết hợp `QrPayloadAnalyzer` (hiển thị tên/số tiền/nội dung QR) + `Intent` & `Recipient` checklist + gọi xác nhận qua số cũ | Nhờ người thân xác minh chéo qua `CollaborativeVerification` |
| **Yêu cầu cài APK / phần mềm (`EXTERNAL_APP_INSTALL`)** | 1. **Official Channel:** Ứng dụng có trên Google Play (CH Play) bởi nhà phát hành chính thức không? | Đối chiếu nguồn chính thức (`vneid.gov.vn`, app ngân hàng CH Play); không cài file `.apk` ngoài luồng | Nếu đã lỡ cài → chuyển ngay `LostMoneyScreen` (tắt mạng, giữ điện thoại liên lạc, gỡ app / đổi mật khẩu từ máy sạch) |

#### B. Data Model (Kotlin — `core/verification/AdaptiveVerificationModels.kt`)

```kotlin
enum class VerificationDimension {
    IDENTITY,          // Người yêu cầu có đúng là người đó không
    INTENT,            // Người đó có thực sự đưa ra yêu cầu này không
    RECIPIENT,         // Tài khoản / người nhận tiền có đúng mục tiêu không
    OFFICIAL_CHANNEL,  // Đã kiểm chứng qua kênh chính thức độc lập chưa
    CROSS_VERIFICATION // Đã hỏi chéo người thân thứ hai chưa
}

enum class EvidenceStatus {
    UNVERIFIED,               // Chưa kiểm chứng
    USER_REPORTED_CONTACTED,  // Người dùng báo đã gọi qua số đã lưu (khác với đã gọi xong)
    INDEPENDENTLY_CONFIRMED,  // Người dùng tự xác nhận đã đối chiếu độc lập từng hạng mục
    CONTRADICTED,             // Có mâu thuẫn / đối phương xác nhận KHÔNG có yêu cầu
    UNREACHABLE,              // Không liên lạc được — phải tạm dừng hoặc hỏi chéo
}

enum class VerificationCaseState {
    OPEN,
    DIRECT_CHECK,
    CROSS_VERIFY,
    RESOLVED_LIKELY_SCAM,
    RESOLVED_USER_CONFIRMED_STOP,
    RESOLVED_USER_PROCEEDING_AFTER_CHECK, // Phản ánh quyền tự quyết của user sau khi tự kiểm chứng đủ, KHÔNG phải app cấp phép
    UNRESOLVED_HOLD_ACTION,
    INCIDENT_ESCALATED,
}
```

#### C. State Machine (Adaptive Verification Case)

```mermaid
stateDiagram-v2
    [*] --> OPEN: "Tạo từ CheckResult / RiskSession / Verify"
    OPEN --> DIRECT_CHECK: "Chọn chiến lược theo ScenarioType"
    DIRECT_CHECK --> RESOLVED_LIKELY_SCAM: "CONTRADICTED (xác nhận giả mạo)"
    DIRECT_CHECK --> CROSS_VERIFY: "UNREACHABLE hoặc chưa đủ bằng chứng (Intent/Recipient còn UNVERIFIED)"
    DIRECT_CHECK --> RESOLVED_USER_PROCEEDING_AFTER_CHECK: "Mọi dimension trọng yếu != UNVERIFIED & user tự xác nhận"
    DIRECT_CHECK --> INCIDENT_ESCALATED: "Phát hiện đã chuyển tiền / cài APK"

    CROSS_VERIFY --> RESOLVED_LIKELY_SCAM: "Supporter phản hồi CONTRADICTED / FAKE"
    CROSS_VERIFY --> UNRESOLVED_HOLD_ACTION: "Hết TTL / Supporter chưa kiểm chứng được"
    CROSS_VERIFY --> RESOLVED_USER_CONFIRMED_STOP: "User quyết định dừng không làm theo"
    CROSS_VERIFY --> INCIDENT_ESCALATED: "Đã phát sinh thiệt hại"
```

#### D. Ràng buộc bảo mật & nghiệp vụ bắt buộc (Guardrails)
- **Không tự kết luận sau `ACTION_DIAL`:** [TrustedContactDialUseCase.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/TrustedContactDialUseCase.kt) chỉ chuyển trạng thái tối đa về chờ user tự đánh dấu kết quả cuộc gọi, không bao giờ tự chuyển sang `INDEPENDENTLY_CONFIRMED`.
- **Không có nút "Cho phép chuyển tiền":** Mọi trạng thái kết thúc tích cực chỉ ghi nhận *"Bạn đã hoàn tất các bước tự kiểm chứng"* — app không truy cập ngân hàng và không cấp phép giao dịch.
- **Lưu câu hỏi bí mật cục bộ có mã hóa:** Chuyển `secretQuestion` khỏi file JSON plaintext (hoặc mã hóa trường nhạy cảm qua Android Keystore AEAD) và **tuyệt đối không gửi sang backend hay Telegram**.

---

### 5.3. Đặc tả 2 — Collaborative Verification (Nâng cấp UC8 Support Request Engine)

Kế thừa trọn vẹn máy trạng thái 12 trạng thái đã hardened (`DRAFT → QUEUED → ACCEPTED → SENDING → SENT → ACKNOWLEDGED / RETRYABLE_FAILED / DELIVERY_UNKNOWN / CANCEL_PENDING / CANCELLED / FAILED / EXPIRED`), nâng cấp thêm tầng **Collaborative Verification** (phân biệt rõ *đã xem*, *phản hồi khuyên dừng*, *đã kiểm chứng chéo*, và *chưa kiểm chứng được*):

1. **Mở rộng contract `SupportRequest` / Backend DTO (backward-compatible với trường optional):**
   - `requestKind`: `"ALERT_SUMMARY" | "CROSS_VERIFICATION"`
   - `verificationDimensions`: danh sách các mục còn thiếu (ví dụ `["IDENTITY", "RECIPIENT"]`)
   - `supporterResponseCode`:
     - `"HOLD_CALLING_NOW"` — *"Mẹ dừng lại, con sẽ gọi lại ngay"*
     - `"CONFIRMED_FAKE"` — *"Con đã hỏi chéo người liên quan và xác nhận KHÔNG có yêu cầu này"*
     - `"COULD_NOT_VERIFY_WAIT"` — *"Con chưa kiểm chứng được, bố/mẹ tuyệt đối chờ thêm"*
     - `"CALL_OFFICIAL_CHANNEL"` — *"Hãy gọi tổng đài chính thức / ra quầy"*
   - `supporterRespondedAt`, `supporterNote` *(đi qua `privacy.redact_sensitive_text`, tối đa 140 ký tự)*
   - `fallbackLinkId` *(tùy chọn: ID người hỗ trợ dự phòng thuộc `links` đang `ACTIVE` của chính thiết bị đó)*
   - **Cấm tuyệt đối:** Không tạo mã phản hồi kiểu `"SAFE_TO_PAY"` hay `"APPROVE_TRANSFER"`.

2. **Cơ chế Escalation / Fallback Supporter:**
   - Khi yêu cầu gửi tới `recipientLinkId` (ví dụ Minh) vẫn chưa có `supporterResponseCode` sau ngưỡng chờ cấu hình (ví dụ `180s`) hoặc trả `COULD_NOT_VERIFY_WAIT`, UI trên máy bố mẹ cho phép gửi tiếp tới **1 `SupporterLinkDto` dự phòng** (ví dụ Lan) — **chỉ khi user chủ động bấm chọn 1 người**, vẫn giữ quy tắc **cấm broadcast hàng loạt**.

3. **Cập nhật Telegram Bot ([bot.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/bot.py)):**
   - Mở rộng inline keyboard từ 1 nút `ack:<req_id>` thành 4 nút hành động rõ ràng (`resp:<req_id>:HOLD`, `resp:<req_id>:FAKE`, `resp:<req_id>:WAIT`, `resp:<req_id>:OFFICIAL`).
   - Toàn bộ callback đều đi qua cùng hàm kiểm tra `intended_chat == chat_id` và `ACTIVE` link + `share_help_requests == 1` tại [support_requests.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/support_requests.py) — chỉ **người nhận đích danh** mới ghi được phản hồi.

---

### 5.4. Đặc tả 3 — Adaptive Intervention Engine

Tách bài toán phát hiện rủi ro khỏi bài toán ra quyết định can thiệp dựa trên mô hình từ định hướng nghiên cứu:

$$r_t = f(e_1, e_2, \ldots, e_t), \qquad a_t = \pi(r_t, u_t, c_t)$$

Tái sử dụng **trực tiếp** đầu ra từ `VietnameseRiskEngine`, `UrlReputationChecker` (`AnalysisStatus` + `checksUnavailable`), và `RiskSessionEngine` (`SessionDecision`, `corroboratedByRiskyMessage`) để tính bộ đầu vào cho `AdaptiveInterventionEngine`:

| Thành phần đầu vào | Nguồn dữ liệu thực có trong codebase |
|---|---|
| `riskLevel` (\(r_t\)) | `ScamCheckResult.level` (`HIGH_RISK`, `NEEDS_VERIFICATION`, `INSUFFICIENT_INFO`, `NO_KNOWN_SIGN`, `ERROR`) |
| `uncertainty` (\(u_t\)) | `ScamCheckResult.analysisStatus` (`COMPLETE`, `PARTIAL`, `UNAVAILABLE`, `FAILED`) + `checksUnavailable` |
| `context` (\(c_t\)) | `ScenarioType`, `callActive`, `bankAppResumed`, `alreadyTakenDamage`, `hasTrustedContacts`, `hasActiveSupporter`, `online` |

#### Bảng chính sách can thiệp tất định (`Policy Table`)

| Trạng thái tổng hợp \((r_t, u_t, c_t)\) | Hành động can thiệp (\(a_t\)) | Lý do & Giá trị khác biệt |
|---|---|---|
| Đã chuyển tiền / đã cài APK + bật quyền | `OPEN_INCIDENT_RESPONSE` | Đưa thẳng vào [LostMoneyScreen](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/AlertScreens.kt) + hotline ngân hàng + `113` |
| `INSUFFICIENT_INFO` hoặc `PARTIAL` (text cắt ngắn / URL-only) + chưa có dấu hiệu mạnh | `REQUEST_MORE_CONTEXT` | Không báo "An toàn" hay báo đỏ oan; yêu cầu dán đủ nội dung hoặc chụp thêm màn hình |
| Tín hiệu đơn lẻ, bằng chứng thấp, **không** kèm yêu cầu chuyển tiền/OTP/cài app | `GENTLE_REMINDER` | Giảm làm phiền (`C_friction`) và giảm gián đoạn giả (`False Interruption Rate`) |
| Có yêu cầu tiền / OTP / đổi số khi nghi giả danh người thân | `LAUNCH_DIRECT_VERIFICATION` | Mở thẳng `VerificationCase` (tách Identity / Intent / Recipient) kèm `TrustedContactDialUseCase` |
| Đang xác minh trực tiếp nhưng `UNREACHABLE` + có người hỗ trợ liên kết | `LAUNCH_CROSS_VERIFICATION` | Đề xuất hỏi chéo người hỗ trợ đã liên kết qua `CollaborativeVerification` |
| Nghi giả mạo ngân hàng / sinh trắc học / công an / VNeID / cài APK | `OPEN_OFFICIAL_CHANNEL` | Đưa thẳng tới `TrustedVerificationDirectory` (kênh chính thức của tổ chức tương ứng) + cảnh báo tạm dừng |
| Đang có phiên cuộc gọi số lạ có bằng chứng tương quan + mở app ngân hàng (`RiskSessionEngine`) | `PAUSE_AND_VERIFY_IN_SESSION` | Can thiệp đúng thời điểm quyết định với lý do grounded; không ghép nếu lệch số điện thoại |

Hàm chi phí thực nghiệm phục vụ đánh giá ablation trong thesis:
$$\mathcal{J}(\pi) = \lambda_1 L_{\text{miss}} + \lambda_2 L_{\text{false}} + \lambda_3 C_{\text{friction}}$$
*(Cài đặt dưới dạng cấu hình trọng số thuần Kotlin trong `AdaptiveInterventionEngine` để chạy benchmark so sánh giữa nhiều phiên bản chính sách — không cần ML nặng hay reinforcement learning trên máy.)*

---

### 5.5. Đặc tả 4 — Trusted Verification Directory (`TrustedDirectory.kt`)

Phát triển từ [BankHotlines.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/BankHotlines.kt) (hiện mới có 6 ngân hàng + `113`) thành danh mục chuẩn hóa có nguồn kiểm chứng:
- **Các nhóm dữ liệu:** Ngân hàng phổ biến VN (`VCB`, `BIDV`, `Agribank`, `VietinBank`, `Techcombank`, `MB`, `ACB`, `VPBank`, `Sacombank`), Dịch vụ công & Định danh (`Cổng DVCQG`, `VNeID`), Cơ quan (`Công an 113`, `Tổng cục Thuế`, `BHXH VN`, `EVN`), Nhà mạng (`Viettel`, `VNPT`, `MobiFone`).
- **Schema bắt buộc cho mỗi mục:**
  - `id`, `category`, `displayName`
  - `officialHotline` (kèm cờ `isOfficialVerifiedSource`)
  - `officialDomains` (đồng bộ với `OFFICIAL_SAFE_DOMAINS` trong [VietnameseRiskEngine.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/risk/VietnameseRiskEngine.kt) và [urlcheck.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/urlcheck.py))
  - `officialAndroidPackages` (nếu có — giúp hướng dẫn mở app chính thức thay vì tải `.apk`)
  - `verificationRuleVi` *(ví dụ: "Ngân hàng KHÔNG bao giờ yêu cầu cập nhật sinh trắc học qua đường dẫn SMS/Zalo")*
  - `sourceUrl` + `lastVerifiedIsoDate` *(truy xuất nguồn công khai minh bạch; không bao giờ đánh giá "chính thức" chỉ dựa vào chuỗi tên giống tổ chức)*.

---

## 6. Bản đồ Tái sử dụng Codebase vs Thành phần Mới/Chỉnh sửa

| Trạng thái | Tệp / Module cụ thể | Vai trò trong kiến trúc mới |
|---|---|---|
| **Tái sử dụng nguyên trạng** | [VietnameseRiskEngine.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/risk/VietnameseRiskEngine.kt), [UrlReputationChecker.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/risk/UrlReputationChecker.kt), [QrPayloadAnalyzer.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/risk/QrPayloadAnalyzer.kt) | Nguồn tín hiệu đa phương thức (text, URL, VietQR/QR) kèm `AnalysisStatus` |
| **Tái sử dụng nguyên trạng** | [RiskSessionEngine.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/risk/RiskSessionEngine.kt) | Tương quan cuộc gọi + SMS + app ngân hàng với `MisMergeRate = 0.000` |
| **Tái sử dụng nguyên trạng** | [TrustedContactDialUseCase.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/TrustedContactDialUseCase.kt), [PrivacyPolicyEngine.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/PrivacyPolicyEngine.kt), [auth.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/auth.py) | Nền tảng quay số an toàn không fallback số cũ, lọc OTP/STK/URL, Bearer Auth |
| **Mở rộng tối thiểu** | [BankHotlines.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/BankHotlines.kt) | Mở rộng hoặc giữ tương thích sang `TrustedDirectory` có nguồn trích dẫn & ngày kiểm chứng |
| **Mở rộng tối thiểu** | [SupportRequestStore.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/SupportRequestStore.kt), [SupportRequestRepository.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/SupportRequestRepository.kt), [Backend.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/Backend.kt) | Thêm `requestKind`, `verificationTarget`, `supporterResponseCode`, `supporterNote`, `fallbackLinkId` |
| **Mở rộng tối thiểu** | [models.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/models.py), [db.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/db.py), [support_requests.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/support_requests.py), [bot.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/bot.py) | Migration cột `supporter_response_code`, `supporter_note`, `request_kind`; xử lý callback `resp:<req_id>:<code>` |
| **Mở rộng tối thiểu** | [FamilyStore.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/FamilyStore.kt) | Bảo vệ `secretQuestion` cục bộ bằng mã hóa Keystore thay vì JSON thô |
| **Nâng cấp UI tại chỗ** | [WarmScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/WarmScreens.kt) (`VerifyScreen` & `SupportRequestScreen`), [CheckHubScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/CheckHubScreens.kt) (`CheckResultView`), [ActivityCenterScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/ActivityCenterScreens.kt) | Hiển thị checklist *Identity / Intent / Recipient*, phản hồi có cấu trúc từ người hỗ trợ, và đường dẫn kênh chính thức (vẫn giữ nguyên 4 tab & art direction Warm Guardian) |
| **Tạo mới** | `core/verification/AdaptiveVerificationEngine.kt`, `core/verification/VerificationCaseStore.kt`, `core/verification/TrustedDirectory.kt`, `core/risk/AdaptiveInterventionEngine.kt` | Đóng gói hoàn chỉnh nghiệp vụ cốt lõi mới, tách biệt hoàn toàn với UI để unit test và chạy benchmark độc lập trên JVM |

---

## 7. Giới hạn kỹ thuật & Rủi ro cần kiểm soát

1. **Không có quyền tra cứu SIMO hay khóa tài khoản ngân hàng trực tiếp:** FamilyProtect chỉ hỗ trợ người dùng *xác minh ý định và đối chiếu thủ công* trước khi mở app ngân hàng; việc tra cứu STK đích cuối cùng vẫn do app ngân hàng (SIMO) thực hiện. Cần ghi rõ giới hạn này trong app và báo cáo.
2. **Không xác thực được giọng nói giả mạo AI (Deepfake Voice) trực tiếp trên cuộc gọi GSM:** Thiết kế xác minh qua **số điện thoại đã lưu + câu hỏi/thông tin kiểm chứng độc lập + hỏi chéo người thứ hai** giúp giảm rủi ro giả danh mà không phụ thuộc vào AI nhận diện giọng nói chưa ổn định trên Android.
3. **Giới hạn trải nghiệm Telegram:** Tin nhắn đã giao Telegram không thu hồi được, và bot phụ thuộc người hỗ trợ có dùng Telegram. Đây là lý do cần hoàn thành test E2E Telegram ở Phase 0 và giữ tùy chọn chuyển trải nghiệm người hỗ trợ vào app cho giai đoạn thương mại sau đồ án.
4. **Rủi ro kiểm duyệt Google Play (Policy):** Tuyệt đối không bổ sung quyền đọc SMS, Call Log hay ép bật AccessibilityService; mọi quyền nền (`NotifScanner`, `DnsVpnService`, `PACKAGE_USAGE_STATS`) đều phải có Disclosure minh bạch và App vẫn hoạt động đầy đủ chức năng kiểm tra & xác minh ngay cả khi từ chối các quyền đó.
5. **Rủi ro thu thập dữ liệu đánh giá:** Toàn bộ dataset mở rộng (250+ mẫu) phải dùng dữ liệu tổng hợp có kiểm soát, thông báo lừa đảo công khai đã ẩn danh, hoặc mẫu thực nghiệm có đồng thuận — **tuyệt đối không** thu thập lén tin nhắn riêng tư của người dùng hay gia đình.

---

## 8. Kế hoạch Thực nghiệm & Tiêu chí Chấp nhận (Evaluation Design)

Để chứng minh giá trị vượt trội trước hội đồng đồ án và cuộc thi sản phẩm, triển khai đồng thời **3 thực nghiệm độc lập**:

### Thực nghiệm A — Detection & Contextual Correlation Capability (Định lượng Offline)
- **Dữ liệu:** Mở rộng tập đánh giá held-out tách biệt từ `40` mẫu lên **`250–300` mẫu tiếng Việt** (có quy trình gán nhãn độc lập bởi >=2 người và kiểm tra *inter-annotator agreement* $\kappa$); kèm bộ **`40+` kịch bản phiên đa bước** (`call + SMS/Zalo + app ngân hàng + APK`, gồm cả các cặp đồng thời không liên quan).
- **Đối chứng:**
  1. `Blacklist-only baseline`
  2. `Keyword-only baseline` (không có tách mệnh đề phủ định)
  3. `VietnameseRiskEngine`
  4. `RiskSessionEngine` + `AdaptiveInterventionEngine` (so sánh policy threshold và cost weights)
- **Metrics:** `Macro-F1`, `Precision`, `Recall`, `FPR`, `Scenario Recall`, `Explanation Accuracy`, `Abstention/Partial Rate`, `MisMergeRate`, `False Alerts / Session`, `p50/p95 latency`.
- **Tiêu chí chấp nhận:** `Macro-F1 >= 0.88` trên tập 250+ held-out; `MisMergeRate == 0.0` cho tình huống khác SĐT; `AdaptiveInterventionEngine` giảm `False Interruption Rate` >= 30% so với cảnh báo đỏ cố định mà không tăng tỷ lệ bỏ sót kịch bản nguy hiểm.

### Thực nghiệm B — Intervention & Decision Effectiveness Study (Thực nghiệm hành vi 4 nhóm)
- **Thiết kế:** Nghiên cứu so sánh có kiểm soát trên các tình huống mô phỏng (tiền giả lập, kịch bản: giả danh con chuyển tiền cho bên thứ 3, cập nhật sinh trắc học qua link lạ, cài APK dịch vụ công, và **2 tình huống hợp lệ bình thường** để đo gián đoạn giả), chia ngẫu nhiên **4 phương án**:
  - **Nhóm A:** Không có ứng dụng hỗ trợ (chỉ xem tin nhắn mô phỏng).
  - **Nhóm B:** Chỉ hiện thẻ cảnh báo rủi ro (`Detection-only`).
  - **Nhóm C:** Cảnh báo + nút gọi người thân đơn thuần (`Simple Verify`).
  - **Nhóm D:** `FamilyProtect` đầy đủ (**Adaptive Verification + Cross-Verification + Trusted Directory + Adaptive Intervention**).
- **Đối tượng mục tiêu:** Người lớn tuổi (`55+` tuổi, sử dụng smartphone Android/Zalo) cùng người thân hỗ trợ có phiếu đồng ý tham gia.
- **Metrics đo bắt buộc:**
  - `Unsafe Action Rate` *(tỷ lệ bấm chuyển tiền/link/cài app trong kịch bản lừa đảo)*
  - `Correct Decision Rate` *(tỷ lệ chọn đúng hành động an toàn hoặc thông qua ở tình huống hợp lệ)*
  - `Verification Completion Rate` & `Time to Verify` *(tỷ lệ hoàn thành và thời gian xác minh)*
  - `False Interruption Rate` *(tỷ lệ bị cản trở/ngại thao tác ở tình huống bình thường)*
  - `Support Completion Rate` *(với tình huống có hỏi chéo)* & `User Autonomy Score` *(thang đo cảm nhận tự chủ, không bị kiểm soát)*.

### Thực nghiệm C — Head-to-Head Competitor Task Comparison
- Chạy cùng **6 tác vụ chuẩn** trên điều kiện tương đương giữa **FamilyProtect**, **nTrust**, **Trend Micro ScamCheck**, và **AskFirst Family / PonchoGuard** (nếu khả dụng trên thiết bị thử):
  1. Tin nhắn giả danh con đòi chuyển khoản cho tài khoản bạn con.
  2. Số điện thoại mới chưa từng bị báo cáo cộng đồng.
  3. Gọi lại con nhưng con không nghe máy (kiểm tra phương án dự phòng).
  4. Yêu cầu cập nhật sinh trắc học qua đường dẫn kèm chữ viết tắt/không dấu.
  5. Mất kết nối Internet hoàn toàn.
  6. Người dùng từ chối chia sẻ nguyên văn tin nhắn/ảnh chụp cho người hỗ trợ.
- Ghi chép **trung thực** các điểm thắng, điểm hòa và điểm thua (ví dụ về quy mô CSĐL số rác so với nTrust/Truecaller) — tuyệt đối không tô hồng kết quả.

---

## 9. Roadmap Triển khai chi tiết (5 Phases với Entry / Exit Gates)

| Giai đoạn | Thời lượng dự kiến | Hạng mục triển khai cụ thể | Điều kiện hoàn thành (Exit Gate) |
|---|---|---|---|
| **Phase 0: Release Gate Closure** | 1–2 tuần | Cài đặt `python-telegram-bot` thật; cấu hình staging HTTPS + keystore phát hành; tích hợp luồng Auth thực tế cho Connected Mode; chạy E2E Android ↔ Backend ↔ Telegram Bot thật + test phần cứng Camera/OCR/TalkBack/TTS | Backend **60/60 PASSED**; Connected Family Mode chuyển từ `NO-GO` sang `GO` trên môi trường staging |
| **Phase 1: Adaptive Family Verification & Directory** | 2–3 tuần | Xây `AdaptiveVerificationEngine`, `VerificationCaseStore`, `TrustedDirectory` (ngân hàng, DVCQG, VNeID, BHXH, EVN, 113 có nguồn & ngày kiểm định), mã hóa Keystore cho câu hỏi bí mật cục bộ, nâng cấp `VerifyScreen` & `CheckResultView` tách *Identity / Intent / Recipient* | `UC1–UC4` chạy thông qua `VerificationCase`; mọi unit test + UI state mới pass; kiểm tra Zero Telegram leak đối với secret prompt |
| **Phase 2: Collaborative Verification (UC8 Upgrade)** | 2 tuần | Mở rộng `SupportRequest` DTO & Backend DB/API (`requestKind`, `supporterResponseCode`, `supporterNote`, `fallbackLinkId`); cập nhật 4 nút phản hồi có cấu trúc trên Telegram Bot (`bot.py`); thêm luồng hỏi chéo người hỗ trợ dự phòng trên UI | End-to-end 2 người hỗ trợ hoạt động chuẩn: người 1 phản hồi có cấu trúc hoặc chuyển người dự phòng; không có nút duyệt chuyển tiền |
| **Phase 3: Adaptive Intervention Engine** | 1–2 tuần | Xây `AdaptiveInterventionEngine` tách \(r_t\) và \(a_t = \pi(r_t, u_t, c_t)\); nối `VietnameseRiskEngine` + `UrlReputationChecker` + `RiskSessionEngine` vào chính sách chọn hành động; chạy ablation test đo trade-off \(L_{\text{miss}}, L_{\text{false}}, C_{\text{friction}}\) | Benchmark policy chứng minh giảm `False Interruption Rate` khi trùng thời điểm hoặc thiếu ngữ cảnh mà giữ nguyên Recall cao |
| **Phase 4: Independent Evaluation & Thesis Defense** | 2–3 tuần | Mở rộng dataset lên `250–300` mẫu + benchmark tương quan; thực hiện Thực nghiệm B (4 nhóm A/B/C/D với người lớn tuổi dùng tiền giả lập) & Thực nghiệm C so sánh đối thủ; tổng hợp số liệu, biểu đồ và hồ sơ bảo vệ | Hoàn tất báo cáo thực nghiệm có ý nghĩa thống kê/định lượng trung thực; sẵn sàng nộp đồ án và dự thi sản phẩm |

---

## 10. Bước tiếp theo khuyến nghị ngay

1. **Xác nhận ưu tiên Phase 0 trước:** Hoàn thành kiểm thử live `python-telegram-bot` + HTTPS staging + quyết định phương án Auth/OTP thực tế để tháo trạng thái `NO-GO` của Connected Family Mode.
2. **Bắt đầu thiết kế chi tiết & lập trình Phase 1 (`AdaptiveVerificationEngine` + `TrustedDirectory`):** Đây là phần tận dụng tối đa [TrustedContactDialUseCase.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/TrustedContactDialUseCase.kt) và giải quyết trực tiếp nhận xét của giảng viên về **UC2** mà không cần chờ hạ tầng bên ngoài.
