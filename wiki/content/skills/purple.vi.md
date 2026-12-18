---
title: 'Purple'
---

Hai quả cầu, một quả trong mỗi tay:

- **Màu xanh lam (nhấp chuột trái):** Quả cầu trọng lực 8 khối dọc theo mục tiêu của bạn bằng động lượng. Kéo mob vào bên trong `bluePullRadius` (8 khối), giao dịch `blueCoreDamage` (20) cứ sau 5 tích tắc (0.25 s) trong lõi 3 khối của nó và ăn địa hình lỏng lẻo bên trong `blueEatRadius` (5 khối, khi bật sát thương địa hình). Trở nên **sẵn sàng** sau khi giao dịch `blueReadyDamage` (50) thiệt hại thực sự (không quá mức cần thiết) hoặc `blueReadyKills` (3) giết chết; vòng chữ thập bên trong chuyển sang màu lục lam đậm. Buông bỏ trước khi sẵn sàng sẽ khiến nó biến mất. Buông ra khi sẵn sàng ném nó nhẹ nhàng về phía trước; nó trôi đến điểm dừng và neo lại `blueAnchorTicks` (8 giây / 160 tích tắc). Tại `blueChargeTicks` (8 giây / 160 tích tắc), một chiếc Blue sẵn sàng sẽ tự động neo trong khi một chiếc chưa sẵn sàng sẽ biến mất. Thời gian hồi chiêu: `blueCooldownTicks` (3 giây / 60 tích tắc), bắt đầu khi Blue biến mất.
- **Đỏ (giữ chuột phải):** Sạc đầy `redChargeTicks` (2.5 s/50 tích tắc); vòng chữ thập bên ngoài lấp đầy theo chiều kim đồng hồ và nhấp nháy khi đầy. Tiếp tục giữ bao lâu tùy thích (chạm < 0.3 /tick lên đến `redRange` (100 khối), khắc một `redTunnelRadius` (2 khối) đường hầm, giải quyết tối đa `redDamage` (500, tăng tỷ lệ 20%-100% mỗi lần sạc) với 3 tích tắc dừng trước khi bị đẩy lùi và phát nổ thành một `redCraterRadius` (5 khối) miệng núi lửa trên mặt đất hoặc ở phạm vi tối đa. Full Red đá lại người bắn (`redRecoil`). Thời gian hồi chiêu: `redCooldownTicks` (4 giây/80 tích tắc), bắt đầu khi bắn.
- **Đầy Purple:** A sạc đầy màu đỏ (trừ khi `purpleNeedsFullRed: false`) đánh một Blue đã sẵn sàng. A Blue đã sẵn sàng vươn tay ra `purpleAssist` (2) các khối bổ sung để đón quân Đỏ đi qua. Chơi Purple đoạn cắt cảnh, tăng lên 16 khối và phát nổ: xóa một quả cầu có bán kính `purpleRadius` (48 khối), nhuộm màu tím cho miệng núi lửa và gây sát thương `purpleDamage` (9,999) trong vòng 1.5x bán kính (72 khối). Hoạt động trên nhiều người chơi (Người chơi Amàu xanh của người chơi B + màu đỏ của người chơi B). Khóa cả màu xanh và đỏ cho `purpleCooldownTicks` (60 giây / 1200 tích tắc).
- **Bé nhỏ Purple:** Bất kỳ màu Đỏ nào khác thành Xanh lam (Xanh lam chưa sẵn sàng hoặc một phần Đỏ). Không có đoạn cắt cảnh; sau đó nổ tung tại chỗ 2.5 s (50 tích tắc). Kích thước và sát thương của miệng núi lửa tăng theo mức độ tích điện của Blue (0.4-0.8 hệ số, được chia tỷ lệ theo `smallPurpleStrength`). Vô hiệu hóa với `smallPurple: false`. Combo nhanh: bắn Đỏ, sau đó triệu hồi Xanh ngay trên đường đi của nó. Khóa cả xanh và đỏ cho 1/4 của `purpleCooldownTicks` (15 giây / 300 tích tắc).
- **Hollow Purple (giữ cả hai nút):** Giữ chuột trái và chuột phải cùng lúc. Hai quả cầu lao thẳng vào (gặp nhau lúc 0.9 s / 18 tích tắc, mở khóa khả năng kích hoạt sạc một phần sớm từ 40% đến 100% năng lượng) và đạt mức sạc đầy với chuông sẵn sàng + chuông báo lúc 2.5 s (50 tích tắc). Tự do nhìn xung quanh trong tư thế chắp hai tay (tự động chuyển sang người thứ ba khi `blueRedThirdPerson` đang bật); nhả một trong hai nút sau 0.9 s để bắn thẳng về phía trước 2.0 khối/tick cho tối đa 120 khối, tạo ra đường hầm 5 khối và xử lý `purpleDamage * 0.2 * smallPurpleStrength` (1,999.8 khi sạc đầy). Phát hành trước 0.9 s hủy bỏ mà không có thời gian hồi chiêu. Nhấn cả hai nút bên trong 0.3 s (gia hạn đầu vào 6 tích tắc) không bao giờ nhấp nháy riêng màu Xanh lam hoặc Đỏ. Khóa cả xanh và đỏ cho 1/4 của `purpleCooldownTicks` (15 giây / 300 tích tắc).
- ** Thời gian hồi chiêu HUD:** Chương trình `"Blue: 3s"` màu xanh lam, `"Red: 4s"` màu đỏ, hoặc `"Purple: 15s"` màu tím khi Purple đã khóa cả hai.

## Purple Nhiều người chơi (Người chơi Amàu xanh của người chơi B + màu đỏ của người chơi B)

- Của ai Purple: Đầy Purple = Cả hai (cả hai đều xem đoạn cắt cảnh) | Bé nhỏ Purple = Cả hai
- Gây sát thương, giết chết, XP, giọt: Đầy đủ Purple = B (Xạ thủ đỏ) | Bé nhỏ Purple = B
- Tiến bộ "Khối lượng tưởng tượng" (`purple`): Đầy Purple = Không (được trao bởi Small Purple & Purple hình cầu) | Bé nhỏ Purple = A và B
- Thăng cấp "Không, tôi sẽ thắng" (`purple_kill`): Đầy Purple = A và B (khi giết) | Bé nhỏ Purple = Không
- Là A và B tổn thương: Đầy đủ Purple = Không | Bé nhỏ Purple = Không
- Người chơi khác: Chỉ với `pvp` trên (cả hai)
- Thời gian hồi chiêu: Đầy đủ Purple = Cả hai đều bị khóa 60 giây | Bé nhỏ Purple = Cả hai đều bị khóa 15 giây

## Event Horizon (Mới trong 1.10.0)

- **Shift + chuột phải** khi cầm Purple sẽ mở một lãnh địa đóng. Sau đoạn cắt cảnh, bạn và kẻ địch trong bán kính ngang 48 block (cao tới 40 block phía trên và 16 block phía dưới, nên boss bay trên đầu cũng bị bắt) bị kéo vào một không gian hư vô riêng.
- Bên trong, kẻ địch không thể di chuyển, tấn công, dùng vật phẩm hay dùng kỹ năng trong `horizonDomainTicks` (20 giây / 400 tick). Bạn vẫn dùng Blue, Red và Hollow Purple lên chúng như bình thường.
- Bản thân lãnh địa không gây sát thương (`horizonDamage` = 0 mỗi giây) và không phá block. Bạn không bị khóa. Mọi người trở về chỗ cũ khi hết giờ, khi bạn ấn lại **Shift + chuột phải**, hoặc khi bạn chết hay rời đi.
- Hồi chiêu: `horizonCooldownTicks` (90 giây / 1800 tick). Chỉnh âm lượng nhạc bằng **Domain BGM** trong `K`.
