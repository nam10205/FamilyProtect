# Thực nghiệm C — Ma trận Đối chiếu Cạnh tranh theo 6 Tác vụ Chuẩn

> [!NOTE]
> Tổng hợp năng lực sản phẩm đến **12/2026** dựa trên khảo sát tài liệu công khai của các đối thủ và kiến trúc thực tế đã cài đặt/kiểm thử trong **FamilyProtect (Phases 0–4)**. Tuyệt đối **không tô hồng**: ghi rõ cả điểm thắng, điểm hòa và các điểm FamilyProtect yếu hơn đối thủ.

---

## 1. Bảng So sánh Định vị 6 Sản phẩm

| Tiêu chí | **FamilyProtect** | **nTrust** | **Trend Micro ScamCheck** | **Truecaller Family Protection** | **ScamShield** | **AskFirst Family / PonchoGuard** |
|---|---|---|---|---|---|---|
| **CSĐL số điện thoại / STK / URL cộng đồng & nhà nước** | **Yếu hơn** (seed cục bộ + sync backend nhỏ) | **Rất mạnh** (VN miễn phí, tra cứu STK/SĐT/URL/QR/APK) | **Mạnh** (Scam Radar toàn cầu) | **Rất mạnh** (Caller ID toàn cầu lớn) | **Rất mạnh** (dữ liệu cơ quan chức năng) | Trung bình–nhỏ |
| **Tách quy trình xác minh *Identity / Intent / Recipient*** | **Điểm mạnh chính** (`AdaptiveVerificationEngine` + checklist bắt buộc) | Chưa có workflow tách 3 chiều | Thiên về phát hiện tin/link | Tập trung Caller ID & kết thúc cuộc gọi từ xa | Kiểm tra nội dung/URL/SĐT | Hỏi người thân / từ bí mật, chưa tách `Recipient` bên thứ 3 & fallback 2 lớp |
| **Xử lý "Vùng xám" (tin cắt ngắn / URL trung tính / số mới chưa bị báo cáo)** | **Mạnh** (`AnalysisStatus` 4 mức + `REQUEST_MORE_CONTEXT`, không kết luận an toàn giả) | Dễ trả kết quả *"chưa ghi nhận báo cáo"* | Dựa ngưỡng detection | Không biết nếu số SIM mới chưa bị report | Dựa report + classifier | Nhờ người thân xem lại |
| **Xác minh chéo người thân có cấu trúc + Fallback Supporter** | **Mạnh** (`UC8`: 4 mã phản hồi + hỏi chéo 1 backup supporter, cấm broadcast & cấm nút duyệt chi) | Không chuyên sâu cho gia đình | Family Circle cảnh báo chung | Cảnh báo & ngắt gọi từ xa (gây cảm giác kiểm soát) | Báo cáo cơ quan chức năng | AskFirst / Cosign đơn tuyến (1 chiều) |
| **Bảo vệ quyền riêng tư & chống theo dõi ngầm** | **Mạnh** (Consent versioned, bí mật mã hóa cục bộ AES-GCM, không SMS/CallLog/GPS) | Cần tra cứu server | Cloud telemetry | Thu thập danh bạ/caller meta rộng | Tối thiểu nhưng cần gửi nội dung lên hệ thống | Khai báo bảo mật tùy app |
| **Phụ thuộc bên thứ 3 để cảnh báo gia đình** | **Điểm yếu** (Cần Telegram bot cho người thân) | Không cần ghép nối gia đình | App riêng 2 phía | App riêng 2 phía | Không cần ghép gia đình | App riêng |

---

## 2. Kết quả Dự kiến & Phân tích Trung thực trên 6 Tác vụ Chuẩn

| Tác vụ | Cơ chế quyết định sự khác biệt | Lợi thế của FamilyProtect | Hạn chế / Điểm thua trung thực của FamilyProtect |
|---|---|---|---|
| **1. Tin giả danh con đòi CK vào STK bạn con** | Phân biệt `Identity != Intent != Recipient` + nhắc gọi số cũ + checklist TK bên thứ 3 | **Thắng về quy trình quyết định:** Bấm quay số không tự coi là đã xác minh; giữ trạng thái `UNRESOLVED_HOLD_ACTION` nếu chưa kiểm tra tên chủ TK nhận. | Không thể tự tra cứu danh sách STK gian lận SIMO như app ngân hàng hoặc **nTrust**. |
| **2. Số điện thoại mới chưa từng bị báo cáo cộng đồng** | Blacklist cục bộ/cộng đồng chưa có dữ liệu | **Thắng về an toàn vùng xám:** Không báo "An toàn", chuyển sang phân tích hành vi/tình huống (`AdaptiveVerification`) và khuyến nghị xác minh độc lập. | Thua **Truecaller / nTrust** về tỷ lệ nhận diện ngay lập tức nếu số đó đã bị nhiều người dùng báo cáo trước đó. |
| **3. Gọi lại người thân nhưng không nghe máy** | Phương án dự phòng (`Fallback`) khi `UNREACHABLE` | **Thắng:** Chuyển sang `CROSS_VERIFY`, giữ tạm dừng, và gửi thẻ `CROSS_VERIFICATION` cho người hỗ trợ hoặc hỏi chéo người thứ 2 (không broadcast). | Người hỗ trợ hiện cần dùng **Telegram** (chưa có app supporter riêng); nếu bố mẹ chưa pair Telegram thì vẫn phải gọi số tin cậy khác bằng tay. |
| **4. Yêu cầu sinh trắc học qua link + chữ không dấu/viết tắt** | Chuẩn hóa tiếng Việt không dấu + `TrustedDirectory` | **Hòa–Thắng ở tầng giải thích:** Vẫn nhận diện `100%` trên `18` mẫu `biometric` held-out (`Phase4`) và đưa thẳng về tổng đài/domain `.gov.vn`/`.com.vn` trong `TrustedDirectory`. | Với tin chuyển tiền `vietqr_transfer` chỉ dùng văn bản không có link/SĐT, tỷ lệ bắt của engine rule hiện đạt `56.3%` nếu chưa quét ảnh VietQR trực tiếp. |
| **5. Mất kết nối Internet hoàn toàn** | Chạy cục bộ 100% tại máy (`Local-first`) | **Thắng các app phụ thuộc cloud:** `VietnameseRiskEngine` (`p95 = 0.248ms`), `TrustedDirectory`, `TrustedContactDialUseCase`, và gợi ý bí mật mã hóa AES-GCM hoạt động nguyên vẹn offline; yêu cầu hỗ trợ tự xếp hàng `SupportOutbox`. | Không thể mở rộng link rút gọn trực tuyến (`checkUrl` trả `PARTIAL`) hay đồng bộ danh sách chặn mới khi mất mạng. |
| **6. Người dùng từ chối chia sẻ nguyên văn tin nhắn/ảnh chụp** | Cho phép kiểm tra tại máy độc lập với chia sẻ gia đình (`PrivacyPolicyEngine`) | **Thắng:** Mọi kiểm tra cục bộ + xác minh gia đình hoạt động hoàn toàn không cần đăng nhập hay bật chia sẻ; thẻ nhờ xem tự cắt bỏ OTP/STK/URL đầy đủ và không bao giờ gửi `secretQuestion`. | Nếu user tắt cả `shareHelpRequestsEnabled`, luồng hỏi chéo Telegram đương nhiên không gửi đi được (hành vi trung thực theo lựa chọn riêng tư). |

---

## 3. Kết luận Chiến lược từ Thực nghiệm C

1. **FamilyProtect không nên cạnh tranh trực diện về quy mô CSĐL số rác với Truecaller / nTrust / ScamShield** hay năng lực hệ điều hành/ngân hàng (Android OS / SIMO).
2. **Vị trí sản phẩm hợp lý và bền vững:** Là **lớp bảo vệ quyết định gia đình chạy tại máy (*Local-first Family Decision Layer*)** giúp người lớn tuổi kiểm chứng đúng *Identity — Intent — Recipient — Official Channel* trước khi bấm chuyển tiền hoặc cài `.apk`, kết hợp hỏi chéo gia đình minh bạch và tôn trọng quyền riêng tư.
