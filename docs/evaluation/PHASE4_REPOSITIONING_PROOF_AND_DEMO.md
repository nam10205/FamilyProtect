# Báo cáo Chứng minh Tái định vị & Kịch bản Demo UC2 (Phases 1–4)

> [!IMPORTANT]
> Tài liệu này tổng hợp kiến trúc tái định vị sản phẩm, đối chiếu lợi thế cạnh tranh theo tình huống **UC2** (giả danh người thân đòi chuyển tiền qua số mới), kết quả thực nghiệm mô phỏng **A/B/C**, kịch bản demo 3 phút và danh mục nghiệm thu thực địa 2 thiết bị.
> **Lưu ý trung thực khoa học:** Các chỉ số định lượng trong Mục 3 đến từ bộ mô phỏng tất định `Phase4RepositioningBenchmarkTest` (`24` kịch bản), **không phải** kết quả khảo sát người dùng thật (`EXPERIMENT_B_USER_STUDY_PROTOCOL.md`). Nghiệm thu 2 thiết bị vật lý với Telegram thật, Gemini API key thật và cuộc gọi GSM/app ngân hàng vẫn cần thực hiện trên máy thật.

---

## 1. Tổng kết Tái định vị Sản phẩm: Từ "4 App ghép lại" thành "1 Phiên xác minh"

Định vị mới: **Ứng dụng xác minh yêu cầu đáng ngờ dành cho gia đình — *"Xác minh trước khi làm theo."***

| Trụ cột định vị | Thay đổi cốt lõi đã cài đặt | Tập tin chính |
|---|---|---|
| **1 Nút chủ lực (`Xác minh ngay`)** | Thu gọn khối `4/4 lớp bảo vệ` thành viên trạng thái nền gọn; đưa `Xác minh ngay` và 3 tình huống nghi ngờ thường gặp lên trung tâm Trang chủ; chuyển `Kiểm tra` thành `Xác minh` trên Bottom Navigation | [HomeScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/HomeScreens.kt), [Components.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/Components.kt), [OnboardingScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/OnboardingScreens.kt) |
| **1 Hành trình chủ lực (`Phiên xác minh`)** | Chuyển màn Xác minh từ biểu mẫu đánh dấu dài thành hành trình từng bước (*1 quyết định / màn hình*), điều phối bởi `VerificationPlanner.planNext` theo mô hình $a^* = \arg\max_{a\in A}[\Delta I(V\mid a)-\lambda C(a)]$; hợp nhất luồng từ Home, Tab `Xác minh`, và 6 màn cảnh báo trực tiếp vào `openAdaptiveVerify` | [VerificationPlanner.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/verification/VerificationPlanner.kt), [WarmScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/WarmScreens.kt), [CheckHubScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/CheckHubScreens.kt), [AlertScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/AlertScreens.kt) |
| **1 Lợi thế chủ lực (`Xác minh chéo khép kín`)** | Gắn `caseId` xuyên suốt `SupportOutbox` → `SupportRequestRepository` → Backend Telegram; `applyServerDto` tự động đồng bộ phản hồi có cấu trúc (`lastSupporterResponseCode`, `lastSupporterNote`) về `VerificationCaseStore` và hiển thị ngay trong `VerifyScreen`; Tab Gia đình ("Đội ngũ xác minh của bạn") và Tab Hoạt động ưu tiên kết quả từng tình huống | [SupportRequestRepository.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/SupportRequestRepository.kt), [VerificationCaseStore.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/verification/VerificationCaseStore.kt), [FamilyHubScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/FamilyHubScreens.kt), [ActivityCenterScreens.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/ui/screens/ActivityCenterScreens.kt) |
| **Lớp AI Thông minh (`Verification Intelligence`)** | Gateway backend dùng abstraction `AiProvider` + `GeminiAiProvider` (`gemini-2.5-flash` qua header `x-goog-api-key`), giới hạn tần suất `SlidingWindowRateLimiter`, lọc PII trước khi gửi LLM, guardrail regex chống AI kết luận "an toàn/nên chuyển tiền"; client tích hợp tóm tắt 1 câu + đọc TTS (`Nghe đọc`), gợi ý câu hỏi khi gọi người thân, `supporterBrief` tối giản cho Telegram, phân tích ảnh chụp từ OCR, và công tắc tắt/bật trong `ConsentPrivacyView` | [ai_assistant.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/ai_assistant.py), [main.py](file:///Users/buivan/Documents/nexus/FamilyProtect/backend/app/main.py), [VerificationAiClient.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/ai/VerificationAiClient.kt), [AccountStore.kt](file:///Users/buivan/Documents/nexus/FamilyProtect/app/src/main/java/com/example/familyprotect/core/AccountStore.kt) |

---

## 2. Ma trận Lợi thế cho Tình huống Mục tiêu (Hero UC2)

**Tình huống UC2:** *Bố mẹ nhận yêu cầu chuyển 15 triệu đồng từ người tự xưng là con trai, dùng số điện thoại mới chưa từng bị báo cáo lừa đảo; gọi trực tiếp cho con không được và cần người thân thứ hai xác minh.*

| Tiêu chí cạnh tranh | App kiểm tra / chặn số truyền thống | FamilyProtect (Phases 1–4) |
|---|---|---|
| **1. Số mới chưa có trong blacklist** | Trả về "Chưa có dữ liệu báo cáo" hoặc không cảnh báo | Vẫn mở `Phiên xác minh` theo ngữ cảnh yêu cầu chuyển tiền và giữ trạng thái chưa giải quyết cho tới khi xác minh |
| **2. Chưa rõ nội dung có phải lừa đảo hay không** | Chỉ hiển thị điểm rủi ro / nhãn nghi ngờ rời rạc | `VerificationPlanner` chọn ngay bước tiếp theo có giá trị thông tin cao nhất với ít thao tác nhất |
| **3. Không liên hệ được người bị giả danh** | Dừng ở màn hình thông báo, người dùng tự xoay xở | Tự chuyển từ Bước 1 (gọi số cũ của **Minh**) sang Bước 2 (gửi nhờ **Lan** xác minh chéo) chỉ bằng 1 chạm `Tôi không liên hệ được` |
| **4. Người thân không cài app FamilyProtect** | Gửi cảnh báo qua app riêng (đòi hỏi cài cả 2 đầu) hoặc chỉ gọi thường | Vẫn gọi được người thân qua số tin cậy trên máy và vẫn gửi được thẻ xác minh có cấu trúc tới người hỗ trợ qua **Telegram** |
| **5. Người dùng không muốn chia sẻ nguyên văn tin nhắn/ảnh** | Phụ thuộc upload toàn văn bản lên server hoặc bỏ tính năng nhờ người thân | Tự ẩn/cắt bỏ OTP, STK, số tiền/link nhạy cảm trước khi gọi AI và trước khi tạo `supporterBrief`; không bao giờ gửi số điện thoại thật lên gateway AI (`buildSafeFamilyHints`) |
| **6. Người thân đã phản hồi** | Tin nhắn rời rạc ngoài chat, người cao tuổi tự ghép ngữ cảnh | `SupportRequestRepository` tự đồng bộ phản hồi vào `VerificationCaseStore`; màn `VerifyScreen` tự cập nhật kết quả (ví dụ `CONFIRMED_FAKE`) và chỉ dẫn bước đóng tình huống |
| **7. Trải nghiệm người lớn tuổi** | Nhiều tab/công cụ song song, biểu mẫu nhiều ô tích | 1 nút chính trên Home, 1 quyết định mỗi bước, nút chữ to, kèm nút `Nghe đọc` (TTS) ngay trên thẻ tóm tắt |

---

## 3. Kết quả Thực nghiệm Mô phỏng A/B/C (`Phase4RepositioningBenchmarkTest`)

Thực nghiệm đối chứng tất định trên **24 kịch bản chuẩn** (gồm 6 `HERO_UC2_ZERO_BLACKLIST_UNREACHABLE`, 6 `FAMILY_OR_VIETQR_DIRECT`, 6 `AUTHORITY_BANK_APK`, 6 `BENIGN_OR_HARD_NEGATIVE`) chạy trực tiếp bằng `./gradlew :app:testDebugUnitTest`:

| Phiên bản đối chứng | Completion Rate ↑ | Unsafe Action Rate ↓ | Mean Decision Steps ↓ | Auto-Guided Action Rate ↑ | False Interruption Rate ↓ | Support Resolution Rate ↑ |
|---|---:|---:|---:|---:|---:|---:|
| **Arm A — Detection-Only** (chỉ kiểm tra & cảnh báo) | `0.000` | `0.500` | `1.00` | `0.000` | `0.000` | `0.000` |
| **Arm B — Legacy Checklist** (nhiều công cụ + biểu mẫu cũ) | `0.667` | `0.333` | `3.00` | `0.000` | `0.000` | `0.000` |
| **Arm C — Verification Session + AI** (Phases 1–4) | **`1.000`** | **`0.000`** | **`1.50`** | **`1.000`** | **`0.000`** | **`1.000`** |

**Diễn giải kết quả:**
- So với **Arm A** (chỉ phát hiện), **Arm C** nâng tỷ lệ hoàn tất xác minh phù hợp từ `0.000` lên `1.000` và hạ tỷ lệ hành động nguy hiểm trong mô phỏng từ `0.500` xuống `0.000`, đặc biệt ở nhóm **UC2 số mới + không nghe máy** nơi bộ lọc đơn thuần không có tín hiệu blacklist.
- So với **Arm B** (checklist cũ), **Arm C** giảm số bước quyết định trung bình trên kịch bản mẫu từ `3.00` xuống `1.50`, đưa tỷ lệ tự điều phối bước kế tiếp (`AutoGuided`) và khép vòng phản hồi hỗ trợ (`SupportResolution`) từ `0.000` lên `1.000`, đồng thời giữ `False Interruption Rate = 0.000` trên tập kịch bản kiểm thử.

---

## 4. Kịch bản Demo 3 Phút cho Hội đồng / Người đánh giá (Luồng UC2 Chuẩn)

1. **0:00 – 0:30 | Trang chủ & Định vị rõ ràng:** Mở app tại Trang chủ → chỉ ra lớp bảo vệ nền nằm gọn ở thanh trạng thái trên cùng, trung tâm màn hình là khối ***"Bạn đang nghi ngờ điều gì?"*** với nút **`Xác minh ngay`**.
2. **0:30 – 1:10 | Đưa tình huống vào Phiên xác minh + AI Brief:** Nhấn **`Có người giả danh`** (hoặc dùng màn **OCR / Ảnh chụp** nhấn **`Phân tích ảnh bằng AI & Mở Phiên xác minh`** với ảnh tin nhắn giả danh **Minh** đòi chuyển 15 triệu qua số lạ) → hệ thống tự khớp liên hệ **Minh** (`Con trai`), hiển thị thẻ **`Tóm tắt thông minh`** với nút **`Nghe đọc` (TTS)**, không xuất hiện từ ngữ khuyên chuyển tiền.
3. **1:10 – 1:50 | Bước 1 — Xác minh danh tính (1 quyết định / màn hình):** Màn hình hỏi trực tiếp *"Có đúng là Minh không?"* kèm **Gợi ý câu hỏi khi gọi**. Thực hiện bấm **`Gọi lại cho Minh`** qua số cũ đã lưu → giả lập Minh không nghe máy → bấm **`Tôi không liên hệ được`**.
4. **1:50 – 2:30 | Bước 2 — Xác minh chéo cùng Lan qua Telegram:** `VerificationPlanner` tự chuyển sang Bước 2, tạo bản tóm tắt tối giản (`supporterBrief`, đã ẩn dữ liệu nhạy cảm) gửi tới **Lan**. Trên thiết bị/Telegram của Lan hiện thẻ xác minh có 4 nút phản hồi có cấu trúc; Lan bấm **Xác nhận giả mạo (`CONFIRMED_FAKE`)** kèm ghi chú.
5. **2:30 – 3:00 | Khép vòng phản hồi & Kết quả:** Trên máy bố mẹ, `VerifyScreen` tự đồng bộ phản hồi của **Lan** ngay trong phiên xác minh, chuyển trạng thái cảnh báo dừng giao dịch, kết thúc tình huống và lưu lịch sử minh bạch trong Tab **`Hoạt động`** (`Kết quả các phiên xác minh`).

---

## 5. Danh mục Nghiệm thu Thực địa 2 Thiết bị Vật lý (Trước phát hành rộng rãi)

- [ ] **Backend & Secrets Staging:** Cấu hình biến môi trường `TELEGRAM_BOT_TOKEN` và `GEMINI_API_KEY` trên server HTTPS staging; kiểm tra endpoint `/health`, `/ai/verification-brief`, `/ai/analyze-screenshot` và webhook/polling Telegram.
- [ ] **Cặp thiết bị thật (Senior Android + Supporter Telegram):** Ghép nối cặp gia đình qua mã mời, thử nghiệm đủ chu trình gửi `caseId` → phản hồi Telegram `CONFIRMED_FAKE` / `NEED_CALLBACK` → đồng bộ lại vào `VerifyScreen` trên máy Senior khi mở mạng và khi xếp hàng offline (`SupportOutbox`).
- [ ] **Quyền hệ thống & Phần cứng Android:** Kiểm tra cuộc gọi GSM quay về số tin cậy, chia sẻ ảnh/văn bản từ Zalo vào app, kích hoạt app ngân hàng trong ngữ cảnh cuộc gọi, đọc màn hình **TalkBack** và phát âm thanh **TTS Tiếng Việt** (`Nghe đọc`) ở phòng ồn.
- [ ] **Đánh giá người dùng thật:** Thực hiện thử nghiệm hành vi với người dùng thật theo đề cương [EXPERIMENT_B_USER_STUDY_PROTOCOL.md](file:///Users/buivan/Documents/nexus/FamilyProtect/docs/evaluation/EXPERIMENT_B_USER_STUDY_PROTOCOL.md) để thu thập số liệu thực địa thay cho giả lập.

---

## 6. Bằng chứng Kiểm định Kỹ thuật Đạt được

| Hạng mục kiểm định | Lệnh chạy | Kết quả quan sát |
|---|---|---|
| **Android Unit Tests & Benchmark A/B/C** | `./gradlew :app:testDebugUnitTest` | **`60` suites / `259` tests — `0` failed, `0` errors, `0` skipped** (bao gồm `VerificationPlannerTest`, `Phase2VerificationSyncTest`, `Phase3AiVerificationTest`, `Phase4RepositioningBenchmarkTest`) |
| **Android APK Builds (`debug`, `staging`, `release`)** | `./gradlew :app:assembleDebug :app:assembleStaging :app:assembleRelease` | **`BUILD SUCCESSFUL`** (bao gồm `lintVitalRelease` và `minifyReleaseWithR8`) |
| **Backend Pytest Suite** | `.venv/bin/pytest -q` | **`65 passed`** (bao gồm `test_phase3_ai_gateway.py` kiểm thử schema AI, lọc PII, rate limit, guardrail chống duyệt chi và stub Gemini REST) |
