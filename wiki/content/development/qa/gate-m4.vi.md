---
title: 'Silent Gate  M4  QA (tư thế diễn viên, mí mắt, mana) - Fabric  1.21.1'
---

Chạy: xây dựng/gate-m4-run6.log (cuối cùng), các lần lặp trước đó run2..run5. Thế giới được khôi phục từ cổng-qa-nguyên sơ trước mỗi lần chạy; đầu dò dừng ở lệnh +20 (xây dựng tệp đánh dấu/fuga-qa/short). Trang tính: xây dựng/fuga-qa/gate-sheets-m4/ (build-0-80.png = khung 0..40 mỗi cặp đánh dấu, build-10/30/40/60/75/300.png, lệnh-6.png).

## Những gì đã được xây dựng

- GatePose (khách hàng/, không phải khách hàng/silentgate/: các tập tin Gate* tồn tại phẳng trong client/): dòng thời gian chung thuần túy (phải/left cánh tay, đầu) một cách dễ dàng (bắt đầu chậm, vượt quá ~3%, ổn định), tư thế cây đũa phép trong không gian thế giới (lơ lửng trước ngực, xoay quanh trục cẳng tay 25..46 với một động tác lên dây cót nhẹ, nắm chặt ở hông, thả ra một chiếc phao bên cạnh người điều khiển, chỉ lên bầu trời ở WAIT, thực hiện lệnh, quay lại ở cuối). GatePoseMixin áp dụng các khớp (mixin riêng, Atomic/Fuga mixin và các bộ điều hợp của nó còn nguyên vẹn).
- Cây đũa phép được rút ra trong thẻ thế giới với GodWandItemRenderer.renderFloating (phương pháp riêng, sự trở lại sớm mới sẽ ẩn cây đũa phép trong tay trong khi có thể nhìn thấy cổng đúc). Da luôn là mẫu mặc định.
- GateMana: 8 ruy băng x 24 điểm, xích lò xo + giảm chấn, gió lùi ổn định (phản hồi của chủ xe: luồng phía sau bánh xe, không phải quỹ đạo), gợn sóng nhẹ nhàng/curl, tránh thân mềm cộng với trụ cứng (r .45, h 1.9), 5 tia sáng trên mỗi dải băng. Gạch lụa và gạch lấp lánh bốn điểm được thêm vào GateAtlas. Quads: 368 lụa + <=40 glints = <=408 (test caps 1500). Colour 7FE8FF -> 5CFFC8 -> màu trắng ở đuôi.
- GateEyelids: nắp hình quả hạnh (mặt hình vòm/inverted dưới cùng), lông vũ 24 px, nhấp nháy ở mức 12 (đóng 30%), họa tiết giảm đi 30.
- Camera: 20..45 shot được chuyển sang phía trước bên phải 3/4 (thấy vòng quay và dòng chảy ngược); cầm/WAIT khung bây giờ ở mức thấp và đóng phía sau bánh xe (khung cũ chưa bao giờ hiển thị bánh xe).

## Số (1280x720, Cổng QA thế giới phẳng, ngắn hạn)

FPS BUILD trung bình 55.3 tối thiểu 40; WAIT trung bình 59.5 tối thiểu 59; BARRAGE (chỉ 10 khung hình đầu tiên) trung bình 59.3 tối thiểu 59. Số bốn phát ra trên mỗi tích tắc (toàn bộ cảnh bao gồm mana, vượt qua 0): BUILD trung bình 1398 tối đa 2454; WAIT trung bình 2293 tối đa 2440; BARRAGE trung bình 2709 tối đa 3362 (ngân sách 20000). Máy chủ MSPT đỉnh 26 ms.

## Ghi chú trực quan trung thực

- Nắp: hiển thị dưới dạng lỗ mở hình quả hạnh trong các khung hình đầu tiên, nhưng nhịp chụp chỉ nhận được ~2 khung hình bên trong lỗ mở; được xác minh bằng số trong GateManaTest.eyelidsOpenWithABlink.
- Ngón trỏ trái: cánh tay không uốn cong được nên nắm tay che phần dưới mặt (đọc là “suỵt”, ngón tay không được làm mẫu).
- WAIT: cánh tay phải hướng lên trên, nghiêng 37 độ ra ngoài (cuộn 0,64) để không bị khuất sau đầu; không hoàn toàn thẳng đứng.
- Dải băng từ camera trước được rút ngắn lại; họ đọc tốt nhất ở build-30/40/60 và 20,45 lượt bắn. Trong quá trình quay, chúng quất một lần và lắng xuống dòng ngược.
- Khung 0 màu đen (nhắm mắt); cây đũa phép của người thứ nhất nằm cách máy ảnh 1 dãy nhà.
- Cây đũa nổi sẽ chuyển sang cây đũa vani trong tay khi quá trình niệm phép kết thúc.

## Bộ điều hợp/mục tiêu khác (không được xây dựng, chỉ Fabric 1.21.1 đã kiểm tra; verifySharedSources vượt qua)

Các tệp phổ biến mới cần bộ điều hợp cho mỗi mục tiêu: mixin/GatePoseMixin.java (setupAnim chữ ký trên 1.21.11/26.x; đã đăng ký ở fabric, fabric-1.20.1, forge-1.20.1, neoforge mixin json, không phải trong cổng/*), ứng dụng khách/GateEyelids.java (GuiGraphics API TRÊN 26.3 GuiGraphicsExtractor), SilentGateRenderer.wands + GodWandItemRenderer.renderFloating (MultiBufferSource/ModelPart renderWand chữ ký trên 1.21.11+/26.x Ở đâu GodWandItemRenderer được thay thế bởi GodWandItemModel bộ điều hợp), GateMana.tick sử dụng Entity.position()/yBodyRot, GatePose công dụng ModelPart (same on all). Các bộ điều hợp hiện có không thay đổi (các chỉnh sửa được chèn bên ngoài chuỗi "trước" của chúng).
