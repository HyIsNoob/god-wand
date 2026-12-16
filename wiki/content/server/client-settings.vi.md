---
title: 'Cài đặt máy khách'
---

[Mở trình tạo cấu hình](/server/config-builder).

Hầu hết các tùy chọn cũng có trong menu cài đặt trong trò chơi (**K**). Công tắc **Cắt cảnh** trong K chuyển đổi menu `atomicCutscene`, `fugaCutscene`, `gateCutscene`, `swordCutscene`, `iceCutscene`, Và `purpleCutscene` tất cả cùng một lúc.

- `wandSkin`: mặc định `"AUTO"`, giá trị `AUTO` | `DEFAULT` | `AQUA_HEARTIA` | `SHADOW_BLADE` | `SILENT_WITCH` | `COMMAND_STAFF` | `ALASTOR_WAND` | `FIST` (thi triển tất cả 12 kỹ năng bằng tay không) - Wand Model.
- `liteVfx` [Mới vào 1.9.0]: mặc định `false`, phạm vi `boolean` - **VFX Chất lượng** (`false` = Đầy đủ, `true` = Lite): trình đổ bóng nhẹ hơn và giảm mật độ hạt đông cứng để mượt mà hơn FPS.
- `postEffects`: mặc định `true`, phạm vi `boolean` - Đăng Shader.
- `impactFrames`: mặc định `true`, phạm vi `boolean` - Khung tác động.
- `cameraFov`: mặc định `true`, phạm vi `boolean` - Năng động FOV.
- `skyBlackout`: mặc định `true`, phạm vi `boolean` - Bầu trời mất điện.
- `targetMarker`: mặc định `true`, phạm vi `boolean` - Điểm đánh dấu mục tiêu.
- `atomicCutscene`: mặc định `true`, phạm vi `boolean` - I am Atomic đoạn phim cắt cảnh (JSON chuyển đổi theo từng kỹ năng).
- `fugaCutscene`: mặc định `true`, phạm vi `boolean` - Fuga đoạn phim cắt cảnh (JSON chuyển đổi theo từng kỹ năng).
- `gateCutscene`: mặc định `true`, phạm vi `boolean` - Silent Gate đoạn phim cắt cảnh (JSON chuyển đổi theo từng kỹ năng).
- `swordCutscene` [Mới vào 1.8.0]: mặc định `true`, phạm vi `boolean` - Sword Rain đoạn phim cắt cảnh (JSON chuyển đổi theo từng kỹ năng).
- `iceCutscene` [Mới vào 1.9.0]: mặc định `true`, phạm vi `boolean` - Ice Domain đoạn phim cắt cảnh (JSON chuyển đổi theo từng kỹ năng).
- `iceMoveCameras` [Mới vào 1.9.0]: mặc định `true`, phạm vi `boolean` - Ảnh chụp bằng máy ảnh có khung ngắn cho Ice Domain di chuyển (Frost Lance, Slash, Frost Aura).
- `blueRedThirdPerson`: mặc định `false`, phạm vi `boolean` - Purple: Người thứ ba (tự động trở thành người thứ ba khi sử dụng Xanh, Đỏ hoặc Hollow Purple).
- `purpleCutscene`: mặc định `true`, phạm vi `boolean` - Purple đoạn phim cắt cảnh (JSON chuyển đổi theo từng kỹ năng).
- `soundVolume`: mặc định `1.0`, phạm vi `0.0` ĐẾN `1.0` - Thanh trượt âm lượng Skill Sound (chỉ âm thanh mod).
- `domainBgmVolume` [Mới trong 1.10.0]: mặc định `1.0`, phạm vi `0.0` đến `1.0` - Thanh trượt **Domain BGM** cho nhạc của Event Horizon và Crimson Shrine. `0.0` tắt nhạc nhưng vẫn giữ hiệu ứng âm thanh.
- `skillHud`: mặc định `true`, phạm vi `boolean` - Kỹ năng HUD (Màu xanh da trời/Red nhẫn chữ thập và Block Dominion bộ đếm khối).
- `dominionGuide`: mặc định `true`, phạm vi `boolean` - Hướng dẫn điều khiển (nhỏ gọn Block Dominion Và Purple hướng dẫn điều khiển ở góc dưới bên trái, độc lập với `skillHud`).
- `dominionWingPerch`: mặc định `true`, phạm vi `boolean` - Cá rô di chuột nhàn rỗi (ON = bệ đỡ chân + cánh cuộn tròn khi đứng yên; OFF = nhịp đập cánh hoạt động kích thước đầy đủ không có bệ đỡ chân).
- `dominionAutoDefense`: mặc định `true`, phạm vi `boolean` - Cánh tự động phòng thủ (ON = quay quanh/wing các khối tự động vỡ ra để đỡ đòn và đánh chặn đạn; OFF = bảo quản nguyên cánh).
- `dominionCutsceneWings`: mặc định `false`, phạm vi `boolean` - Cánh cắt cảnh (tiếp tục hoạt động Block Wings dang thẳng đứng về phía sau bạn trong tất cả các đoạn cắt cảnh kỹ năng).
- `bareHand`: mặc định `true`, phạm vi `boolean` - Tay trần (tay trần góc nhìn thứ nhất dành cho Purple Và Fuga).
- `redRecoil`: mặc định `true`, phạm vi `boolean` - Red Recoil (Đỏ tích điện đẩy người bắn về phía sau).
- `cameraShake`: mặc định `1.0`, phạm vi `0.0` ĐẾN `1.0` - Cường độ rung máy.
- `bloomStrength`: mặc định `0.85`, phạm vi `0.0` ĐẾN `1.5` - Sức mạnh nở hoa.
- `bloomDownsample`: mặc định `4`, phạm vi `2` ĐẾN `8` (int) - JSON chỉ một; bước chất lượng nở hoa (8 cho cao hơn FPS).
