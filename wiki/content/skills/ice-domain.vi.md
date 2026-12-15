---
title: 'Ice Domain'
---

Tìm thấy trên **Trang 2 của Bánh xe Kỹ năng**. Mở ra một `iceDomainRadiusBlocks` Vương quốc kết tinh (160 khối) với đoạn cắt cảnh, nhạc nền và không gian lặp lại của riêng nó:

- **Mái vòm thời gian (`Sneak + Right-click`):** Đúc (hoặc kết thúc sớm) mái vòm 160 khối kéo dài `iceDomainTicks` (60 giây / 1200 tích tắc). Bên trong, `iceTimeScale` (`0.0` mặc định toàn thời gian Dừng .. `1.0` tốc độ bình thường, có thể điều chỉnh trực tiếp `K`) dừng hoặc làm chậm mob, những người chơi khác (di chuyển + xoay), mũi tên, đạn ném, thời tiết và các hạt (`600` FIFO nắp đầy / `200` Lite). Các mục tiêu bị giữ sẽ rùng mình với tông màu xanh băng, đám đông sắp chết sẽ chết sạch sẽ và xác sống không bị thiêu rụi dưới bầu trời đêm của miền. Sương giá tan tạm thời sẽ trở lại khối ban đầu một cách sạch sẽ thông qua nhật ký liên tục an toàn khi va chạm; các cụm băng vĩnh viễn tùy chọn (`icePermanentClusters` = 5) vẫn còn khi kích hoạt sát thương địa hình.
- **Frost Lance (`Left-click`):** Tạo thành một ngọn thương pha lê trên cao lao vào mục tiêu, gây sát thương `iceDiveDamage` (24.0) AoE thiệt hại, tăng gai sương giá/crater khi sát thương địa hình được bật và đóng băng tấn công kẻ thù trong `iceFreezeTicks` (15 giây / 300 tích tắc). Thời gian hồi chiêu: `iceDiveCooldownTicks` (4 giây / 80 tích tắc).
- **Slash (`Sneak + Left-click`, hoặc `Left-click` trong khi giữ Frost Aura):** Vẽ một lưỡi dao băng và vỏ bọc để cắt 100 khối sâu rộng với vết nứt đông lạnh và dải ruy băng màu đỏ thẫm (`iceSlashDamage` = 40.0), phá vỡ các mục tiêu đã bị đóng băng và cắt sạch địa hình khi có thiệt hại về địa hình (khôi phục nước đóng băng khi tan băng). Thời gian hồi chiêu: `iceSlashCooldownTicks` (20 giây / 400 tích tắc).
- **Frost Aura (`Hold Right-click`):** Các kênh truyền sóng băng giá bên trong `iceAuraRadius` (16 khối), giao dịch `iceAuraDamage` (2.0) 5 lần/sec, đẩy lùi kẻ thù và đóng băng mục tiêu sau 3 xung (cũng hoạt động trên không trung). Thời gian hồi chiêu: `iceAuraCooldownTicks` (6 giây / 120 tích tắc) khi phát hành.
- **Di chuyển ra ngoài miền:** Theo mặc định (`iceMovesWithoutDomain: true`), Frost Lance, Slash, Và Frost Aura cũng có thể được sử dụng mà không cần kích hoạt Ice Domain.
- **Thời gian hồi chiêu:** `iceCooldownTicks` (120 giây / 2400 tích tắc) sau Ice Domain kết thúc.
