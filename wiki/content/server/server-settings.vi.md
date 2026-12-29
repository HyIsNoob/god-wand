---
title: 'Cài đặt máy chủ'
---

[Mở trình tạo cấu hình](/server/config-builder).

Trên một máy chủ, sống trong máy chủ `config/` thư mục; trong phần chơi đơn, trong trò chơi `config/` thư mục (mở lại thế giới một người chơi sẽ nhận được các chỉnh sửa). Các tệp hiện có sẽ tự động nhận khóa mới trong khi vẫn giữ nguyên các giá trị tùy chỉnh.

## Chung (5 phím)

- `cooldownDefaultsVersion`: mặc định `4`, phạm vi `int` - Cờ phiên bản di chuyển nội bộ.
- `cooldownMultiplier`: mặc định `1.0`, phạm vi `0.1` ĐẾN `10.0` - Nhân lên mọi thời gian hồi chiêu của kỹ năng cùng một lúc.
- `damageMultiplier`: mặc định `1.0`, phạm vi `0.0` ĐẾN `100.0` - Nhân sát thương phép thuật cho mọi kỹ năng cùng một lúc.
- `dimensionBlacklist`: mặc định `[]`, phạm vi `String[]` - Kích thước IDs nơi mà cây đũa phép không thể được sử dụng.
- `disabledSkills`: mặc định `[]`, phạm vi `String[]` (kỹ năng IDs: `spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`, `enuma_elish`, `ki`; cũng chấp nhận tên hiển thị thông thường như `"I am Atomic"`, `"Block Dominion"`, `"Sword Rain"`, `"Ice Domain"`, không phân biệt chữ hoa chữ thường) - Tắt các kỹ năng cụ thể trên toàn máy chủ (chỉ cấu hình máy chủ, không phải trong K thực đơn), ví dụ: `["fuga", "atomic"]` hoặc `["Ice Domain"]`. Cảnh báo trong nhật ký máy chủ nếu tên sai chính tả. Các kỹ năng bị vô hiệu hóa sẽ bị ẩn khỏi bánh xe kỹ năng, không thể chọn hoặc thi triển và hiển thị thông báo rằng kỹ năng đã bị tắt trên máy chủ. Đũa phép hiện được đặt thành kỹ năng bị vô hiệu hóa sẽ tự động chuyển sang kỹ năng được kích hoạt (đũa phép do quản trị viên khóa giữ nguyên khóa của chúng). Việc liệt kê tất cả 15 kỹ năng sẽ bị bỏ qua để đũa phép không bao giờ trở nên vô dụng.

## Địa hình và An toàn (4 phím)

- `terrainDamage`: mặc định `true`, phạm vi `boolean` - Công tắc chính. Khi `false`, không phá vỡ kỹ năng hoặc nâng khối (bao gồm cả Earth Drill/Supernova khối nâng và Singularity kéo khối) và Block Dominion vào Chế độ an toàn (triệu tập các khối tạm thời mà không phá vỡ hoặc lấy các khối thế giới). Spatial Pathđường dẫn tự động khôi phục của vẫn hoạt động. Khi `true`, công tắc riêng của mỗi kỹ năng sẽ quyết định.
- `protectTeammates` (`true`) — Bỏ qua đồng đội trong `/team` và FTB Teams khi chọn mục tiêu và gây sát thương trực tiếp. Địa hình dưới chân đồng đội vẫn có thể bị phá. Khi tắt, quy tắc PvP và đánh đồng đội của Minecraft vẫn có hiệu lực. `/godwand config protectTeammates true|false` (OP 4)
- `pvp`: mặc định `true`, phạm vi `boolean` - Phép thuật có thể gây tổn thương hoặc đẩy người chơi khác hay không. Caster không bao giờ bị tổn thương.
- `spellTargets`: mặc định `"no_pets"`, giá trị `"no_pets"` | `"all"` | `"hostile"` - Kiểm soát người đánh vần bị tổn thương và đẩy/pull. `"no_pets"` tha cho các động vật đã được thuần hóa và đám đông bị xích (mob có tên, dân làng, golem, giá treo áo giáp và các đám đông khác vẫn bị tấn công); `"all"` đánh vào mọi thứ; `"hostile"` chỉ đánh quái vật. Những người chơi khác theo dõi `pvp`.

##1. Spatial Path (1 chìa khóa)

- `spatialPathCooldownTicks`: mặc định `20` (1.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Chuyển đổi thời gian hồi chiêu.

##2. Singularity (2 phím)

- `singularityCooldownTicks`: mặc định `[60, 120, 200]` (3 giây, 6 giây, 10 giây), phạm vi `int[3]` mỗi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu cho mỗi bậc sạc.
- `singularityDamageMultipliers`: mặc định `[1.0, 1.0, 1.0]`, phạm vi `float[3]` mỗi `0.0` ĐẾN `1000.0` - Hệ số sát thương trên mỗi cấp.

##3. Earth Drill (4 phím)

- `earthDrillCooldownTicks`: mặc định `[80, 140, 220, 320]` (4s, 7s, 11s, 16s), phạm vi `int[4]` mỗi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu cho mỗi bậc sạc.
- `earthDrillDamageMultipliers`: mặc định `[1.0, 1.0, 1.0, 1.0]`, phạm vi `float[4]` mỗi `0.0` ĐẾN `1000.0` - Hệ số sát thương trên mỗi cấp.
- `earthDrillTerrainDamage`: mặc định `true`, phạm vi `boolean` - Vị trí miệng núi lửa và dung nham vĩnh viễn (yêu cầu `terrainDamage: true`).
- `earthDrillBlockLift`: mặc định `true`, phạm vi `boolean` - Nâng các khối thật lên để tạo thành mũi khoan quay (yêu cầu `terrainDamage: true`).

##4. Supernova (7 phím)

- `supernovaCooldownTicks`: mặc định `900` (45.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu.
- `supernovaDamageMultiplier`: mặc định `1.0`, phạm vi `0.0` ĐẾN `1000.0` - Hệ số sát thương.
- `supernovaInstantKillHealthThreshold`: mặc định `50.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Mob có tối đa HP <= điều này được thực thi (0 vô hiệu hóa).
- `supernovaTerrainDamage`: mặc định `true`, phạm vi `boolean` - Khắc miệng núi lửa vĩnh viễn (yêu cầu `terrainDamage: true`).
- `supernovaBlockLift`: mặc định `true`, phạm vi `boolean` - Bóc khối đất thành lỗ đen (yêu cầu `terrainDamage: true`).
- `supernovaTerrainRadius`: mặc định `120`, phạm vi `16` ĐẾN `180` khối - Bán kính miệng hố ngang.
- `supernovaMaxDisplays`: mặc định `1800`, phạm vi `0` ĐẾN `1800` - Khối nổi quay quanh quỹ đạo tối đa (0 vô hiệu hóa tối đa FPS).

##5. Stone Cannon (3 phím)

- `stoneCannonCooldownTicks`: mặc định `[40, 80, 140, 220]` (2s, 4s, 7s, 11s), phạm vi `int[4]` mỗi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu cho mỗi bậc sạc.
- `stoneCannonDamageMultipliers`: mặc định `[1.0, 1.0, 1.0, 1.0]`, phạm vi `float[4]` mỗi `0.0` ĐẾN `1000.0` - Hệ số sát thương trên mỗi cấp.
- `stoneCannonTerrainDamage`: mặc định `true`, phạm vi `boolean` - Phá hủy khối tác động (yêu cầu `terrainDamage: true`).

##6. I am Atomic (5 phím)

- `atomicCooldownTicks`: mặc định `1200` (60.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu bắt đầu từ lúc phát nổ.
- `atomicDamage`: mặc định `9999.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Thiệt hại ở trung tâm
- `atomicShockwaveDamage`: mặc định `15.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Thiệt hại sóng xung kích mặt đất bên ngoài.
- `atomicTerrainDamage`: mặc định `true`, phạm vi `boolean` - Khai quật miệng núi lửa và làm sạch chất lỏng (yêu cầu `terrainDamage: true`).
- `atomicTerrainRadius`: mặc định `98`, phạm vi `0` ĐẾN `98` khối - Bán kính miệng núi lửa tối đa.

##7. Fuga (8 phím)

- `fugaCooldownTicks`: mặc định `1200` (60.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu bắt đầu từ lúc thả mũi tên.
- `fugaDamage`: mặc định `9999.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Sát thương lõi thiên thạch và trụ lửa.
- `fugaShockwaveDamageMultiplier`: mặc định `0.08`, phạm vi `0.0` ĐẾN `1000.0` - Tỷ lệ thiệt hại sóng xung kích của `fugaDamage`.
- `fugaIgniteEntities`: mặc định `true`, phạm vi `boolean` - Liệu vụ nổ và sóng xung kích có đốt cháy các thực thể hay không.
- `fugaShockwaveKnockback`: mặc định `true`, phạm vi `boolean` - Liệu sóng xung kích có đẩy lùi kẻ thù hay không.
- `fugaSlowness`: mặc định `true`, phạm vi `boolean` - Kẻ địch dưới thiên thạch rơi có bị làm chậm hay không.
- `fugaTerrainDamage`: mặc định `true`, phạm vi `boolean` - Khai quật miệng núi lửa (yêu cầu `terrainDamage: true`).
- `fugaTerrainRadius`: mặc định `48`, phạm vi `0` ĐẾN `64` khối - Miệng núi lửa và bán kính hiệu ứng tối đa.

##8. Silent Gate (9 phím)

- `gateCooldownTicks`: mặc định `1200` (60.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu sau khi đòn đánh kết thúc.
- `gateBeamDamage`: mặc định `80.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Sát thương trên mỗi tia sáng (tia vàng cuối cùng gây 6x).
- `gateTargetMode`: mặc định `"hostile"`, giá trị `"hostile"` | `"all"` - Cánh cổng hướng tới những sinh vật nào.
- `gateTargetRadius`: mặc định `160`, phạm vi `8` ĐẾN `256` khối - Bán kính tìm kiếm mục tiêu xung quanh caster.
- `gateBarrageTicks`: mặc định `400` (20.0 s), phạm vi `60` ĐẾN `600` bọ ve - Thời lượng đập.
- `gateWaitTicks`: mặc định `139` (~7.0 s), phạm vi `40` ĐẾN `1200` tích tắc - Thời gian chờ cho lệnh nhấp chuột phải.
- `gateSkyCircles`: mặc định `220`, phạm vi `8` ĐẾN `256` - Số vòng tròn ma thuật bầu trời.
- `gateTerrainDamage`: mặc định `true`, phạm vi `boolean` - Các miệng hố nhỏ khi chạm vào chùm tia (yêu cầu `terrainDamage: true`).
- `gateCraterRadius`: mặc định `3`, phạm vi `0` ĐẾN `6` khối - Bán kính miệng núi lửa trên mỗi chùm.

##9. Purple (27 phím)

- `blueCooldownTicks`: mặc định `60` (3.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu của màu xanh lam bắt đầu khi màu xanh lam biến mất.
- `redCooldownTicks`: mặc định `80` (4.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu của Đỏ bắt đầu khi Đỏ bắn ra.
- `purpleCooldownTicks`: mặc định `1200` (60.0 s), phạm vi `0` ĐẾN `72000` bọ ve - Đầy đủ Purple khóa Xanh và Đỏ trong suốt thời gian này; Bé nhỏ Purple Và Purple khóa quả cầu cho cả 1/4 giá trị này (mặc định là 300 tích tắc/15 giây).
- `blueReadyDamage`: mặc định `50.0`, phạm vi `1.0` ĐẾN `1,000,000.0` - Sát thương thực tế Blue phải gây ra (loại trừ quá mức cần thiết) để sẵn sàng.
- `blueReadyKills`: mặc định `3`, phạm vi `1` ĐẾN `1000` - Mob giết Blue cần phải sẵn sàng.
- `blueCoreDamage`: mặc định `20.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Thiệt hại cứ sau 5 tích tắc (0.25 s) bên trong lõi 3 khối của Blue.
- `bluePullRadius`: mặc định `8`, phạm vi `2` ĐẾN `16` khối - Bán kính kéo cho sinh vật.
- `blueEatRadius`: mặc định `5`, phạm vi `0` ĐẾN `8` khối - Bán kính ăn khối địa hình.
- `blueChargeTicks`: mặc định `160` (8.0 s), phạm vi `20` ĐẾN `600` tích tắc - Thời gian giữ tối đa cho Blue.
- `blueAnchorTicks`: mặc định `160` (8.0 s), phạm vi `20` ĐẾN `1200` tích tắc - Thời gian neo đậu sẵn sàng Blue nổi tại chỗ.
- `redChargeTicks`: mặc định `50` (2.5 s), phạm vi `10` ĐẾN `200` tích tắc - Giữ thời gian để Đỏ sạc đầy.
- `redDamage`: mặc định `500.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Sát thương Đỏ khi sạc đầy (tỷ lệ tích điện một phần 20%-100%).
- `redRange`: mặc định `100`, phạm vi `8` ĐẾN `160` khối - Phạm vi bay tối đa của màu đỏ.
- `redTunnelRadius`: mặc định `2`, phạm vi `0` ĐẾN `4` khối - Bán kính đường hầm bay của Red.
- `redCraterRadius`: mặc định `5`, phạm vi `0` ĐẾN `8` khối - Bán kính tác động của Red/end miệng núi lửa.
- `purpleRadius`: mặc định `48`, phạm vi `0` ĐẾN `64` khối - Đầy đủ Purple bán kính quả cầu miệng núi lửa (sát thương đạt tới 1.5x = 72 khối).
- `purpleDamage`: mặc định `9999.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Đầy Purple thiệt hại do phát nổ (và cơ sở cho Nhỏ Purple / Purple hình cầu).
- `blueTerrainDamage`: mặc định `true`, phạm vi `boolean` - Cho Blue ăn khối địa hình (yêu cầu `terrainDamage: true`).
- `redTerrainDamage`: mặc định `true`, phạm vi `boolean` - Cho phép Red khắc đường hầm và miệng núi lửa (yêu cầu `terrainDamage: true`).
- `purpleTerrainDamage`: mặc định `true`, phạm vi `boolean` - Hãy Purple, Bé nhỏ Purple Và Purple quả cầu xóa địa hình, nâng các khối đất lên và làm vấy bẩn miệng núi lửa (yêu cầu `terrainDamage: true`).
- `smallPurple`: mặc định `true`, phạm vi `boolean` - Cho phép nhỏ Purple khi Đỏ chạm vào Xanh lam chưa có hoặc một phần Đỏ chạm Xanh lam; tắt có nghĩa là màu đỏ đi qua.
- `smallPurpleStrength`: mặc định `1.0`, phạm vi `>= 0.0` (phao) - Cân Nhỏ Purple miệng núi lửa/damage Và Purple thiệt hại quả cầu.
- `purpleAssist`: mặc định `2.0`, phạm vi `>= 0.0` khối (phao) - Khoảng cách bắt thêm mà Xanh lam sẵn sàng đưa ra để đón Đỏ đi qua.
- `purpleNeedsFullRed`: mặc định `true`, phạm vi `boolean` - Đầy Purple yêu cầu Màu đỏ được sạc đầy (sai cho phép bất kỳ Màu đỏ nào thành Màu xanh lam sẵn sàng).
- `horizonCooldownTicks` [Mới trong 1.10.0]: mặc định `1800` (90,0 giây), phạm vi `0` đến `72000` tick - Hồi chiêu Event Horizon.
- `horizonDomainTicks` [Mới trong 1.10.0]: mặc định `400` (20,0 giây), phạm vi `100` đến `7200` tick - Thời gian Event Horizon giữ kẻ địch sau khi mở.
- `horizonDamage` [Mới trong 1.10.0]: mặc định `0.0`, phạm vi `0.0` đến `5000.0` - Sát thương mỗi giây lên kẻ địch bị giữ trong Event Horizon (`0` = không gây sát thương).

##10. Block Dominion (11 phím)

- `blockDominionCooldownTicks`: mặc định `80` (4.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu sau khi rẽ Block Dominion cất cánh, hạ cánh bổ nhào hoặc hết hạn bay.
- `blockDominionCapacity`: mặc định `48`, phạm vi `4` ĐẾN `96` khối - Số khối quỹ đạo tối đa bạn có thể kiểm soát cùng một lúc.
- `blockDominionDamage`: mặc định `45.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Sát thương cơ bản cho các khối bắn, Hạ cánh Anh hùng, Lặn sao băng, chém cánh và Monolith Cage.
- `blockDominionBlastRadius`: mặc định `2.5`, phạm vi `0.0` ĐẾN `16.0` khối - Bán kính sát thương lan ra khi khối bắn trúng.
- `blockDominionCraterRadius`: mặc định `1.8`, phạm vi `0.0` ĐẾN `8.0` khối - Bán kính miệng núi lửa khi khối bắn trúng (yêu cầu `terrainDamage` Và `blockDominionTerrainDamage` đã bật).
- `blockDominionProjectileSpeed`: mặc định `3.2`, phạm vi `0.5` ĐẾN `10.0` - Tốc độ bay của khối bắn.
- `blockDominionTerrainDamage`: mặc định `true`, phạm vi `boolean` - Khi `false`, vào Chế độ an toàn: triệu hồi các khối tạm thời mà không lấy hoặc phá vỡ bất kỳ khối thế giới nào, không để lại miệng núi lửa và biến mất hoàn toàn khi tắt.
- `blockDominionWingMaxTicks` [Mới vào 1.8.0]: mặc định `0` (không giới hạn), phạm vi `0` ĐẾN `72000` tích tắc - Max liên tục Block Wings thời gian bay trước khi tự động gập cánh và kích hoạt thời gian hồi chiêu.
- `blockDominionWingMaxSpeedBps` [Mới ở 1.10.0]: mặc định `62.0`, phạm vi `20.0` đến `100.0` block/giây - Chỉnh tốc độ bay tối đa của Block Wings (cũng chỉnh được qua `/godwand config wingMaxSpeed`).
- `blockDominionLandingCooldown` [Mới vào 1.8.0]: mặc định `true`, phạm vi `boolean` - Bắt đầu Block Dominion hồi chiêu ngay lập tức khi lao xuống từ Block Wings (Lặn sao băng hoặc Đổ bộ anh hùng).
- `blockDominionAllowUnbreakable` [Mới vào 1.8.1]: mặc định `false`, phạm vi `boolean` - Cho phép Block Dominion để nâng và ném Bedrock, Rào chắn và các khối đầy đủ không thể phá vỡ khác (tắt theo mặc định để giữ an toàn cho thế giới Sinh tồn bình thường).

##11. Sword Rain (10 phím - Mới về 1.8.0)

- `swordCooldownTicks` [Mới vào 1.8.0]: mặc định `1200` (60.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu sau Sword Rain kết thúc.
- `swordDamage` [Mới vào 1.8.0]: mặc định `40.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Sát thương trên mỗi thanh kiếm thần trong cơn bão.
- `swordFinisherDamage` [Mới vào 1.8.0]: mặc định `9999.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Sát thương của chiêu kết liễu 開天 (Thiên kiếm chém thiên) khổng lồ.
- `swordFinisherRadius` [Mới vào 1.8.0]: mặc định `24`, phạm vi `0` ĐẾN `48` khối - Vụ nổ tác động và bán kính miệng núi lửa của người về đích.
- `swordTargetMode` [Mới vào 1.8.0]: mặc định `"hostile"`, giá trị `"hostile"` | `"all"` - Những sinh vật mà cơn bão kiếm nhắm tới (vẫn tôn trọng `spellTargets` Và `pvp` khi bị đánh).
- `swordTargetRadius` [Mới vào 1.8.0]: mặc định `224`, phạm vi `8` ĐẾN `256` khối - Bán kính tìm kiếm mục tiêu xung quanh bánh xe.
- `swordWaitTicks` [Mới vào 1.8.0]: mặc định `139` (~7.0 s), phạm vi `40` ĐẾN `1200` tích tắc - Thời gian chờ cho lệnh nhấp chuột phải của bạn trước khi khởi chạy tự động.
- `swordSkySwords` [Mới vào 1.8.0]: mặc định `1200`, phạm vi `500` ĐẾN `1300` - Tổng số kiếm thần vàng được triệu hồi trên bầu trời (thấp hơn để mượt mà hơn FPS).
- `swordTerrainDamage` [Mới vào 1.8.0]: mặc định `true`, phạm vi `boolean` - Cho phép Sword Rain miệng núi lửa và vết nứt mặt đất rực lửa (đòi hỏi `terrainDamage: true`).
- `swordFissureLength` [Mới vào 1.8.0]: mặc định `160`, phạm vi `8` ĐẾN `160` khối - Chiều dài của vết nứt mặt đất rực được chạm khắc bởi người hoàn thiện.

##12. Ice Domain (18 phím - Mới về 1.9.0)

- `iceCooldownTicks` [Mới vào 1.9.0]: mặc định `2400` (120.0 s), phạm vi `0` ĐẾN `72000` tích tắc - Thời gian hồi chiêu sau Ice Domain kết thúc.
- `iceDomainRadiusBlocks` [Mới vào 1.9.0]: mặc định `160`, phạm vi `32` ĐẾN `256` khối - Bán kính của tinh thể Ice Domain và Mái vòm Thời gian.
- `iceDomainTicks` [Mới vào 1.9.0]: mặc định `1200` (60.0 s), phạm vi `100` ĐẾN `7200` bọ ve - Thời lượng hoạt động tối đa của Ice Domain.
- `iceFreezeTicks` [Mới vào 1.9.0]: mặc định `300` (15.0 s), phạm vi `40` ĐẾN `2400` tích tắc - Mục tiêu trong thời gian bị đóng băng khi bị tấn công Ice Domain di chuyển.
- `iceNearFreezeBlocks` [Mới vào 1.9.0]: mặc định `4`, phạm vi `0` ĐẾN `16` khối - Bán kính sương giá tầm gần xung quanh bánh xe bên trong miền (`0` vô hiệu hóa).
- `iceTimeScale` [Mới vào 1.9.0]: mặc định `0.0`, phạm vi `0.0` ĐẾN `1.0` - Tốc độ thời gian bên trong Time Dome (`0.0` = Dừng toàn thời gian, `1.0` = tốc độ bình thường; có thể điều chỉnh sống trong K).
- `iceThawTicks` [Mới vào 1.9.0]: mặc định `60` (3.0 s), phạm vi `10` ĐẾN `600` tích tắc - Thời gian tan băng mượt mà khi miền kết thúc.
- `iceWeakTicks` [Mới vào 1.9.0]: mặc định `200` (10.0 s), phạm vi `0` ĐẾN `2400` bọ ve - Thời gian yếu được áp dụng sau khi mục tiêu tan băng (`0` vô hiệu hóa).
- `iceTerrainDamage` [Mới vào 1.9.0]: mặc định `true`, phạm vi `boolean` - Cho phép Frost Lance miệng núi lửa, Slash vết cắt và cụm tinh thể vĩnh viễn (yêu cầu `terrainDamage: true`).
- `icePermanentClusters` [Mới vào 1.9.0]: mặc định `5`, phạm vi `0` ĐẾN `12` - Số cụm tinh thể vĩnh viễn còn sót lại sau khi miền kết thúc (khi có thiệt hại về địa hình).
- `iceMovesWithoutDomain` [Mới vào 1.9.0]: mặc định `true`, phạm vi `boolean` - Cho phép Frost Lance, Slash, Và Frost Aura được bỏ ra ngoài một hoạt động Ice Domain.
- `iceDiveCooldownTicks` [Mới vào 1.9.0]: mặc định `80` (4.0 s), phạm vi `0` ĐẾN `1200` tích tắc - Thời gian hồi chiêu cho Frost Lance (Nhấp chuột trái).
- `iceDiveDamage` [Mới vào 1.9.0]: mặc định `24.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - AoE tác động thiệt hại của Frost Lance.
- `iceAuraRadius` [Mới vào 1.9.0]: mặc định `16`, phạm vi `4` ĐẾN `48` khối - Bán kính tiếp cận của Frost Aura sóng (Giữ chuột phải).
- `iceAuraDamage` [Mới vào 1.9.0]: mặc định `2.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Thiệt hại mỗi Frost Aura xung (5 xung/sec).
- `iceAuraCooldownTicks` [Mới vào 1.9.0]: mặc định `120` (6.0 s), phạm vi `0` ĐẾN `1200` bọ ve - Thời gian hồi chiêu sau khi phát hành Frost Aura.
- `iceSlashCooldownTicks` [Mới vào 1.9.0]: mặc định `400` (20.0 s), phạm vi `0` ĐẾN `2400` tích tắc - Thời gian hồi chiêu cho Slash (Lén + Chuột trái).
- `iceSlashDamage` [Mới vào 1.9.0]: mặc định `40.0`, phạm vi `0.0` ĐẾN `1,000,000.0` - Thiệt hại do Slash (phá vỡ các mục tiêu đã bị đóng băng).

## 13. Crimson Shrine (17 tùy chọn - Mới trong 1.10.0)

- `rendDamage` (**Rend / hit**): mặc định `12.0`, phạm vi `0.0` đến `5000.0` - Sát thương các nhát đầu của chuỗi Rend khi ở ngoài lãnh địa.
- `rendDomainDamage` (**Rend in Shrine**): mặc định `16.0`, phạm vi `0.0` đến `5000.0` - Thay cho `rendDamage` ở các nhát đầu chuỗi Rend khi lãnh địa Crimson Shrine đang mở.
- `rendFinalDamage` (**Rend finisher**): mặc định `24.0`, phạm vi `0.0` đến `5000.0` - Sát thương nhát kết liễu cuối chuỗi Rend (áp dụng cả trong lẫn ngoài miếu).
- `rendCooldownTicks`: mặc định `80` (4,0 giây), phạm vi `0` đến `1200` tick - Hồi chiêu chuỗi Rend.
- `cleaveDamage` (**Cleave**): mặc định `22.0`, phạm vi `0.0` đến `5000.0` - Sát thương nhát chém chính của Cleave.
- `pursuitDamage` (**Cleave / follow-up**): mặc định `7.0`, phạm vi `0.0` đến `5000.0` - Sát thương mỗi nhịp chém truy kích tự động bám theo hất tung/chém bồi lên mob còn sống sau khi trúng Cleave.
- `chainDamage` (**Cleave / chain**): mặc định `9.0`, phạm vi `0.0` đến `5000.0` - Sát thương đòn chém lan sang tối đa 6 kẻ địch trong bán kính 10 block (**chỉ kích hoạt khi đang mở lãnh địa**).
- `cleaveCooldownTicks`: mặc định `120` (6,0 giây), phạm vi `0` đến `1200` tick - Hồi chiêu Cleave.
- `worldSlashDamage` (**World Slash**): mặc định `1500.0`, phạm vi `0.0` đến `50000.0` - Sát thương đại chiêu World Slash khi tụ đầy (tầm xa tới 192 block).
- `worldCooldownTicks`: mặc định `-1` (75,0 giây), phạm vi `-1` đến `72000` tick - Hồi chiêu World Slash (`-1` dùng mặc định 75 giây).
- `shrineDamage` (**Shrine / hit**): mặc định `6.0`, phạm vi `0.0` đến `5000.0` - Sát thương mỗi đợt chém tự động của lãnh địa lên mọi kẻ địch đứng bên trong.
- `shrineDomainTicks`: mặc định `600` (30,0 giây), phạm vi `100` đến `7200` tick - Thời gian lãnh địa duy trì.
- `shrineCooldownTicks`: mặc định `-1` (180,0 giây), phạm vi `-1` đến `72000` tick - Hồi chiêu lãnh địa (`-1` dùng mặc định 180 giây).
- `rendTerrain`: mặc định `true`, phạm vi `boolean` - Rend được cắt block.
- `cleaveTerrain`: mặc định `true`, phạm vi `boolean` - Cleave được cắt block.
- `worldSlashTerrain`: mặc định `true`, phạm vi `boolean` - World Slash được cắt block.
- `worldSlashUnbreakable`: mặc định `false`, phạm vi `boolean` - World Slash cắt được cả bedrock và các block không thể phá.
- `shrineTerrain`: mặc định `true`, phạm vi `boolean` - Nhát chém của lãnh địa được cắt block.

## Enuma Elish

- `enumaCooldownTicks` (`1800`) — Hồi chiêu theo tick (90 giây)
- `enumaLength` (`240`) — Tầm xa theo khối
- `enumaWidth` (`112`) — Chiều rộng tối đa theo khối
- `enumaDamage` (`84`) — Sát thương mỗi lần trúng
- `enumaFinalDamage` (`360`) — Sát thương vụ nổ cuối
- `enumaTerrain` (`true`) — Cho phép phá địa hình khi bật `terrainDamage`
- `enumaTerrainBudget` (`8192`) — Số khối tối đa mỗi tick. Đặt 0 để tắt phá

## Radiant Ki

- `kiTeleportRange` (`192`, `8` đến `256`) — Tầm Flash Step theo khối
- `kiBeamDamage` (`60`, `0` đến `50000`) — Sát thương Ki Wave mỗi lần trúng
- `kiBeamTerrain` (`true`) — Ki Wave phá địa hình khi bật `terrainDamage`
- `kiTeleportCooldownTicks` (`0`, `0` đến `72000`) — Hồi chiêu Flash Step
- `kiBeamCooldownTicks` (`0`, `0` đến `72000`) — Hồi chiêu Ki Wave, tính từ lúc sóng tắt
- `instinctTicks` (`1200`) — Thời gian Silver Sense (60 giây). Đặt `0` để giữ đến khi bạn nhấn LMB + RMB lần nữa. Giá trị khác được giữ trong khoảng `100` đến `72000`
- `instinctCooldownTicks` (`1200`, `0` đến `72000`) — Hồi chiêu Silver Sense (60 giây)
- `instinctDodgePlayers` (`true`) — Silver Sense né cả người chơi khác. Khi tắt, đòn đánh và chiêu của họ tác động được lên bạn
- `instinctDodgeKill` (`true`) — Silver Sense né cả `/kill`, ngay từ lúc bắt đầu thức tỉnh
- `kiBombDamage` (`1200`, `0` đến `50000`) — Sát thương World Sphere
- `kiBombRadius` (`20`, `4` đến `48`) — Bán kính sát thương World Sphere theo khối. Hố rộng hơn, mặc định khoảng 58 khối
- `kiBombTerrain` (`true`) — World Sphere phá địa hình khi bật `terrainDamage`
- `kiBombCooldownTicks` (`1800`, `0` đến `72000`) — Hồi chiêu World Sphere (90 giây)
