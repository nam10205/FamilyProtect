# FamilyProtect Design System — Human-Centered Scam Intervention (MASTER)

## 1. Product Positioning & Principles
- **Tagline:** *Để người thân luôn có thể giúp nhau đúng lúc.* ("So loved ones can always step in at the right time.")
- **Three Pillars:**
  1. **Proactive Protection:** Surface risks when they happen (call + banking app, unknown link/APK, contextual alerts) without forcing seniors to remember to open the app.
  2. **Family Intervention:** One-tap handoff and collaborative in-app helper mode (saved-number calling works offline even when relatives do not install the app; Telegram kept as automatic fallback).
  3. **Intelligent Verification:** State-machine & evidence-based planner runs silently underneath — never expose state-machine/architecture terms on the UI.

## 2. Color Tokens (Warm Guardian Editorial Palette)
| Token | Hex | Role |
|---|---|---|
| `Fp.Bg` | `#F5F2EA` | Warm Ivory primary canvas |
| `Fp.BgDeep` | `#EAE5D9` | Quiet tonal surface |
| `Fp.Paper` | `#FDFCF9` | Elevated surface for focal cards only |
| `Fp.Brand` | `#193F36` | Deep Forest primary trust & action |
| `Fp.BrandDark` | `#122E27` | Pressed state |
| `Fp.SageSoft` | `#E7EFE5` | Soft reassurance background |
| `Fp.Terracotta` | `#D46A43` | Warm human accent |
| `Fp.Ink` | `#202924` | Primary text (>12:1 contrast on Ivory) |
| `Fp.Ink2` | `#535E57` | Secondary text (>5.7:1 contrast on Ivory) |
| `Fp.Warn` / `Fp.WarnTint` | `#9A580C` / `#FBF3E4` | Cautionary guidance |
| `Fp.Danger` / `Fp.DangerTint` | `#B32D27` / `#FDF1F0` | **Reserved strictly for real emergencies** |

## 3. Typography (Be Vietnam Pro — Refined Compact Default Scale)
- Allowed weights: **`Regular` (400), `Medium` (500), `SemiBold` (600)**. Avoid heavy `Bold` overuse.
- Hero / Display screen titles: `20sp–22sp` (`FpType.Display` = `20sp`, `FpType.Hero` = `22sp`). Seniors needing larger text can enable `LARGE` (1.12x) or `EXTRA_LARGE` (1.24x) in Settings.
- Headline / Title: `17.5sp` (`Headline`) / `15.5sp` (`Title`).
- Body copy: `14.5sp` (`FpType.Body`), captions `12sp–13sp`.
- Phone numbers, currency figures, and step counters: enable `fontFeatureSettings = "tnum"`.

## 4. Layout & Interaction Constraints (Section 11 + UI/UX Pro Max Jetpack Compose)
- **One Goal Per Task Screen:** Max 1 Primary CTA (`Tone.Primary` or `Tone.Danger`), 1–2 Secondary CTAs.
- **Scannable Copy:** Headlines ideally 3–8 words; descriptions max 2 short sentences.
- **Anti-Card-Soup:** Never wrap every group in a card and never nest cards inside cards. Prefer open canvas typography + subtle `Divider()` hairlines (`1.dp`, `Fp.Line`), reserving `Fp.Paper` for 1 focal hero or primary contact card.
- **Spacing & Targets:** Screen horizontal margin `16dp–20dp`; section spacing `24dp–32dp`; minimum interactive target `48dp` (`56dp` for primary CTAs); minimum `8dp` gap between adjacent touch targets.
- **Safe Areas & Flat Trees:** Respect `statusBarsPadding`, `navigationBarsPadding`, `imePadding`; avoid deep `Box -> Column -> Box` nesting; never use emoji as icons (strictly `FpIcons.*` vector paths); provide explicit `contentDescription` / `semantics`.
- **Progressive Disclosure:** Hide technical signals, AI cues, and secondary reasons inside `CollapsibleDisclosure("Vì sao có cảnh báo này?")`.

## 5. Human Vietnamese UI Dictionary
| Technical / Old Term | Natural Human UI Term |
|---|---|
| `Phiên xác minh` | `Kiểm tra yêu cầu` (or contextual calm headline like `Chưa nên chuyển tiền`) |
| `Mở Phiên xác minh từng bước` | `Kiểm tra ngay` |
| `Đội ngũ xác minh của bạn` | `Người thân của bạn` |
| `Xác minh chéo` | `Nhờ người thân khác` |
| `Hạng mục cần kiểm chứng` | `Cần kiểm tra` |
| `Cập nhật trạng thái từ máy chủ` | Auto-refresh silently; show `Thử lại` only on error |
| `Chưa đủ bằng chứng xác minh` | `Chưa xác nhận được` |
| `Dữ liệu chia sẻ & Đồng thuận 2 chiều` | `Quyền riêng tư` |
| `Phân biệt 5 lớp danh tính gia đình` | Inside `Trợ giúp` (`Cách phân biệt thông tin gia đình`) |
| `Góc nhìn người hỗ trợ (Telegram)` | `Chế độ người hỗ trợ` (in-app mode; Telegram stays fallback) |
| Tab 2 (`Xác minh`) | `Kiểm tra` / `Check` (`FpIcons.Search`) |

## 6. Home Screen Architecture (Vibrant Hero + 2x2 Utility Grid)
- **Hero (`HomeUiMode`):** Signature Deep Forest (`Fp.Brand`) or active intervention/supporter alert banner with clear shield status pill and 2 side-by-side CTAs (`Kiểm tra ngay` + `Gọi người thân`).
- **Tiện ích chính (2x2 Grid):** `Kiểm tra lừa đảo`, `Xác minh gia đình`, `Hỗ trợ người thân`, `Bảo vệ máy` — immediate discoverability of core app value without card clutter.
- **Footer:** Compact `Người thân tin cậy` quick dial strip + 2-column footer pills (`Cẩm nang`, `Tôi gặp sự cố`).
