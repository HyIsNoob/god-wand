---
title: 'Điều khiển và lệnh'
---

## Điều khiển

- Triệu hồi Ea bằng [Enuma Elish](/skills/enuma-elish). Nhấp chuột phải để rút kiếm, ngắm khi sẵn sàng rồi nhấp lần nữa để phóng.
- [Radiant Ki](/skills/radiant-ki): giữ LMB để ngắm Flash Step, giữ RMB để tụ Ki Wave, nhấn LMB + RMB để bật Silver Sense, hoặc Shift + RMB để dùng World Sphere (RMB để ném).

- **Giữ V:** Mở Bánh xe Kỹ năng 2 trang (Trang 2 gồm **Sword Rain**, **Ice Domain**, **Crimson Shrine**, **Enuma Elish** và **Radiant Ki**; cuộn chuột, bấm `< / >` hoặc nhấn `A`/`D`/`←`/`→`/`Tab` để đổi trang). Bạn cũng có thể gán phím **Kỹ năng tiếp theo / trước** trong phần Cài đặt phím của Minecraft.
- **Phím skill chính / phụ (tuỳ chọn):** Gán trong Cài đặt phím của Minecraft để dùng phím thay chuột khi cầm gậy. Phím chính thay Chuột trái, phím phụ thay Chuột phải, giữ cả hai để dùng các skill cần hai nút.
- **Chuột phải:** Thi triển hoặc tụ kỹ năng đang chọn (ra lệnh cho Silent Gate / Sword Rain khi đang chờ; giữ để tụ **Red** ở Purple; bắn đơn hoặc giữ để bắn liên thanh ở Block Dominion; giữ để dùng **Frost Aura** ở Ice Domain; giữ để chém chuỗi **Rend** ở Crimson Shrine).
- **Chuột trái:**
  - **Crimson Shrine:** **Cleave** (giữ để lướt); giữ **Chuột trái + Chuột phải** rồi thả khi tụ đầy để tung **World Slash**.
  - **Ice Domain:** **Frost Lance**; **Shift + Chuột trái** để chém **Slash** (hoặc bấm Chuột trái khi đang giữ Frost Aura).
  - **Purple:** Giữ để gọi **Blue**; giữ **Chuột trái + Chuột phải** để bắn **Hollow Purple**.
  - **Block Dominion:** **Shift + Chuột trái** để bật/tắt; Chuột trái vào block để nhấc lên, bấm vào không khí để hút tối đa 24 block xung quanh, hoặc bấm vào mob để nhốt vào **Monolith Cage** (tốn 8 block).
  - **Kỹ năng khác:** Đánh cận chiến thường (5 sát thương).
- **Shift + Chuột phải:** Mở hoặc đóng **Crimson Shrine**, **Event Horizon** (ở chế độ Purple), hoặc **Ice Domain**; thả mưa block khi đang bay bằng Block Wings.
- **Nhấn đúp Space (Block Dominion, từ 6 block):** Mở hoặc thu **Block Wings** (`Shift + Space` đổi giữa Lơ lửng/Lướt, giữ `Ctrl` hoặc `Space` để tăng tốc, nhìn thẳng xuống khi bay để lao **Meteor Dive**).
- **Nhấn đúp Shift (Block Dominion, từ 4 block):** Dựng, dừng hoặc thu hồi **Sky Pillar** (nhấn `Space` để bật nhảy, hoặc **nhấn đúp Space** để gom cả cột thành Block Wings).
- **K:** Mở menu cài đặt 4 tab (skin trượng, **VFX Quality: Full / Lite**, cắt cảnh, âm lượng **Domain BGM** & âm thanh kỹ năng, HUD, bảng hướng dẫn và cài đặt máy chủ trực tiếp cho quản trị viên).
- **Shift:** Tạo cầu tạm khi bật Spatial Path; hủy Silent Gate lúc đang mở, hủy Sword Rain khi đang chờ, hủy Enuma Elish lúc đang triệu hồi (khi đã sẵn sàng thì để bay xuống) hoặc hủy tụ Red.
- **Esc hoặc F5:** Bỏ qua góc quay cắt cảnh đang phát (`Esc` cũng hủy Sword Rain khi đang chờ).

## Lệnh quản trị

- `/godwand lock <skill>` (OP 2): Khóa cây trượng đang cầm vào một kỹ năng (`spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`, `enuma_elish`, `ki`).
- `/godwand unlock` (OP 2): Mở khóa cây trượng đang cầm.
- `/godwand reset_cooldowns [players]` (OP 4): Xóa toàn bộ thời gian hồi chiêu ngay lập tức.
- `/godwand config status` / `/godwand config reload` (OP 4): Xem cấu hình máy chủ hiện tại hoặc tải lại `config/godwand-server.json` mà không cần khởi động lại.
- `/godwand config <terrainDamage|pvp|allowUnbreakable|landingCooldown> <true|false>` (OP 4): Bật/tắt nhanh các tùy chọn máy chủ chính.
- `/godwand config spellTargets <no_pets|all|hostile>` | `damageMultiplier <0..100>` | `cooldownMultiplier <0..100>` | `wingMaxSeconds <0..3600>` | `wingMaxSpeed <20..100>` | `skill <enable|disable> <skill>` (OP 4): Chỉnh mục tiêu, hệ số sát thương/hồi chiêu, giới hạn thời gian & tốc độ bay Block Wings, hoặc bật/tắt từng kỹ năng trực tiếp.
