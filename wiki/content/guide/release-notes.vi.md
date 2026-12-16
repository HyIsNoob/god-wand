---
title: 'Ghi chú phát hành'
---

## 1.10.0

- **Kỹ năng mới #13: Crimson Shrine (Trang 2):** Giữ chuột phải để chém chuỗi Rend, chuột trái để Cleave, hoặc giữ cả hai rồi thả khi tụ đầy để tung World Slash. Shift + chuột phải mở miếu, một lãnh địa mở ngập tràn nhát chém.
- **Lãnh địa mới: Event Horizon (Purple):** Shift + chuột phải kéo kẻ địch gần đó vào một khoảng hư vô khép kín, nơi chúng không thể di chuyển hay phản đòn. Kết liễu bằng Blue, Red hoặc Hollow Purple.
- **Nhạc lãnh địa:** Cả hai lãnh địa có cắt cảnh và nhạc riêng. Chỉnh **Domain BGM** trong `K` (0% vẫn giữ hiệu ứng âm thanh).
- **Tốc độ bay Block Wings:** Thêm thanh chỉnh **Wing Max Speed** (`20–100 blocks/s`) trong `K`, kèm bản cập nhật model Crimson Shrine mới.
- **Chế độ Lite mượt hơn** cho Purple và Ice Domain trên 26.3, cùng toàn bộ bản sửa lỗi của 1.9.3.
- Mây không còn che hiệu ứng kỹ năng trên Forge 1.20.1 và NeoForge 1.21.1, nhân vật không còn biến mất trong cảnh mở Event Horizon khi dùng Distant Horizons, và các resource pack chỉnh giao diện (như Immersive Interface) không còn lỗi khi tải trên 1.21.11 và 26.x.

## 1.9.3

- Sửa lỗi hình ảnh khi dùng Distant Horizons trên Forge 1.20.1.
- Sửa lỗi không dùng được chiêu Ice Domain sau khi đổi thế giới.
- Sửa lỗi Alastor Wand hiện sai model.
- Thêm bảng hướng dẫn điều khiển trên màn hình cho Ice Domain.

## 1.9.0 Và 1.8.x

- **1.9.0 — Kỹ năng mới #12: Ice Domain (Trang 2):** Mở ra một mái vòm pha lê 160 khối với đoạn cắt cảnh, nhạc nền và không gian lặp lại riêng. Bên trong **Mái vòm thời gian** (`iceTimeScale` mặc định `0.0` Dừng toàn bộ thời gian, có thể điều chỉnh `0.0-1.0` sống ở `K` -> Máy chủ), mob, người chơi khác (di chuyển + xoay), mũi tên, ném đạn, mưa/snow, và các hạt (FIFO-giới hạn ở `600` Đầy / `200` Lite) đóng băng hoặc bò trong khi mục tiêu bị giữ run lên với tông màu xanh băng, đám đông sắp chết sẽ chết sạch sẽ và xác sống không bị thiêu rụi dưới bầu trời đêm của miền. Bao gồm ba chiêu thức chiến đấu có thể sử dụng được cả trong và ngoài miền theo mặc định (`iceMovesWithoutDomain: true`): **Frost Lance** (`LMB`), **Slash** (`Sneak + LMB`), Và **Frost Aura** (`Hold RMB`), cộng với khả năng rã đông trơn tru an toàn khi va chạm trở lại khối ban đầu khi kết thúc (`Sneak + RMB` kết thúc sớm). Thêm 18 khóa cấu hình máy chủ (`ice*`), 3 khóa máy khách (`liteVfx`, `iceCutscene`, `iceMoveCameras`) và **Phần bổ sung công khai API v3**.
- **1.9.0 — VFX Chất lượng (`Full` / `Lite`), Fabric Trình tải >=0.19.3 & Sửa lỗi:** Đã thêm thời gian thực **VFX Chất lượng (`Full` / `Lite`)** TRONG `K` -> Khách hàng (`liteVfx`) cộng GPU bộ nhớ đệm tĩnh và hàng đợi băng giá của máy chủ được lập ngân sách; hạ xuống Fabric Yêu cầu về trình tải trên `1.21.11`, `26.1.2`, Và `26.3` ĐẾN `>=0.19.3` (số 9); tăng sát thương **Thiên thạch lặn** và hạ cánh an toàn, mở rộng trùm được sửa đổi & hỗ trợ hộp sát thương nhiều phần, bảo quản nước trong **Sword Rain** miệng núi lửa & cải tiến PvP Sword Rain so với Block Dominion che chắn, làm rõ Hollow Nuke & Block Dominion hướng dẫn và cố định Hollow Purplevấn đề về hình vuông và hồi sinh của xoáy đen Voronoi, mũi tên/snowball đà & khả năng hiển thị gần camera trong thời gian chậm lại, núi dốc Ice Domain cắt tấm đất, 1.20.1 đoạn cắt cảnh HUD & Slash khả năng hiển thị thanh kiếm, và Supernova sáng tạo/totem séc.
- **1.8.4 Điểm nổi bật:** Đã thêm **Alastor Wand** da (`ALASTOR_WAND`), 4 tab `K` Màn hình cấu hình trực tiếp OP Cài đặt bổ trợ và đồng bộ hóa máy chủ cấp 4, Hollow Purple đại tu (bắn điện tích một phần, chùm tia 120b, xoáy tối VFX, tư thế chắp hai tay) và `dominionAutoDefense` / `dominionCutsceneWings` chuyển đổi.
- **1.8.3 đồng hành Sword Rain & Silent Gate Tính chẵn lẻ:** Thực thể/companion phôi (bao gồm cả Touhou Little Maid khi sát thương địa hình được kích hoạt trong cài đặt bổ trợ) hiện gây ra toàn bộ quy mô người chơi Sword Rain sự phá hủy (miệng hố mưa, miệng núi lửa 開天 chính + khe nứt 160 khối + mặt đất cháy xém và cả hai sườn sườn) và toàn bộ Silent Gate đập + bán kính miệng núi lửa bằng cách sử dụng hàng đợi miệng núi lửa theo ngân sách thời gian của máy chủ.
- **1.8.2 Tiện ích bổ sung chính thức - God Wand: Touhou Little Maid Tương thích:** Phát hành vào CurseForge (`https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat`) vì Forge 1.20.1 & NeoForge 1.21.1 (yêu cầu God Wand 1.8.1+ và Touhou Little Maid).
- **1.8.2 Hiệu suất nhiều người chơi & đổ bóng:** Việc khắc máy chủ theo ngân sách thời gian và bộ đệm ẩn máy khách mỗi lần diễn xuất bị cô lập tạo nên sự chồng chéo **Sword Rain**, **Fuga**, Và **Supernova** diễn xuất mượt mà hơn trên các máy chủ chuyên dụng và với gói đổ bóng; Fuga các khối được tính tham chiếu trên các lần thực hiện đồng thời và các lần thực hiện đang hoạt động sẽ đồng bộ hóa với những người chơi đến ở giai đoạn giữa.
- **1.8.2 Spatial Path "Vô cực" & Hạ cánh an toàn:** Spatial Path giờ đây sẽ vô hiệu hóa các Creepers gần đó, chặn các cuộc tấn công sắp tới từ Guardians, Elder Guardians, Creepers và Wardens (bao gồm cả Sonic Boom) và dừng khắc khối hạ cánh dưới chân bạn khi rơi xuống.
- **1.8.2 Block Dominion Bộ điều khiển, Wingbeats & Sửa lỗi:** Hỗ trợ mod bộ điều khiển đầy đủ (Controlify / Có thể điều khiển) với thời gian nhấn đúp rộng hơn; Nhịp đập cánh chủ động mạnh hơn với phần thân dọc đồng bộ nhấp nhô khi Idle Hover Perch tắt; da đầu lớp 2 cố định/hat (Lớp da 3D) căn chỉnh trên tất cả các phiên bản; đàn áp vani Elytra lướt trong Block Wings, Sky Pillarvà các đoạn cắt cảnh; fixed Sky Pillar lén lút cạnh; và Addon cứng lại API đạn/companion quy tắc.
- **1.8.1 Kiểu đũa phép nắm tay (tay trần) & `/godwand config` Lệnh:** Sử dụng tất cả 12 kỹ năng bằng tay không trong khi vẫn giữ cây đũa phép trong kho (`wandSkin: "FIST"`); sống OP Cấp 4 `/godwand config` chuyển đổi/reload không cần khởi động lại; Cá rô di chuột nhàn rỗi & Nhịp đập cánh hoạt động (`dominionWingPerch`); không bắt buộc `blockDominionAllowUnbreakable`; Purple Hướng dẫn điều khiển HUD (`dominionGuide`); Công thức chế tạo Trứng Rồng; và mịn màng Iris/Oculus & 1.21.11 / trình đổ bóng 26.x.
- **1.8.0 Kỹ năng mới #11 - Sword Rain (Cột mốc 100 nghìn lượt tải xuống!):** Lên tới 1.200 thanh kiếm linh hồn vàng, **開天** kết liễu & khe nứt, Block Wings PvP THĂNG BẰNG (`blockDominionWingMaxTicks`, `blockDominionLandingCooldown`) và Bánh xe kỹ năng nhiều trang.
- **Bảng phản hồi Discord & Cộng đồng:** Tham gia Discord tại https://discord.gg/YdGpmXz7zu hoặc đề xuất và biểu quyết những ý tưởng mới tại https://hyisnoob.featurebase.app.

[Xem toàn bộ nhật ký thay đổi ngược dòng](https://github.com/HyIsNoob/god-wand/blob/main/CHANGELOG.md).
