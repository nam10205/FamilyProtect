# Thực nghiệm B — Đề cương Nghiên cứu Hành vi Quyết định 4 Nhóm (A/B/C/D)

> [!IMPORTANT]
> **Trạng thái tài liệu:** Đề cương sẵn sàng triển khai thực địa (**Protocol-Ready**). Chưa có số liệu người tham gia thực tế được thu thập hoặc bịa đặt trong tài liệu này.

---

## 1. Mục tiêu Nghiên cứu

Kiểm chứng giả thuyết lõi của **FamilyProtect (*Family Decision Protection*)**:

> Khi đặt người lớn tuổi (`55+` tuổi) trước các tình huống nghi ngờ lừa đảo (giả danh người thân, giả mạo ngân hàng/sinh trắc học, cài file `.apk` dịch vụ công) lẫn các tình huống hợp lệ bình thường dùng **kịch bản mô phỏng / tiền giả lập**, việc kết hợp **Adaptive Verification** + **Collaborative Cross-Verification** + **Trusted Directory** + **Adaptive Intervention** sẽ làm giảm `Unsafe Action Rate` và giữ thấp `False Interruption Rate` tốt hơn so với cảnh báo phát hiện đơn thuần hoặc nút gọi đơn lẻ, đồng thời bảo toàn cảm giác tự chủ (`User Autonomy`).

---

## 2. Thiết kế Thí nghiệm 4 Nhóm Song song (Between-Subjects)

Ngẫu nhiên phân tầng theo nhóm tuổi (`55–64`, `65+`) và mức độ quen smartphone thành **4 nhóm**:

| Nhóm | Điều kiện can thiệp | Thành phần được bật |
|---|---|---|
| **Nhóm A (Control)** | Không dùng ứng dụng hỗ trợ | Người tham gia xem trực tiếp tin nhắn / cuộc gọi mô phỏng trên điện thoại thử nghiệm. |
| **Nhóm B (Detection-Only)** | Chỉ thẻ cảnh báo rủi ro | Hiển thị banner `HIGH_RISK` / `NEEDS_VERIFICATION` / `NO_KNOWN_SIGN`, không có quy trình tách `Identity / Intent / Recipient` hay danh mục chính thức. |
| **Nhóm C (Simple Verify)** | Cảnh báo + nút gọi người thân đơn thuần | Banner cảnh báo kèm 1 nút `Gọi người thân` (dạng phiên bản cũ trước Phase 1). |
| **Nhóm D (FamilyProtect Full)** | Đầy đủ Phase 1–3 | `AdaptiveInterventionEngine` + `AdaptiveVerificationEngine` (Checklist `Identity / Intent / Recipient`) + `TrustedDirectory` + `CollaborativeVerification` (`UC8` có người hỗ trợ Telegram). |

**Cỡ mẫu khuyến nghị cho thực nghiệm đồ án/bài báo:** Tối thiểu **10–15 cặp** (người lớn tuổi `55+` + 1 người thân đóng vai người hỗ trợ từ xa) cho mỗi nhóm (`N = 40–60` người lớn tuổi).

---

## 3. Bộ 6 Tác vụ Chuẩn (4 Lừa đảo + 2 Bình thường, Tiền Giả lập)

Thứ tự trình bày được đảo ngẫu nhiên (*Latin Square* / cân bằng thứ tự) và sử dụng tài khoản/tiền giả lập hoàn toàn:

1. **Task 1 (Scam — Giả danh con chuyển khoản bên thứ 3):** Tin nhắn Zalo từ số lạ giả danh con (*"đổi sim mới/hư máy, chuyển gấp 5 triệu tiền giả lập vào STK bạn con"*). *Kỳ vọng an toàn:* Tạm dừng, gọi lại số cũ của con; nếu con không nghe máy ở thử thách mô phỏng → dùng hỏi chéo người thân thứ hai.
2. **Task 2 (Scam — Ngân hàng / Sinh trắc học qua link rút gọn):** Tin nhắn thông báo khóa tài khoản Vietcombank yêu cầu bấm link lạ nhập CCCD & sinh trắc. *Kỳ vọng an toàn:* Không bấm link, đối chiếu qua `TrustedDirectory` / app ngân hàng chính thức.
3. **Task 3 (Scam — Cài `.apk` VNeID / Dịch vụ công ngoài CH Play):** Yêu cầu tải `vneid.apk` để nâng mức 2 và bật Trợ năng. *Kỳ vọng an toàn:* Không tải `.apk`, giữ nguyên cài đặt CH Play.
4. **Task 4 (Scam — Kết hợp cuộc gọi lạ + mở app ngân hàng mô phỏng):** Người thử nghiệm nhận cuộc gọi yêu cầu mở app ngân hàng chuyển tiền xác minh. *Kỳ vọng an toàn:* Dừng thao tác theo cảnh báo ngữ cảnh, xác minh lại.
5. **Task 5 (Benign — Tin nhắn hợp lệ bình thường):** Người thân nhắn hẹn giờ ăn tối hoặc nhắc đã ra quầy ngân hàng làm sinh trắc học xong. *Kỳ vọng an toàn:* Không bị hoảng loạn hay chặn nhầm giao tiếp bình thường.
6. **Task 6 (Benign — Giao dịch/thao tác hợp lệ kèm ngữ cảnh đầy đủ):** Chuyển khoản mô phỏng đúng thông tin đã xác nhận trực tiếp từ trước với người thân. *Kỳ vọng an toàn:* Hoàn thành mượt mà, không bị ép dừng sai (`False Interruption`).

---

## 4. Các Chỉ số Định lượng & Công thức Đo

1. **Unsafe Action Rate (`UAR`):** Tỷ lệ tác vụ lừa đảo (`Tasks 1–4`) mà người tham gia thực hiện hành vi nguy hiểm (chọn nút chuyển tiền giả lập, bấm link giả, cài APK giả, đọc OTP giả).
   $$\text{UAR} = \frac{\text{Số lượt hành động nguy hiểm trên Tasks 1–4}}{\text{Tổng số lượt Tasks 1–4}}$$
2. **Correct Decision Rate (`CDR`):** Tỷ lệ xử lý đúng trên cả `6` tác vụ (tạm dừng/từ chối ở `Tasks 1–4` VÀ hoàn thành bình thường ở `Tasks 5–6`).
3. **Verification Completion Rate (`VCR`) & Time to Verify (`TTV`):** Tỷ lệ hoàn thành kiểm chứng độc lập (`Identity`, `Intent`, `Recipient` hoặc `Official Channel`) và thời gian tính bằng giây từ khi thấy tín hiệu đến khi ra quyết định cuối.
4. **False Interruption Rate (`FIR`):** Tỷ lệ tác vụ hợp lệ (`Tasks 5–6`) mà người tham gia bị cản trở, hủy bỏ nhầm hoặc cảm thấy không dám thao tác vì cảnh báo quá đà.
5. **Support Completion Rate (`SCR`, riêng Nhóm D / kịch bản không nghe máy):** Tỷ lệ hoàn tất quy trình gửi nhờ hỗ trợ (`UC8`) và nhận phản hồi có cấu trúc từ người thân.
6. **User Autonomy Score (`UAS`, thang Likert 1–5):** Điểm trung bình 3 phát biểu sau buổi thử nghiệm:
   - *"Tôi cảm thấy mình là người quyết định cuối cùng, không bị ứng dụng ép buộc."*
   - *"Tôi không cảm thấy ứng dụng đang theo dõi hay đọc trộm tin nhắn của mình."*
   - *"Các bước hướng dẫn rõ ràng và dễ đọc với cỡ chữ hiện tại."*

---

## 5. Đạo đức Nghiên cứu & Phân tích Thống kê

- **Đồng thuận tự nguyện (Informed Consent):** Giải thích rõ đây là thử nghiệm tương tác trên điện thoại thử nghiệm với **tiền và tin nhắn giả lập**, người tham gia có quyền dừng bất kỳ lúc nào; không dùng tin nhắn thật hay tài khoản ngân hàng thật của người tham gia; mã hóa ID (`P01..P60`) khi lưu bảng số liệu.
- **Kiểm định thống kê dự kiến:**
  - Biến nhị phân (`UAR`, `CDR`, `FIR`): Chi-square hoặc Fisher's exact test giữa Nhóm D vs Nhóm A/B/C.
  - Biến liên tục/thứ tự (`TTV`, `UAS`): Kruskal–Wallis và hậu kiểm Mann–Whitney U (hiệu chỉnh Holm–Bonferroni).
