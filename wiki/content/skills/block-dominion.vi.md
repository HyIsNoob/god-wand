---
title: 'Block Dominion'
---

Nhấc và điều khiển tối đa `blockDominionCapacity` (mặc định 48, chỉnh 4–96) block xung quanh (skin AUTO: **Command Staff**, do PiuPiu2097 đề xuất):

- **Bật & gom block:** Nhấn **Shift + Chuột trái** để bật hoặc tắt. Bấm Chuột trái vào block để nhấc lên quỹ đạo, hoặc bấm vào không khí để kéo cùng lúc tối đa 24 block từ mặt đất, tường hay trụ gần đó.
- **Sky Pillar (`2x Shift`):** Nhấn đúp **Shift** trên mặt đất (từ 4 block trở lên) để dựng cột đá tạm dưới chân cao tới 48 block. Nhấn đúp **Shift** lần nữa để dừng hoặc thu hồi, nhấn **Space** để bật nhảy, hoặc **nhấn đúp Space** để gom cả cột thành **Block Wings**.
- **Block Wings & Chém cánh khi bay:** **Nhấn đúp Space** (từ 6 block) để mở Block Wings. Nhấn **Shift + Space** để đổi giữa **Lơ lửng (Hover)** và **Lướt (Glide)**, giữ **Ctrl** hoặc **Space** để tăng tốc, hoặc giữ **Shift + Chuột phải** để thả mưa block xuống kẻ địch bên dưới. Lướt tốc độ cao qua mob sẽ chém xuyên qua chúng bằng cánh. Bạn có thể chỉnh tốc độ bay tối đa qua thanh **Wing Max Speed** (`blockDominionWingMaxSpeedBps`, `20–100 blocks/s`, mặc định `62`) trong **K** hoặc `/godwand config wingMaxSpeed`.
- **Hero Landing & Meteor Dive 3 tầng:** Đáp đất từ trên cao tạo sóng xung kích hất tung mặt đất. Nhìn thẳng xuống khi đang bay sẽ lao bổ nhào qua 3 tầng sức mạnh cho đến đòn **Cataclysm**. Mặc định (`blockDominionLandingCooldown: true`) cú đáp sẽ kích hoạt hồi chiêu; chủ server cũng có thể giới hạn thời gian bay qua `blockDominionWingMaxTicks`.
- **Monolith Cage:** Bấm Chuột trái vào mob (tốn 8 block) để nhấc bổng và nhốt vào lồng đá giữa không trung (tự phóng to theo mob/boss lớn), rồi đâm xuyên từ 6 hướng bằng thương đá.
- **Bắn đơn, bắn liên thanh & khiên tự động:** Bấm Chuột phải để bắn 1 block hoặc giữ để xả liên thanh (`blockDominionDamage` = 45.0, `blockDominionBlastRadius` = 2.5, `blockDominionCraterRadius` = 1.8, `blockDominionProjectileSpeed` = 3.2). Các block xoay quanh bạn tự động đỡ đòn và phản lại đạn của kẻ địch.
- **Chế độ an toàn (Safe Mode):** Khi tắt `terrainDamage` hoặc `blockDominionTerrainDamage`, kỹ năng sẽ tạo block tạm thay vì lấy/phá block trong thế giới, vẫn gây sát thương nhưng không tạo hố và tự biến mất sạch sẽ khi tắt.
- **Hồi chiêu:** `blockDominionCooldownTicks` (4 giây / 80 tick) sau khi tắt kỹ năng, đáp từ cú bổ nhào hoặc hết giới hạn thời gian bay.
