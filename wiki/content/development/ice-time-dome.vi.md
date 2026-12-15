---
title: 'Ice Domain: mái vòm thời gian (ghi chú bàn giao)'
---

Yêu cầu của chủ sở hữu (09-12-2026): sau đoạn cắt cảnh, một mái vòm có hình dạng giống như một cái bát úp sẽ đóng lại trên miền. Dưới nó, mọi thứ ngoại trừ
người chơi chạy với thời gian chậm lại. A thanh trượt cấu hình đặt tốc độ: 0 là dừng toàn thời gian và 1 là tốc độ bình thường.

## Cách thức hoạt động

- `skill/IceTimeDome` nắm giữ các quy tắc chung:
  - Mái vòm được xây dựng từ đầu trong đoạn phim cắt cảnh 8 ("S8 mái vòm được xây dựng", `CURTAIN_START`..`CURTAIN_END`; cắt thành một tia chớp trắng, lướt vào trong đèo), và thời gian là
    được tổ chức từ `startedAt + CURTAIN_END`. Đường chuyền (cú sút 9) lướt qua nó mà không bị cắt.
  - Thời gian chậm lại (0 < tốc độ < 1) hoạt động theo cách của Sandevistan: mọi thứ vẫn tích tắc. `IceTimeMoveMixin` cân `Entity.move` và trọng lực, và
    `IceTimeProjectileMixin` điều chỉnh tốc độ của viên đạn khi đi vào và phản hồi lại khi rời đi. `IceTimeArrowMixin` khôi phục tốc độ
    khi đánh, gây sát thương. Chỉ có một điểm dừng hoàn toàn bỏ qua tích tắc.
  - Sinh vật sắp chết được miễn trừ nên chết thay vì treo cổ ở đó.
  - Vùng là cái bát phía trên chiều cao của vị trí đúc cộng với cột thẳng xuống từ vành của nó và một bức tường váy được vẽ ở đó.
  - `due(closed, now, s)` cho biết liệu một vật được giữ có di chuyển theo một tích tắc nhất định hay không. `partial(...)` cho biết nó được rút ra bao xa dọc theo dấu tích cuối cùng của nó.
  - Server và mọi client đều đếm các tích tắc của trò chơi như nhau nên thống nhất không gửi gói tin.
- Thanh trượt là `GodWandConfig.SERVER.iceTimeScale`, mặc định là 0. Nó nằm trong tab Máy chủ dưới dạng `gui.godwand.config.ice_time_scale`.
- **Máy chủ:** `IceTimeServerMixin` (`ServerLevel.tickNonPassenger` HEAD) hủy đánh dấu khi `IceDomainManager.timeHeld(entity)` là đúng.
- **Khách hàng:**
  - `IceTimeClientMixin` (`ClientLevel.tickNonPassenger`) bỏ qua các dấu tích tương tự.
  - `IceTimeRenderMixin` (`LevelRenderer.renderEntity`) hoán đổi trong tích tắc một phần bị chậm lại, do đó chuyển động chậm vẫn mượt mà.
  - `IceTimeParticleMixin` Và `IceParticleAccessor` giữ các hạt tại chỗ.
- **Miễn trừ:** người chơi và bất kỳ thực thể nào có người chơi.
  `tickDomainAura` (hiệu ứng làm chậm và đóng băng gần người điều khiển) hiện chỉ chạy khi thang đo là 1.
- **Thị giác:** `IceDomainDraw.emitDome` vẽ một bán cầu có nhiều mặt buông xuống từ đỉnh (`curtainDrop`), với cạnh rơi sáng,
  những khuôn mặt lấp lánh, ánh sáng chạy dọc các đường nối và những góc lấp lánh. Nó mờ dần trong nửa đầu của quá trình tan băng.

## Chưa xong / tiếp theo

- **Mưa** bên trong mái vòm vẫn rơi. Thời tiết Vanilla được vẽ trên mỗi cột từ số lần đánh dấu của cấp độ, vì vậy nó cần kết xuất thời tiết
  mixin, hoặc những vệt đông lạnh của chính chúng ta được vẽ bằng cơn mưa vani tránh khỏi mái vòm.
- **Đám đông AI** chạy hết tốc lực trong thời gian bị chậm lại (tấn công, xoay người). của Sandevistan MobEntityMixin Và LookControlMixin làm chậm những cái đó.
- **Các thực thể khối** (lò nung, phễu), chất lỏng và các dấu tích ngẫu nhiên không được giữ lại.
- **Cổng:** mixin chỉ được đăng ký trong 1.21.1 Fabric Và NeoForge json. TRÊN 1.21.11 và 26.x, trình kết xuất đã chuyển sang kết xuất
  tiểu bang và `ParticleEngine` đã thay đổi, vì vậy mỗi cổng cần có các móc nối riêng trước khi các mixin được thêm vào json của nó.
- **Cắt cảnh:** mái vòm chưa có camera quay riêng. Nó xuất hiện trong góc nhìn của người chơi ngay sau đoạn cắt cảnh.

## QA

`tools/ice-qa/IceDomainProbe` ném một viên kim cương và một mũi tên vào dưới mái vòm ở tên miền đánh dấu 60. Nó ghi lại
`ICE_QA TIME d=60/120 ... item=... arrow=...`. Với thang điểm 0, cả hai vị trí phải giống nhau ở d=60 và d=120.
