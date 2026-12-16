---
title: 'Cài đặt cân bằng chính tả'
---

Biên tập `config/godwand-server.json`, sau đó khởi động lại thế giới hoặc máy chủ. Các tệp hợp lệ cũ hơn sẽ tự động có các tùy chọn này mà không làm mất các lựa chọn hiện có. Cài đặt máy chủ quyết định sát thương và thời gian hồi chiêu; K chỉ thay đổi đồ họa và hình dáng cây đũa phép của riêng bạn.

## Thời gian hồi chiêu

Giá trị tính bằng tích tắc: **20 tích tắc = 1 giây**. Danh sách chạy từ mức sạc 1 đến mức sạc cao nhất. Đặt mục nhập thành 0 để không có thời gian hồi chiêu. Hiện có cooldownMultiplier vẫn chia tỷ lệ từng giá trị.

| Cài đặt                  | Mặc định         | Áp dụng cho             |
| ------------------------ | ---------------- | ----------------------- |
| spatialPathCooldownTicks | 20               | Đường dẫn vào/off       |
| singularityCooldownTicks | [60,120,200]     | Singularity cấp độ 1–3  |
| earthDrillCooldownTicks  | [80,140,220,320] | Earth Drill cấp độ 1–4  |
| stoneCannonCooldownTicks | [40,80,140,220]  | Stone Cannon cấp độ 1–4 |
| supernovaCooldownTicks   | 900              | Supernova               |
| atomicCooldownTicks      | 1200             | nguyên tử               |
| fugaCooldownTicks        | 1200             | Fuga                    |
| gateCooldownTicks        | 1200             | Silent Gate             |

Mỗi kỹ năng có thời gian hồi chiêu riêng cho mỗi người chơi. Việc thay đổi kỹ năng cho phép bạn sử dụng một kỹ năng sẵn sàng khác; việc thay đổi đũa phép không đặt lại bộ hẹn giờ. Bánh xe kỹ năng hiển thị từng thời gian hồi chiêu riêng biệt. Singularity vẫn có thể bị thu gọn trong khi thời gian hồi chiêu của nó đang chạy. Thời lượng sạc và thời gian chiếu phim không thay đổi.

Khi nâng cấp, các giá trị khớp chính xác với thời gian hồi chiêu của kho cũ sẽ nhận được giá trị mặc định mới một lần. Thời gian hồi chiêu tùy chỉnh, tất cả cài đặt sát thương và các tùy chọn modpack không xác định vẫn được giữ nguyên.

## Hư hại

Một số phép thuật đánh liên tục hoặc mất sát thương theo khoảng cách. Cài đặt của họ sẽ nhân lên thiệt hại hiện có thay vì thay thế tất cả những cú đánh đó bằng một con số cố định. **1 giữ sát thương hiện tại, 2 nhân đôi, 0 vô hiệu hóa nó.** Toàn cầu damageMultiplier được áp dụng một lần sau đó. Sức mạnh vật lý và hình ảnh không thay đổi khi bạn điều chỉnh sát thương.

| Cài đặt                             | Mặc định  | Áp dụng cho                                                                                                                |
| ----------------------------------- | --------- | -------------------------------------------------------------------------------------------------------------------------- |
| singularityDamageMultipliers        | [1,1,1]   | Thiệt hại do sập đổ và chôn lấp, cấp 1–3                                                                                   |
| earthDrillDamageMultipliers         | [1,1,1,1] | Thu thập, khoan và sát thương cú đánh cuối cùng, cấp 1–4                                                                   |
| stoneCannonDamageMultipliers        | [1,1,1,1] | Sát thương vụ nổ trực tiếp và gần đó, cấp 1–4                                                                              |
| supernovaDamageMultiplier           | 1         | Thiệt hại lõi và vụ nổ                                                                                                     |
| supernovaInstantKillHealthThreshold | 50        | Kẻ thù có lượng máu tối đa này trở xuống có thể bị tiêu diệt hoàn toàn;0 vô hiệu hóa quy tắc này                           |
| atomicDamage                        | 9999      | Thiệt hại trung tâm nguyên tử trước khi giảm khoảng cách                                                                   |
| atomicShockwaveDamage               | 15        | Mỗi đợt tấn công bên ngoài thành công                                                                                      |
| fugaDamage                          | 9999      | Fuga thiệt hại vụ nổ chính, được chia theo damageMultiplier                                                                |
| fugaShockwaveDamageMultiplier       | 0.08      | Hệ số sát thương sóng xung kích áp dụng cho fugaDamage Và damageMultiplier. Đặt 0 để vô hiệu hóa sát thương sóng xung kích |
| fugaIgniteEntities                  | ĐÚNG VẬY  | Liệu sóng xung kích có đốt cháy mục tiêu hay không                                                                         |
| fugaShockwaveKnockback              | ĐÚNG VẬY  | Sóng xung kích có đẩy mục tiêu không                                                                                       |
| fugaSlowness                        | ĐÚNG VẬY  | Liệu mục tiêu trong phạm vi có bị làm chậm hay không                                                                       |

Silent Gate:

| Cài đặt          | Mặc định   | Tác dụng                                                                                                                                             |
| ---------------- | ---------- | ---------------------------------------------------------------------------------------------------------------------------------------------------- |
| gateBeamDamage   | 80         | Mỗi chùm tia, được chia tỷ lệ bằng damageMultiplier. Tia tiêu diệt gây ra 6 lần điều này                                                             |
| gateTargetMode   | "thù địch" | "thù địch" chỉ đánh quái vật; "tất cả" cũng đánh vào động vật và những người chơi khác (không phải thú cưng của bạn, không phải người chơi sáng tạo) |
| gateTargetRadius | 160        | Phạm vi trong các khối xung quanh bánh xe nơi tìm thấy mục tiêu (8–256)                                                                              |
| gateBarrageTicks | 400        | Độ dài của đập sau lệnh (60–600; 20 tích tắc = 1 giây)                                                                                               |
| gateWaitTicks    | 139        | Cổng đã mở đợi lệnh của bạn trong bao lâu trước khi nó tự kích hoạt (40–1200; 139 = 6.95 s, độ dài của bản nhạc)                                     |
| gateSkyCircles   | 220        | Số vòng tròn nhỏ bắn ra (8–256); ít hơn sẽ nhẹ hơn trên máy tính chậm                                                                                |

Fuga hiệu ứng trò chơi bị giới hạn bởi fugaTerrainRadius xung quanh cột tác động. Các cài đặt này kiểm soát lối chơi trong khi nó VFX vẫn có sẵn. Xem [cấu hình địa hình](/server/terrain) vì một điều hoàn toàn vô hại Fuga cài sẵn.

Spatial Path không có sát thương phép thuật riêng biệt để điều chỉnh. Lá chắn của nó giữ hành vi đạn bình thường.

Để giảm Supernova gây sát thương cho tất cả kẻ thù, giảm hệ số nhân của nó ** và đặt supernovaInstantKillHealthThreshold đến 0**. Đặt hệ số nhân của nó thành 0 cũng sẽ vô hiệu hóa việc tiêu diệt ngay lập tức.

Ví dụ: điều này làm cấp 1 Singularity vô hại, cho cấp độ 2/3 một nửa thiệt hại và cho Earth Drill tăng thời gian hồi chiêu:

```json
{
  "singularityDamageMultipliers": [0, 0.5, 0.5],
  "earthDrillCooldownTicks": [20, 40, 60, 80],
  "supernovaDamageMultiplier": 0.5,
  "supernovaInstantKillHealthThreshold": 0
}
```

Hợp nhất các khóa đó vào tệp của bạn; không thay thế các cài đặt khác của bạn. Các mục danh sách bị thiếu giữ nguyên giá trị mặc định của chúng. Độ dài danh sách không hợp lệ sẽ được sửa; hệ số sát thương được giới hạn ở 0–1000, thời gian hồi chiêu ở 0–72000 tích tắc và các giá trị không hữu hạn sẽ trở về giá trị mặc định. Các tùy chọn địa hình hiện tại vẫn riêng biệt.

## Tấn công thông thường

Cây đũa phép gây **5 sát thương tấn công** ở mức tấn công tối đa trước áo giáp, bùa chú và các vật phẩm bổ trợ khác. Cả ba lần xuất hiện đều có mức sát thương như nhau. Menu ngoại hình vẫn mang tính thẩm mỹ, vì vậy việc chọn giao diện khác không thể thay đổi quy tắc chiến đấu của máy chủ.

## Phiên bản được hỗ trợ

Các cài đặt này được chia sẻ bởi tất cả mười thiết bị được hỗ trợ 1.4.0 xây dựng: Fabric/NeoForge 1.21.1, Fabric/Forge 1.20.1, Fabric/NeoForge 1.21.11, Fabric/NeoForge 26.1.2 Và Fabric/NeoForge 26.3. Xem gốc README cho ma trận phát hành và tài liệu/SHARED_SOURCES.md cho quyền sở hữu nguồn.

Kiểm tra tự động bao gồm việc di chuyển cấu hình, bị thiếu/invalid mảng cấp độ, chia tỷ lệ toàn cầu và cấp độ, không gây thiệt hại/cooldown, thời gian hồi chiêu tích cực tối thiểu, thuộc tính cận chiến năm sát thương và sát thương/cooldown tính chẵn lẻ của trang web cuộc gọi. Kiểm tra bản dựng không thay thế thử nghiệm trong trò chơi hoặc nhiều người chơi.
