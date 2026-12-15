---
title: 'Cấu hình địa hình'
---

Hợp nhất các tùy chọn bên dưới vào `config/godwand-server.json`, sau đó khởi động lại thế giới hoặc máy chủ. `K` mở menu đồ họa phía máy khách; các tùy chọn địa hình phía máy chủ được đặt trong tệp JSON. Trong chế độ nhiều người chơi, máy chủ kiểm soát các giá trị này.

| Kỹ năng        | Cài đặt                     | Hiệu ứng khi sai                                                                                                                                                                                           |
| -------------- | --------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 1/2            | Phục hồi không gian hiện có | Giữ chỗ di dời tạm thời hiện tại của họ/restoration hành vi                                                                                                                                                |
| 3 Earth Drill  | earthDrillBlockLift         | Không có khối nào được thu thập từ thế giới                                                                                                                                                                |
| 3 Earth Drill  | earthDrillTerrainDamage     | Không có hố khoan cố định/lava hoặc đặt các khối ném; bản gốc đã được dỡ bỏ được khôi phục                                                                                                                 |
| 4 Supernova    | supernovaBlockLift          | Không có địa hình bóc tách vào lõi                                                                                                                                                                         |
| 4 Supernova    | supernovaTerrainDamage      | Vụ nổ không tạo ra miệng núi lửa; mọi bản gốc đã bóc vỏ đều được khôi phục khi phát nổ                                                                                                                     |
| 5 Stone Cannon | stoneCannonTerrainDamage    | Tác động của đạn không đào được khối                                                                                                                                                                       |
| 6 nguyên tử    | atomicTerrainDamage         | Không loại bỏ khối; thiệt hại và điện ảnh vẫn còn                                                                                                                                                          |
| 7 Fuga         | fugaTerrainDamage           | Tắt miệng núi lửa, chóp đá và vệt cháy trên mặt đất. Sát thương lên thực thể và đoạn cắt cảnh vẫn hoạt động. `fugaTerrainRadius` (mặc định 48, tối đa 64) giới hạn mọi hiệu ứng gây hại quanh cột va chạm. |
| 8 Silent Gate  | gateTerrainDamage           | Dầm không còn đào hố nữa. gateCraterRadius (mặc định 3, 0–6) đặt kích thước miệng núi lửa khi nó được bật. Thiệt hại và điện ảnh vẫn còn                                                                   |

Trong phiên bản 1.4.4, `fugaTerrainRadius` là khoảng cách ngang tối đa tính từ cột va chạm để áp dụng thay đổi khối, sát thương thực thể, sóng xung kích và hiệu ứng làm chậm. Giá trị 23 giới hạn các hiệu ứng này trong bán kính đó; giá trị 0 sẽ tắt chúng. Đạn vẫn có thể bay tối đa 160 khối trước khi rơi xuống. Hào quang nhiệt mở rộng trong đoạn cắt cảnh vẫn giữ nguyên kích thước hình ảnh. Fuga không còn đặt lửa vanilla có thể cháy lan vượt khỏi ranh giới.

Đối với máy chủ nhiều người chơi, hãy chỉnh sửa cấu hình cài đặt máy chủ/godwand-server.json và khởi động lại máy chủ. Tệp của mỗi khách hàng kiểm soát thế giới chơi đơn của riêng nó. fugaTerrainDamage= vô hiệu hóa sai Fugakhối của thay đổi. Thiệt hại và đốt cháy thực thể được cấu hình độc lập bằng cách sử dụng các tùy chọn bên dưới.

| Cài đặt                       | Mặc định | Tác dụng                                                                                                                      |
| ----------------------------- | -------- | ----------------------------------------------------------------------------------------------------------------------------- |
| fugaDamage                    | 9999     | Thiệt hại vụ nổ chính, được chia theo damageMultiplier. Đặt 0 để vô hiệu hóa sát thương trực tiếp                             |
| fugaShockwaveDamageMultiplier | 0.08     | Thiệt hại sóng xung kích bằng fugaDamage lần giá trị này lần damageMultiplier. Đặt 0 để vô hiệu hóa sát thương sóng xung kích |
| fugaIgniteEntities            | ĐÚNG VẬY | Đặt sai để dừng Fuga từ việc đốt cháy các mục tiêu                                                                            |
| fugaShockwaveKnockback        | ĐÚNG VẬY | Đặt sai để vô hiệu hóa lực đẩy của sóng xung kích                                                                             |
| fugaSlowness                  | ĐÚNG VẬY | Đặt sai để tắt tính năng làm chậm dưới quả cầu rơi                                                                            |

Để có một đoạn phim hoàn toàn vô hại, hãy hợp nhất các khóa này vào cấu hình máy chủ và khởi động lại máy chủ.

```json
{
  "fugaTerrainDamage": false,
  "fugaDamage": 0,
  "fugaShockwaveDamageMultiplier": 0,
  "fugaIgniteEntities": false,
  "fugaShockwaveKnockback": false,
  "fugaSlowness": false
}
```

Mặc định vẫn đúng để giữ lại kiểu phép thuật hủy diệt hiện có. Đặt thang máy=false và terrainDamage=false đối với sát thương thực thể thuần túy không có kỹ năng 3/4 chuyển động địa hình. Đặt mức tăng=true và terrainDamage=false cho các hiệu ứng chặn có thể đảo ngược. Đặt cả hai đều đúng cho hành vi phá hoại ban đầu. Lift=false với sát thương=true vẫn cho phép nổ/crater để phá hủy các khối.

TRONG 1.3.5, Atomic nhắm mục tiêu vào địa hình ở độ sâu 16 khối bên dưới điểm gốc thi triển, san bằng địa hình cao hơn trước khi đào sâu xuống vùng đất thấp hơn. Quá trình xóa dừng lại khi cột đèn bắt đầu rút lại; các khối đắt tiền hoặc các khối không được tải có thể để lại độ sâu chưa hoàn thành. Chùm tia nhìn thấy vẫn kéo dài 30 khối bên dưới điểm gốc. Cài đặt atomicTerrainDamage=false vẫn ngăn cản việc loại bỏ khối của nó. nguyên tử 1.3.2 làm sạch tất cả các chất lỏng có thể tháo rời, bao gồm cả nguồn/flowing nước và dung nham, thực vật dưới nước và các khối ngập nước. TRONG 1.3.3, atomicTerrainRadius là bán kính tối đa trực tiếp (98 khối mặc định), được giới hạn bởi cột mở rộng hiển thị. Các cột trở nên đủ điều kiện theo thứ tự khoảng cách tròn khi chùm mở rộng; loại bỏ sau đó ưu tiên địa hình cao hơn. Giá trị cấu hình hiện tại, hình ảnh và sát thương thực thể không thay đổi. Các thùng chứa và các thực thể khối có thể tháo rời khác bị phá hủy. Bệ caster, các khối không thể phá vỡ và các vị trí phép thuật không gian hoạt động vẫn được giữ nguyên được bảo vệ. Các khối không tải được bỏ qua. Chất lỏng bên ngoài miệng núi lửa vẫn có thể chảy ngược vào trong một cách tự nhiên.

Presets: cài đặt trước/preserve-terrain.json vô hiệu hóa chuyển động địa hình trong 3/4 và hủy diệt vĩnh viễn trong 3/4/5/6/7. cài đặt trước/reversible-block-effects.json giữ lại lực nâng tạm thời trong 3/4 đồng thời vô hiệu hóa sự hủy diệt vĩnh viễn trong 3/4/5/6/7. Hợp nhất các phím này thay vì thay thế hư hỏng tùy chỉnh/cooldown cài đặt.

Thang máy có thể đảo ngược tạm thời loại bỏ các khối thực và khôi phục trạng thái ban đầu/NBT sử dụng nhật ký không gian bền vững hiện có, bao gồm cả các cửa được ghép nối/plants/beds. Đối với khu vực xây dựng mà ngay cả việc di chuyển khối tạm thời cũng không được mong muốn, hãy tắt cả tùy chọn nâng. Tuyên bố của các mod khác/protection hệ thống chưa được thử nghiệm với sự thay đổi này.

## Nâng cấp cấu hình

Khi khởi động, máy khách cũ hợp lệ/server JSON các tập tin sẽ tự động nhận được bất kỳ tùy chọn bị thiếu nào. Các giá trị hiện có và khóa chưa biết sẽ được giữ nguyên; các tập tin hoàn chỉnh không bị ảnh hưởng. Nâng cấp ghi một tập tin tạm thời trước khi thay thế bản gốc. Các tùy chọn mới được giới thiệu sử dụng các giá trị mặc định được ghi lại trong tài liệu của chúng, bao gồm cả tính năng phá hủy địa hình được bật theo mặc định.

## Xung đột cấu hình và khôi phục không hợp lệ

Godwand-server.json không thể đọc được hoặc không đúng định dạng giờ đây sẽ dừng khởi động thay vì bật các giá trị mặc định có tính hủy diệt. Tệp hiện có được giữ nguyên; sửa nó trước khi khởi động lại. Các tệp bị thiếu vẫn được tạo với các giá trị mặc định được ghi lại.

Nếu vị trí ban đầu của phép thuật tạm thời chứa khối hoặc vùng chứa xung đột mới được đặt, bản mod sẽ giữ nguyên vị trí ban đầu đã lưu thay vì ghi đè vị trí đó. Xóa vị trí tắc nghẽn để cho phép phục hồi. Các điểm đến của cầu nối hiện tại được giữ lại cho đến khi nguồn có thể được đối chiếu.

Quy hoạch địa hình và các lát máy chủ được giới hạn được mô tả trong [kiến trúc địa hình](/development/terrain-architecture). Nguyên tử ngừng dọn sạch trước khi cột của nó bắt đầu co lại, ngay cả khi một số địa hình vẫn còn. Các phép thuật lớn hoặc đắt tiền có thể để lại một miệng núi lửa nhỏ hơn nên việc loại bỏ địa hình không bao giờ tiếp tục sau đoạn cắt cảnh; mật độ thị giác không thay đổi.
