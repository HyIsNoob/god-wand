---
title: 'Crimson Shrine'
---

Mới trong 1.10.0. Nằm ở **trang 2 của bánh xe kỹ năng**. Bộ chiêu chém cận chiến kèm một lãnh địa mở:

- **Rend (giữ chuột phải):** Chuỗi chém nhanh, kết thúc bằng một nhát kết liễu mạnh hơn. `rendDamage` (12) mỗi nhát, `rendFinalDamage` (24) cho nhát cuối và `rendDomainDamage` (16) khi ở trong miếu. Hồi chiêu: `rendCooldownTicks` (4 giây / 80 tick).
- **Cleave (chuột trái, giữ để lướt):** Một nhát chém nặng kèm đòn truy kích và đòn lan. `cleaveDamage` (22), `pursuitDamage` (7) và `chainDamage` (9). Hồi chiêu: `cleaveCooldownTicks` (6 giây / 120 tick).
- **World Slash (giữ chuột trái + chuột phải):** Thả khi tụ đầy để tung một nhát chém khổng lồ. `worldSlashDamage` (1.500). Hồi chiêu: `worldCooldownTicks` (`-1` dùng mặc định 75 giây / 1500 tick).
- **Crimson Shrine (Shift + chuột phải):** Mở miếu với đoạn cắt cảnh và nhạc riêng. Đây là lãnh địa mở rộng tới 100 block quanh bạn, phủ kín khu vực bằng các nhát chém trong `shrineDomainTicks` (30 giây / 600 tick), mỗi nhát gây `shrineDamage` (6). Ấn lại để đóng sớm. Hồi chiêu: `shrineCooldownTicks` (`-1` dùng mặc định 180 giây / 3600 tick).
- **Địa hình:** `rendTerrain`, `cleaveTerrain`, `worldSlashTerrain` và `shrineTerrain` (đều là `true`) cho phép từng chiêu cắt block. Tắt `terrainDamage` sẽ chặn tất cả.
- **Nhạc:** Chỉnh **Domain BGM** trong `K`. Đặt 0% sẽ tắt nhạc nhưng vẫn giữ hiệu ứng âm thanh.
