---
title: 'Điều khiển và lệnh'
---

## Điều khiển

- **Giữ V:** Mở Bánh xe Kỹ năng nhiều trang (10 kỹ năng mỗi trang - Trang 2 bao gồm **Sword Rain**, **Ice Domain** và **Crimson Shrine**; cuộn, nhấp chuột `< / >`, hoặc nhấn `A`/`D`/`←`/`→`/`Tab` để chuyển trang). Bạn cũng có thể liên kết **Kỹ năng tiếp theo** và **Kỹ năng trước** trong Tùy chọn -> Điều khiển -> Liên kết phím -> God Wand (đối với bàn phím hoặc gamepad).
- **Nhấp chuột phải:** Sử dụng kỹ năng đã chọn (chạm/hold tính phí; yêu cầu Silent Gate hoặc Sword Rain trong khi chờ đợi; giữ cho màu đỏ trong Purple cách thức; chặn lửa hoặc giữ một cú vô lê nhanh Block Dominion; giữ cho **Frost Aura** TRONG Ice Domain; **Lén lút + Nhấp chuột phải** diễn xuất hoặc kết thúc Ice Domain).
- **Nhấp chuột trái:**
  - TRONG **Purple**: giữ cho Xanh; giữ cùng với Nhấp chuột phải cho Purple quả cầu.
  - TRONG **Block Dominion**: `Shift + Left-Click` bật nó lên/off; Nhấp chuột trái để nâng một khối, kéo tối đa 24 khối khỏi mặt đất/walls/pillars (nhắm vào không trung) hoặc bẫy mob trong Monolith Cage (8 khối).
  - TRONG **Ice Domain**: Nhấp chuột trái khởi chạy **Frost Lance**; `Sneak + Left-Click` kích hoạt **Slash** (hoặc Nhấp chuột trái trong khi giữ Frost Aura).
  - Với **Crimson Shrine**: chuột trái để **Cleave** (giữ để lướt); giữ chuột phải để chém chuỗi **Rend**; giữ cả hai rồi thả khi tụ đầy để tung **World Slash**; `Shift + chuột phải` mở hoặc đóng miếu.
  - Với **Purple**: `Shift + chuột phải` mở hoặc đóng **Event Horizon**.
  - Ở tất cả các chế độ khác: tấn công cận chiến thông thường gây 5 sát thương.
- **Nhấn đúp Space (Block Dominion, 6+ khối):** Trải hoặc gấp Block Wings (`Shift + Space` di chuột/Glide, `Ctrl` hoặc `Space` tăng cường, `Shift + Right-Click` mưa rơi xuống, nhìn thẳng xuống trong khi bay để lặn sao băng).
- **Nhấn đúp Shift (Block Dominion, hơn 4 khối):** Tăng, dừng hoặc thu hồi tạm thời **Sky Pillar** (4–48 khối). Nhấn `Space` nhảy ra ngoài, hoặc `Double-tap Space` để gọi lại tất cả các khối trụ thẳng vào Block Wings.
- **K:** Mở menu cài đặt 4 tab (hình cây đũa phép, **VFX Chất lượng đầy đủ/Lite**, Đoạn cắt cảnh, Camera di chuyển trên băng, Âm lượng âm thanh kỹ năng, Kỹ năng HUD, Hướng dẫn điều khiển, Tay trần, Độ giật màu đỏ, Purple: Ngôi thứ ba, hiệu ứng hình ảnh, cộng với trực tiếp OP Điều chỉnh máy chủ cấp 4).
- **Shift:** Hình thức cầu tạm tại Spatial Path; Hủy bỏ Silent Gate trong khi hình thành, Sword Rain trong khi chờ đợi hoặc sạc Đỏ; kết hợp với Click chuột phải để cast/end Ice Domain hoặc Nhấp chuột trái để Slash.
- **Esc hoặc F5 trong một đoạn cắt cảnh:** Bỏ qua camera đoạn cắt cảnh (`Esc` cũng hủy bỏ Sword Rain trong khi chờ đợi).

## Lệnh quản trị

- `/godwand lock <skill>` (OP Cấp độ 2): Khóa cây đũa phép vào một kỹ năng (`spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`).
- `/godwand unlock` (OP Cấp độ 2): Mở khóa cây đũa phép đang cầm.
- `/godwand reset_cooldowns [players]` (OP Cấp 4): Xóa tất cả thời gian hồi chiêu của kỹ năng ngay lập tức.
- `/godwand config status` / `/godwand config reload` (OP Cấp 4): Hiển thị cài đặt máy chủ trực tiếp hiện tại hoặc tải lại `config/godwand-server.json` mà không cần khởi động lại.
- `/godwand config <terrainDamage|pvp|allowUnbreakable|landingCooldown> <true|false>` (OP cấp 4): Bật/tắt trực tiếp các tùy chọn máy chủ chính và lưu vào `godwand-server.json`.
- `/godwand config spellTargets <no_pets|all|hostile>` | `damageMultiplier <0..100>` | `cooldownMultiplier <0..100>` | `wingMaxSeconds <0..3600>` | `skill <enable|disable> <skill>` (OP cấp 4): Điều chỉnh mục tiêu, hệ số, bộ hẹn giờ Block Wings hoặc bật/tắt kỹ năng trực tiếp.
