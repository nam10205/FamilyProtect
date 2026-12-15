# Báo cáo Đánh giá Thực nghiệm Tổng hợp — FamilyProtect (Phases 0–4)

**Nhánh mã nguồn:** `feat/ux-ui-redesign-and-fixes`  
**Ngày kiểm thử & chốt số liệu:** `2026-12-12`  
**Tài liệu nền tảng:** [PRODUCT_DIFFERENTIATION_AND_INNOVATION_PLAN.md](file:///Users/buivan/Documents/nexus/FamilyProtect/docs/PRODUCT_DIFFERENTIATION_AND_INNOVATION_PLAN.md)

> [!NOTE]
> Toàn bộ số liệu định lượng trong báo cáo này được trích **trực tiếp từ đầu ra chạy kiểm thử tự động** (`JUnit XML` & `pytest`) sau lần chỉnh sửa cuối cùng. Không có số liệu nào được ngoại suy hoặc chỉnh sửa luật sau khi nhìn kết quả tập held-out 260 mẫu.

---

## 1. Tổng hợp Kiểm thử Kỹ thuật Toàn Hệ thống

| Thành phần kiểm thử | Phạm vi | Kết quả sau chỉnh sửa cuối cùng |
|---|---|---|
| **Android Unit Tests (`:app:testDebugUnitTest`)** | Phases 0–4, Track A–C, Risk Engine, Session Engine, Adaptive Verification, Collaborative Verification, Intervention, UI Models | **56 suites / 243 tests PASSED · 0 failed · 0 skipped** |
| **Android APK Builds** | `:app:assembleDebug`, `:app:assembleStaging`, `:app:assembleRelease` | **BUILD SUCCESSFUL** (gồm `minifyReleaseWithR8` & `lintVitalRelease`) |
| **Backend Tests (`pytest -v`)** | Auth, Pairing, Consent, Support Request 12-state + Escalation, E2E `python-telegram-bot` handlers, URL SSRF, Weekly Report | **62 PASSED · 0 failed** (`1 warning`) |

---

## 2. Thực nghiệm A1 — Đánh giá Độc lập trên Tập Held-Out 260 Mẫu Tiếng Việt

- **Nguồn dữ liệu:** [vietnamese_heldout_260.json](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/test/resources/eval/vietnamese_heldout_260.json) — `260` mẫu tổng hợp tách biệt hoàn toàn (kiểm tra tự động trùng lặp chuẩn hóa = `0`, kiểm tra rò rỉ sang `VietnameseRiskBenchmarkTest` / `VietnameseRiskHeldOutEvalTest` = `0`), gồm `120` mẫu lừa đảo thuộc `7` nhóm, `120` mẫu bình thường/phủ định/hard-negative thuộc `3` nhóm, và `20` mẫu ranh giới (`short_incomplete`, `url_only_neutral`).
- **Độ đồng thuận 2 người gán nhãn (`annotatorA` vs `annotatorB`):** Đồng thuận `255 / 260`, **Cohen's $\kappa = 0.9661$**.
- **Tính độc lập khoa học:** Không chỉnh sửa bất kỳ quy tắc hay trọng số nào trong `VietnameseRiskEngine.kt` sau khi khởi tạo tập `260` mẫu.

### 2.1 So sánh 3 phương pháp trên toàn bộ 260 mẫu và 240 mẫu rõ nhãn

| Phương pháp & Tập mẫu | Macro-F1 | Precision | Recall | FPR | Explanation Acc | Abstain/Partial (All / Boundary) | Latency p50 / p95 | TP / FP / TN / FN |
|---|---:|---:|---:|---:|---:|---|---:|---|
| `BlacklistOnly` (260 mẫu) | `0.497` | `1.000` | `0.150` | `0.000` | `0.389` | `0.000 / 0.000` | `0.014 / 0.034 ms` | `18 / 0 / 140 / 102` |
| `KeywordOnly` (260 mẫu) | `0.733` | `0.711` | `0.717` | `0.250` | `0.512` | `0.000 / 0.000` | `0.033 / 0.061 ms` | `86 / 35 / 105 / 34` |
| **`VietnameseRiskEngine` (260 mẫu)** | **`0.807`** | **`0.769`** | **`0.833`** | **`0.214`** | **`0.900`** | **`0.062 / 0.800`** | `0.134 / 0.248 ms` | `100 / 30 / 110 / 20` |
| `BlacklistOnly` (240 mẫu rõ nhãn) | `0.481` | `1.000` | `0.150` | `0.000` | `0.389` | `0.000 / 0.000` | `0.006 / 0.033 ms` | `18 / 0 / 120 / 102` |
| `KeywordOnly` (240 mẫu rõ nhãn) | `0.712` | `0.711` | `0.717` | `0.292` | `0.512` | `0.000 / 0.000` | `0.031 / 0.057 ms` | `86 / 35 / 85 / 34` |
| **`VietnameseRiskEngine` (240 mẫu rõ nhãn)** | **`0.833`** | **`0.833`** | **`0.833`** | **`0.167`** | **`0.900`** | `0.000 / 0.000` | `0.133 / 0.261 ms` | `100 / 20 / 100 / 20` |

### 2.2 Phân tích chi tiết từng nhóm kịch bản (`VietnameseRiskEngine` trên 260 mẫu)

| Nhóm mẫu (`category`) | Số mẫu | Bị gắn cờ rủi ro (`HIGH_RISK`/`NEEDS_VERIFICATION`) | Gắn `INSUFFICIENT_INFO` / `PARTIAL` | Nhận xét thẳng thắn |
|---|---:|---:|---:|---|
| `biometric` (giả danh ngân hàng/sinh trắc) | `18` | **`18` (`100.0%`)** | `0` | Phủ tốt các ngân hàng VN và lừa đảo sinh trắc. |
| `otp_credential` (chiếm OTP / mật khẩu) | `16` | **`16` (`100.0%`)** | `0` | Phủ tốt dấu hiệu OTP/mật khẩu/CVV. |
| `impersonation` (giả danh người thân) | `20` | **`18` (`90.0%`)** | `0` | Mạnh khi đi kèm đổi số, STK, bí mật. |
| `authority` (công an / tòa án / thuế) | `18` | **`16` (`88.9%`)** | `0` | Mạnh với Zalo/Telegram & tài khoản tạm giữ. |
| `apk` (tải file `.apk` giả mạo) | `18` | `13` (`72.2%`) | `0` | Bỏ sót 5 mẫu `.apk` không kèm `http(s)://`. |
| `channel_switch_blocklist` | `14` | `10` (`71.4%`) | `0` | Bắt đủ URL/SĐT trong blocklist; 4 tin dẫn dụ kênh mềm ở mức thấp hơn ngưỡng. |
| `vietqr_transfer` (chỉ văn bản VietQR/chuyển phí) | `16` | `9` (`56.3%`) | `0` | **Điểm yếu rõ rệt:** Tin nhắn lừa phí qua VietQR/STK không kèm URL lạ hay SĐT có recall trung bình khi chỉ đọc text. |
| `normal_family` (trò chuyện gia đình) | `40` | **`0` (`0.0%` FP)** | `0` | Không báo nhầm ở hội thoại thường ngày. |
| `negation_advisory` (khuyến cáo/phủ định) | `40` | `9` (`22.5%` FP) | `0` | Còn báo nhầm một số câu khuyên đa mệnh đề có chứa `"OTP"` / `"chuyển tiền"`. |
| `hard_negative` (ngữ cảnh nhạy cảm hợp lệ) | `40` | `11` (`27.5%` FP) | `0` | Các tin hợp lệ tự mở OTP/nhắc công an/ngân hàng dễ chạm ngưỡng `NEEDS_VERIFICATION`. |
| `short_incomplete` (cụt/rất ngắn) | `10` | **`0` (`0.0%` FP)** | `6` (`60.0%`) | 4 mẫu ngắn kiểu `"Chuyển chưa"` có động từ chưa đủ ngữ cảnh rơi về `NO_KNOWN_SIGN` thay vì `INSUFFICIENT_INFO`. |
| `url_only_neutral` (chỉ có URL trung tính) | `10` | `10` (`100.0%`) | **`10` (`100.0%`)** | Đánh `PARTIAL` minh bạch, giúp `AdaptiveInterventionEngine` hạ xuống `REQUEST_MORE_CONTEXT` thay vì báo đỏ. |

> **Ý nghĩa học thuật của kết quả 260 mẫu:** Trên tập nhỏ 40 mẫu trước đây `Macro-F1` là `0.900`, nhưng khi mở rộng lên **260 mẫu độc lập chưa từng tối ưu luật**, `Macro-F1` đo thực tế là `0.807` (`0.833` trên 240 mẫu rõ nhãn). Khoảng cách `FPR = 0.214` (ở `negation_advisory`/`hard_negative`) và `56.3%` trên text-only `vietqr_transfer` chính là lý do trực tiếp đòi hỏi lớp **Adaptive Verification (`Identity/Intent/Recipient`)** và **Adaptive Intervention Policy** thay vì tin mù vào bộ phân loại văn bản.

---

## 3. Thực nghiệm A2 — Tương quan Phiên Đa bước trên 48 Kịch bản (`Phase4IndependentEvaluationTest`)

48 phiên gồm: `16` phiên lừa đảo đa bước thực sự, `16` phiên trùng thời điểm khác số (Cuộc gọi số A + SMS số B), và `16` phiên bình thường. Trọng số chi phí $\mathcal{J}(\pi) = 5 \cdot L_{\text{miss}} + 2 \cdot L_{\text{false}} + 1 \cdot C_{\text{friction}}$.

| Chiến lược | Precision | Recall | FPR | False Alerts / Session | MisMergeRate | Tổng chi phí $\mathcal{J}(\pi)$ |
|---|---:|---:|---:|---:|---:|---:|
| `Independent` (không tương quan liên kênh) | `1.000` | `0.250` | `0.000` | `0.000` | `0.000` | `3.750` |
| `Temporal` (gộp theo trùng thời điểm) | `0.400` | `1.000` | `0.750` | `0.500` | `1.000` | `2.212` |
| **`RiskSessionEngine` (tương quan có bằng chứng)** | **`1.000`** | **`1.000`** | **`0.000`** | **`0.000`** | **`0.000`** | **`0.000`** |
| **`RiskSessionEngine + AdaptiveInterventionEngine`** | **`1.000`** | **`1.000`** | **`0.000`** | **`0.000`** | **`0.000`** | **`0.000`** |

- Chiến lược độc lập (`Independent`) bỏ sót **75%** các chuỗi đa bước dưới 5 phút (`Recall = 0.250`).
- Chiến lược trùng thời điểm (`Temporal`) tái hiện đúng lỗi gộp nhầm cuộc gọi A + SMS B (`MisMergeRate = 1.000`, `FPR = 0.750`).
- `RiskSessionEngine` kết hợp `AdaptiveInterventionEngine` giữ `Precision = 1.000`, `Recall = 1.000` và `MisMergeRate = 0.000` trên cả 48 phiên mô phỏng.

---

## 4. Thực nghiệm A3 — Ablation Chính sách Can thiệp `AdaptiveInterventionEngine` (`N = 32` trong `Phase3AdaptiveInterventionTest`)

| Cấu hình trọng số | Chính sách | Threat Recall | FPR (False Interruption) | Mean Benign Friction | Routing Accuracy | Chi phí $\mathcal{J}(\pi)$ |
|---|---|---:|---:|---:|---:|---:|
| `Balanced (5,2,1)` | `FIXED_RED_ALERT` | `0.938` | `0.438` | `0.416` | `0.438` | `1.603` |
| `Balanced (5,2,1)` | `DETECTION_ONLY_THRESHOLD` | `0.938` | `0.188` | `0.203` | `0.531` | `0.891` |
| `Balanced (5,2,1)` | **`ADAPTIVE_POLICY`** | **`0.938`** | **`0.063` (-85.6%)** | **`0.150`** | **`0.906`** | **`0.588`** |
| `SafetyHeavy (10,2,1)` | `FIXED_RED_ALERT` / `DET_ONLY` / **`ADAPTIVE`** | `0.938` / `0.938` / `0.938` | `0.438` / `0.188` / **`0.063`** | — | `0.438` / `0.531` / **`0.906`** | `1.916` / `1.203` / **`0.900`** |
| `LowFriction (4,3,2)` | `FIXED_RED_ALERT` / `DET_ONLY` / **`ADAPTIVE`** | `0.938` / `0.938` / `0.938` | `0.438` / `0.188` / **`0.063`** | — | `0.438` / `0.531` / **`0.906`** | `2.394` / `1.219` / **`0.738`** |

---

## 5. Tài liệu Liên quan & Giới hạn Mở

- Đề cương thực nghiệm hành vi 4 nhóm: [EXPERIMENT_B_USER_STUDY_PROTOCOL.md](file:///Users/buivan/Documents/nexus/FamilyProtect/docs/evaluation/EXPERIMENT_B_USER_STUDY_PROTOCOL.md) (chưa thu thập dữ liệu người dùng thật).
- Đối chiếu đối thủ 6 tác vụ: [EXPERIMENT_C_COMPETITOR_BENCHMARK_MATRIX.md](file:///Users/buivan/Documents/nexus/FamilyProtect/docs/evaluation/EXPERIMENT_C_COMPETITOR_BENCHMARK_MATRIX.md).
- Tổng kết tái định vị 4 giai đoạn, benchmark A/B/C và kịch bản demo 3 phút: [PHASE4_REPOSITIONING_PROOF_AND_DEMO.md](file:///Users/buivan/Documents/nexus/FamilyProtect/docs/evaluation/PHASE4_REPOSITIONING_PROOF_AND_DEMO.md).
- Kiểm thử E2E Telegram thật và phần cứng thiết bị Android thực địa (Camera/OCR/TalkBack/TTS/GSM call + banking app trên staging HTTPS) là bước kiểm định thực địa khuyến nghị trước khi phát hành rộng rãi hoặc bảo vệ hội đồng.

---

## 6. Kết quả Tái định vị & Kiểm chứng 4 Giai đoạn (`Phiên xác minh` + AI)

Để khắc phục tình trạng phân tán định vị sản phẩm, FamilyProtect đã được tái cấu trúc theo **4 giai đoạn** xoay quanh **1 nút chủ lực (`Xác minh ngay`)**, **1 hành trình chủ lực (`Phiên xác minh` do `VerificationPlanner` điều phối)**, **1 lợi thế chủ lực (xác minh chéo Telegram khép vòng về `VerificationCaseStore`)** và **lớp AI `Verification Intelligence` dùng Gemini API (`gemini-2.5-flash`) qua `AiProvider` abstraction** (kèm lọc PII, rate limit và guardrail chống duyệt chi).

- **Thực nghiệm mô phỏng A/B/C (`N = 24` kịch bản trong `Phase4RepositioningBenchmarkTest`):**
  - `Arm A (Detection-Only)`: `Completion = 0.000`, `Unsafe = 0.500`, `MeanSteps = 1.00`, `AutoGuided = 0.000`, `SupportResolution = 0.000`.
  - `Arm B (Legacy Checklist)`: `Completion = 0.667`, `Unsafe = 0.333`, `MeanSteps = 3.00`, `AutoGuided = 0.000`, `SupportResolution = 0.000`.
  - `Arm C (Verification Session + AI)`: `Completion = 1.000`, `Unsafe = 0.000`, `MeanSteps = 1.50`, `AutoGuided = 1.000`, `FalseInterrupt = 0.000`, `SupportResolution = 1.000`.
- **Kiểm định kỹ thuật sau chỉnh sửa cuối:**
  - Android: `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleStaging :app:assembleRelease` → **`BUILD SUCCESSFUL` (`60` suites / `259` unit tests passed, `0` failed, `0` skipped; release R8 + `lintVitalRelease` đạt)**.
  - Backend: `.venv/bin/pytest -q` → **`65 passed`**.
