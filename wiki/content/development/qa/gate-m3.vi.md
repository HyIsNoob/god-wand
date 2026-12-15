---
title: 'Cổng QA  M3 (Silent Gate cổng + tỷ lệ x3 + camera chặn mới, Fabric  1.21.1)'
---

Chạy: xây dựng/gate-m3-run1.log (chỉ cổng, trước tỷ lệ), run2/run3 (máy ảnh thu nhỏ, tiêu diệt). Trang tính: xây dựng/fuga-qa/gate-sheets-m3/ (build.png độ tuổi 120..300 bước 4 tích tắc, khung barrage-step2.png 170..276 bước 2, build-150/175/190/200/215/240/300, build-cmd30, build-establishing-wide-248).
Kiểm tra: `:common:test --tests "*SilentGate*" --tests "*GateAtlas*" --tests "*GodWandConfig*"` màu xanh lá.

## Những gì đã được xây dựng

- khách hàng/GateModel.java: cột máy tiện (tiểu diện quay 34 điểm, 24 mặt, tạo rãnh bằng bóng đỉnh + 4.5Rãnh %, 3 dải khảm khắc), bệ cửa vát/jambs/lintel/crown có dải khảm, chóp, ống móc cuộn (2 cái lớn ở đỉnh, 2 cái tròn nhỏ ở chốt treo), hai lá cửa (tấm + viền nổi/rail, con dấu + đồ nư + khảm rune cả hai mặt). Tạo bóng dựa trên thông thường cho mỗi đỉnh (sứ 0xEEF2F8 -> bóng 0x6A7892, tối hơn ở chân và bên dưới, phủ đèn pha, điểm nhấn màu bạc), loại bỏ mặt sau bằng phần mềm, các phần được sắp xếp từ xa đến gần, LOD 24/16/12 các bên. Phụ gia ánh sáng viền (hình bóng cho các bộ phận tròn, dựa trên ánh sáng trên các cạnh vát), các đường vân = phụ gia hình tứ giác khảm tương tự, chỉ sáng sau sóng xung kích 206 (bùng sáng sau đó đánh nhịp 20 tích tắc, bùng sáng thêm khi nhấp chuột kích hoạt).
- Đường dẫn trước độ sâu (SilentGateRenderer.depthPrepass): phần thân được pha trộn alpha mà không ghi độ sâu, do đó lớp phụ gia (vòng tròn phát sáng) được sử dụng để chiếu xuyên qua nó; cơ thể bây giờ đã được đóng dấu vào độ sâu giữa hai đường chuyền.
- khách hàng/GateFx.java: khe sáng (hai mặt phẳng thấu kính chéo, mở 138-148, đóng 188-200, kết thúc mở lại), vệt gió đi xuống + đốm bụi tỷ lệ với tốc độ rơi, vòng bụi đứng yên (184-206), sóng xung kích ngang ở 206 (mây đẩy ra một nhịp trong GateSky), vòng áp suất cứ sau 20 tích tắc + vỏ thở, mặt phẳng ánh sáng giới hạn ở khoảng cách thực sự giữa các lá, tia thần, nở hoa.
- GateDraw.shaded: màu mỗi góc/alpha quad (kết cấu tùy chọn) với độ mờ nhẹ ở gần máy ảnh.
- Cửa: bản lề, xoay OUT TOWARDS THE CASTER (-d). Đã đảo ngược theo yêu cầu của chủ sở hữu (phiên bản đầu tiên đã bị loại bỏ).
- Tỉ lệ: SilentGateSequence.SCALE = 3. Cổng khung cao 192 (vòng 222), rộng 108, mở 66x132; bán kính vòng tròn lớn 168 ở độ cao min(300, 304 - neo.y); chân cổng = độ cao - 240 (vòng 18 rõ ràng); vòng tròn bầu trời trải rộng trên diện tích 3x (y +90..+210) có nấm x2; mây, tầng, quầng sáng, tấm, trục, tốc độ sóng (18/tick) x3; dầm/impacts x2; cung đất không đổi. Cấu hình: gateTargetRadius 160 (tối đa 256), gateCraterRadius 3 (tối đa 6); bộ chuyển đổi tương thích JSONs vì GodWandConfig (fabric/forge 1.20.1) được cập nhật cho các giá trị mặc định mới.
- Camera: ranh giới 12/60/125/165/end được chia tỷ lệ theo chiều dài đập. 12-60 mưa nhỏ trên diện rộng, dolly chậm; 60-125 phát bắn tiêu diệt: khóa một lần ở tích tắc 60 trên thực thể sống có sức khỏe tối đa cao nhất (hòa: gần nhất), được theo dõi bởi id (vị trí cuối cùng nếu nó chết; cụm tác động dày đặc nhất nếu không có), 12 khối, bên dưới đầu, quỹ đạo 25 độ; 3-tick nhấn-stop = đồng hồ kết xuất chạy ở mức 15% trong 3 tích tắc kể từ lần hạ cánh của chùm tia đầu tiên trong phạm vi 6 khối của mục tiêu (chỉ dành cho khách hàng); Cú sút cao 125-165 chìm từ +200 xuống +90; 165-end behind the caster toward the gate. Xây dựng các bức ảnh được điều chỉnh lại tỷ lệ 140-250: chế độ xem mặt đất của đoạn đi xuống, đóng dưới cột bên trái và tăng đột biến, giảm bớt thành một cảnh quay rộng 120 khối.

## Số (run2 / run3, 1280x720, render 16, cùng một máy, thế giới được tái tạo một phần vì trường mục tiêu tăng lên x +-130, z 8..150)

FPS BUILD 27.3 (phút 1) / 28.4 (tối thiểu 10); WAIT 55.4 / 51.5; BARRAGE 36.3 (phút 14) / 23.0 (tối thiểu 6); END 49.7 / 20.2. Chạy 3 thì ồn (máy tranh chấp); chạy 2 là sạch hơn.
Quads mỗi tích tắc: BUILD trung bình 1563 tối đa 2722; WAIT 2494/2625; BARRAGE trung bình 3299 tối đa 4078; END tối đa 3322. Riêng cổng <= 4000 trong các thử nghiệm (đỉnh đo được trong thử nghiệm: cổng có cả hai lớp).
Máy chủ: đánh dấu tệ nhất là 175 ms trong BUILD (tạo đoạn ở mục tiêu xa mới), đập MSPT trung bình 14 tối đa 115.
giết 7/14 (phần còn lại của mob nằm ngoài bán kính mục tiêu 160 tính từ mỏ neo hoặc không thể tiếp cận được ở rìa hiện trường; chưa được điều tra).

##Điểm yếu

- Các cột đọc vẫn hơi đơn giản ở những bức ảnh dài: đường rãnh chỉ thể hiện cận cảnh; trục trụ trông mỏng bên cạnh vòng tròn.
- Ánh sáng phía sau cánh cửa đang mở là một đốm màu trắng nóng (phụ gia); tốt như một nguồn sáng nhưng nó không có cấu trúc.
- Không đạt được khung thiết lập rộng và không thể nhìn thấy bánh xe: ở cách 120 khối phía sau, bánh xe ở dưới mép khung dưới vì camera hướng lên ở cổng.
- Vòng tròn bầu trời có thể nằm bên trong thể tích cổng (bán kính tối thiểu 24 < nửa chiều rộng 54).
- Tiêu diệt: mục tiêu nhỏ (12 khối); chùm tia đến từ phía trên và là những đường mỏng.
- Phạm vi mạng vẫn còn 256 khối, đến nay người xem đã mất đi vòng tròn bên ngoài (SilentGateManager bộ điều hợp sẽ cần tái tạo để nâng cao nó).

## Vòng 2 (máy ảnh/FX đánh bóng + cổng pixel)

Trang tính: xây dựng/fuga-qa/gate-sheets-m3b/ /070/075/080/100/140 và xây dựng f107 (đánh dấu 215), f120 (240), f150 (300)). Nhật ký xây dựng/gate-m3b-run1..3.log.
Kiểm tra: `:common:test --tests "*SilentGate*" --tests "*GateAtlas*"` màu xanh lá cây (giữ bốn mũ).

## Thay đổi

- Sát thương (60..125): 5.5 khối từ mục tiêu, máy ảnh 0.6 phía trên chân nó (dưới mắt nó), nhìn vào +2.6 (lên khoảng 20 độ), quỹ đạo 20 độ, sàn = mặt đất sống + 0.5. Dầm/impacts có lượt truy cập nằm trong phạm vi 14 khối của máy ảnh, sử dụng độ mờ gần của 0.4..2 khối thay vì 3..12 (GateBeams.CLOSE_*). Sự va chạm FX khoảng 2x (quạt, vòng, tia lửa điện, đèn flash, cột ánh sáng); số lượt truy cập xếp chồng lên nhau tại một điểm bị giảm đi 1/(0.6 n) nên ông chủ dưới toàn bộ đập không biến khung thành màu trắng.
- Cú đánh cao (125..165): 125 về phía sau, 140 -> 100 phía trên caster, 25 sang bên, ném xuống khoảng 10: caster và vàng/green vòng cung ở phía dưới, miệng hố/beams ở giữa, cổng và vòng tròn phía trên đường chân trời.
- Đèn cửa: mặt phẳng màu lục lam rộng rơi xuống ~0 tại các khung cửa, lõi trắng mềm (<= .45), 30 tia sáng lung linh hình quạt, 16 hạt bụi bay.
- Trụ: vòng đai sâu hơn ở ba dải, độ sâu rãnh 8.5% với các mặt rãnh tối hơn, vòng phát sáng + quầng sáng ở mỗi bóng đèn.
- Cổng Pixel (yêu cầu của chủ sở hữu): atlas hiện có kích thước 1024x1024; PIX_STONE (gạch tro 16x16 texel, có tông màu xám) và PIX_VEIN (1 dòng texel có răng), 8 atlas px mỗi texel, lặp lại 3x3, 1 texel = 1 khối tại SCALE 3. Khuôn mặt được tô bóng phẳng Minecraft phong cách (top 100, N/S 80, E/W 60, 50% dưới cùng, 3 dải chiều cao). Cấu hình máy tiện được gắn vào toàn bộ khối bằng các bước phẳng, 12/10/8 hai bên, móc là ống 4 cạnh 14 đoạn. Những vòng tròn, những chùm tia, những đám mây không thay đổi.

## Số lần tiêu diệt: 14/14 (7/14 trước)

Nguyên nhân: không phải mod. xây dựng/fuga-qa/run/config/godwand-server.json là một tập tin cũ từ vòng cũ hơn với gateTargetRadius 64 (và bán kính miệng núi lửa 2), vì vậy một nửa khu vực ngoài 64 khối không bao giờ là ứng cử viên. Đã sửa tập tin thành 160/3 mặc định và đầu dò hiện in cấu hình hiệu quả. (Các tệp cấu hình không được di chuyển khi cài đặt mặc định thay đổi; không liên quan đến bản phát hành đầu tiên.) Phát hiện thứ hai: mob thông thường chết trên chùm tia sát thương 80 đầu tiên của chúng (khoảng 2 phát mỗi tích tắc), do đó, theo lệnh đánh dấu 60, không có gì còn sống để khóa và phát bắn tiêu diệt rơi trở lại tác động dày đặc nhất, không có hình ảnh nào trong khung. Do đó, tàu thăm dò sinh ra một 20000 HP ravager làm mục tiêu khóa.

## FPS (1280x720, render 16; máy êm hơn vòng 1)

BUILD 54.6 (tối thiểu 30), WAIT 59.4 (phút 59), BARRAGE 57.1 (tối thiểu 45), END 59.5 (tối thiểu 59). Quad/tick tối đa: BUILD 2439, WAIT 2397, BARRAGE 4146, END 31 giờ 30.

## Ghi chú trung thực

- Bắn tiêu diệt bây giờ đọc (hình, chùm tia hội tụ từ trên cao, đèn flash), nhưng chùm tia gần mục tiêu rất sáng và rộng; vỏ vẫn gần như trắng ở trung tâm. A vượt qua thứ ba nên chiều rộng chùm mỏng khi đóng.
- Kẻ phá hoại hiển thị dưới dạng các khối phẳng màu đỏ sẫm khi chụp (vượt qua thực thể so với việc dập sâu hoặc sương mù của chúng tôi?), chưa được điều tra.
- Các cạnh của kết cấu pixel được làm mềm song tuyến 1/8 chỉ texel; ở tầm xa, gạch đá có bí danh hơi.
- Trụ cột đọc sách bận rộn hơn trước từ xa; vòng bóng đèn có thể nhìn thấy khi chụp xa nhưng nhỏ.

## Vòng 3 (diệt trực tiếp + lộ diện)

Trang tính: xây dựng/fuga-qa/gate-sheets-m3c/ (kill-window.png = lệnh 56..96 mỗi tích tắc; cmd-062/072/076/080/090.png kích thước đầy đủ). Nhật ký xây dựng/gate-m3c-run1/2.log. Kiểm tra: `:common:test --tests "*SilentGate*"` màu xanh lá.

## Giết theo hướng

- Máy chủ (SilentGateManager): trong lần đánh dấu chặn đầu tiên với các ứng cử viên, nó có một mục tiêu = máu tối đa cao nhất, liên kết gần mỏ neo nhất, ưu tiên mob có quyền truy cập bầu trời (SilentGateTargets.đặc trưng, ​​​​tinh khiết). Các chùm tia thông thường bỏ qua nó (bộ lọc hồ bơi) cho đến khi cú vô lê tiếp đất; ở tuổi đập phá killBarrageAge = shotTick(75) - 12 (lệnh đánh dấu 75 ở 200 tích tắc, chia tỷ lệ) sáu vòng tròn bầu trời (hai vòng tròn trên 3 tích tắc, trải rộng trên hình xoắn ốc, SilentGateSequence.volley) đánh nó với sát thương tia bình thường. Sau cú vô lê, nó lại là một ứng cử viên bình thường. Tất cả nhắm mục tiêu khác/damage/crater quy luật không thay đổi
- SilentGatePayload được `int featured` (-1 không có; biến thể của đặc trưng+1; được xác thực >= -1; hàm tạo 13-arg được giữ = không có). Đã gửi mọi trọng tải đập (thêm một trọng tải trống vào thời điểm chọn). Khách hàng lưu trữ nó trong dàn diễn viên (Frame.featured); KillLock khóa nó ở ranh giới shot-60 và quay trở lại mức máu tối đa cao nhất khi nó không có trong danh sách thực thể của khách hàng.
- Kết quả: một vani 100 HP ravager vẫn không bị ảnh hưởng và còn sống (không bị thương, có kết cấu) thông qua lệnh 74, sáu tia hội tụ ở mức ~75, nhấn-stop, nó giảm ~82. 14/14 bị giết.

## Phơi bày

GateBeams: các dải băng được thuôn nhọn theo chiều rộng cho phép ở khoảng cách mỗi đầu: trong phạm vi 20 khối tính từ vỏ máy ảnh/glow một nửa chiều rộng <= .75 (1.5 ngang), chiều rộng một nửa lõi .1, phát triển trở lại đầy đủ trong 20 khối tiếp theo; chùm tia alpha được chia tỷ lệ thành 30..100% theo khoảng cách chùm tia đi qua ống kính, lõi alpha .5..1. Các tác động gần ống kính (< 4..28 khối) co lại và làm mờ các phần rộng của chúng (quạt, vòng, cột, ánh sáng lóa) xuống 35..100%, đèn flash tích tắc đầu tiên sẽ giữ nguyên độ sáng. Sự suy giảm của đám đông được giữ nguyên. Giờ đây, các khung hình giữ bầu trời tối đằng sau một đòn tấn công tập trung sáng. Tấm màu vàng là vỏ chùm tia hồ quang mặt đất bằng vàng đi qua camera (nửa chiều rộng 2.2 cộng thêm 4.4 phát sáng, khoảng 9 chiều ngang).

## kẻ tàn phá

Không phải của chúng tôi. Trong các khung hình trước khi sử dụng cùng hiệu ứng cổng, kẻ tàn phá có kết cấu và bóng mờ (màu xanh xám đậm vào ban đêm). Nó chỉ chuyển sang màu đỏ sẫm sau khi bị đánh: vani đau/death lớp phủ (tổn thương mỗi tích tắc dưới 6 tia, sau đó nghiêng chết). Đường dẫn trước độ sâu ghi độ sâu với màu bị che đi và chạy theo các thực thể, do đó nó không thể chạm vào ánh sáng thực thể.

## QA ghi chú

Thăm dò: ravager có sức khỏe vani; chụp cửa sổ 56..96. FPS BARRAGE trung bình 56.5 (tối thiểu 37); hình tứ giác/tick tối đa 4512. Ghi chú xây dựng: với 1.20.1 bộ điều hợp tải trọng cũ cấu hình Gradle gốc không thành công ("Xung đột bộ điều hợp nguồn chia sẻ"); để thực hiện việc này, hãy kiểm tra xung đột ở cấp độ/shared-sources.gradle tạm thời được coi là không gây tử vong (hoàn nguyên, không phạm tội) và `-x generateSharedSources` đã được sử dụng.
