---
title: 'Crimson Shrine'
---

Mới trong 1.10.0. Nằm ở **Trang 2 của Bánh xe Kỹ năng**. Bộ chiêu chém cận chiến kèm một lãnh địa mở:

- **Rend (giữ Chuột phải):** Chuỗi chém nhanh kết thúc bằng một nhát kết liễu mạnh hơn. Các nhát đầu đánh đau hơn khi lãnh địa đang mở. Hồi chiêu: `rendCooldownTicks` (4 giây).
- **Cleave (Chuột trái, giữ để lướt):** Nhát chém nặng vào mục tiêu. Nếu mob trúng đòn còn sống, các nhát chém truy kích tự động sẽ bám theo hất tung và chém bồi liên tục; khi đang mở lãnh địa, Cleave còn chém lan sang tối đa 6 kẻ địch trong bán kính 10 block. Hồi chiêu: `cleaveCooldownTicks` (6 giây).
- **World Slash (giữ Chuột trái + Chuột phải):** Thả khi tụ đầy để tung một nhát chém khổng lồ vươn xa tới 192 block. Hồi chiêu: `worldCooldownTicks` (mặc định 75 giây).
- **Crimson Shrine (Shift + Chuột phải):** Mở lãnh địa mở (rộng tới 100 block) có cắt cảnh và nhạc riêng, liên tục xả nhát chém tự động lên mọi kẻ địch bên trong suốt `shrineDomainTicks` (30 giây). Ấn **Shift + Chuột phải** lần nữa để đóng sớm. Hồi chiêu: `shrineCooldownTicks` (mặc định 180 giây).
- **Địa hình:** `rendTerrain`, `cleaveTerrain`, `worldSlashTerrain` và `shrineTerrain` (đều bật mặc định) cho phép từng chiêu cắt block. Tắt **Terrain Damage** sẽ chặn tất cả. `worldSlashUnbreakable` (mặc định tắt) cho World Slash cắt cả bedrock; khi bật, nhát chém xuyên đáy thế giới có thể khiến bạn rơi vào void.
- **Nhạc & Camera:** Chỉnh **Domain BGM** trong **K** (`0%` tắt nhạc nhưng vẫn giữ hiệu ứng âm thanh). Có thể bật/tắt **Crimson Shrine camera**, **Cleave camera** và **World Slash camera** trong **K** → Client.

## Giải thích các mức sát thương trong `K`

| Tên trong menu `K` | Key config | Mặc định | Tác dụng thực tế |
| --- | --- | --- | --- |
| **Rend / hit** | `rendDamage` | `12` | Sát thương các nhát đầu của chuỗi Rend khi ở ngoài lãnh địa. |
| **Rend in Shrine** | `rendDomainDamage` | `16` | Thay cho **Rend / hit** khi lãnh địa Crimson Shrine đang mở. |
| **Rend finisher** | `rendFinalDamage` | `24` | Sát thương nhát kết liễu cuối chuỗi Rend (áp dụng cả trong lẫn ngoài miếu). |
| **Cleave** | `cleaveDamage` | `22` | Sát thương nhát chém chính của Cleave. |
| **Cleave / follow-up** | `pursuitDamage` | `7` | Sát thương mỗi nhịp chém truy kích tự động bám theo mob còn sống sau khi trúng Cleave. |
| **Cleave / chain** | `chainDamage` | `9` | Sát thương đòn chém lan sang tối đa 6 kẻ địch gần đó (trong 10 block) — **chỉ kích hoạt khi đang mở lãnh địa**. |
| **World Slash** | `worldSlashDamage` | `1500` | Sát thương của đại chiêu World Slash khi tụ đầy. |
| **Shrine / hit** | `shrineDamage` | `6` | Sát thương mỗi đợt chém tự động của lãnh địa lên kẻ địch bên trong. |
