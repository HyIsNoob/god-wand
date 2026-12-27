---
title: 'Cài đặt máy khách'
---

[Mở trình tạo cấu hình](/server/config-builder).

Hầu hết các tùy chọn đều có sẵn trong menu cài đặt trong game (**K**). Công tắc **Cutscenes** trong **K** bật/tắt cắt cảnh của các kỹ năng cùng lúc.

- `enumaCamera` (`true`) — Camera điện ảnh của Enuma Elish.
- `kiCutscene` (`true`) — Cutscene của Radiant Ki (Silver Sense và World Sphere).
- `instinctCamera` (`0`) — Góc nhìn khi bật Silver Sense: `0` góc nhìn thứ ba, `1` góc nhìn thứ nhất.
- `instinctStepUp` (`true`) — Bước thẳng lên bậc cao một khối khi bật Silver Sense.
- `wandSkin`: mặc định `"AUTO"`, các giá trị `AUTO` | `DEFAULT` | `AQUA_HEARTIA` | `SHADOW_BLADE` | `SILENT_WITCH` | `COMMAND_STAFF` | `ALASTOR_WAND` | `EA` | `FIST` (thi triển bằng tay không cho cả 15 kỹ năng) — Skin trượng.
- `liteVfx`: mặc định `false` — **VFX Quality** (`false` = Full, `true` = Lite): hiệu ứng nhẹ hơn để tăng FPS.
- `postEffects`: mặc định `true` — Hiệu ứng hậu kỳ (Post Shaders).
- `impactFrames`: mặc định `true` — Khung hình chớp đánh (Impact Frames).
- `cameraFov`: mặc định `true` — FOV động khi dùng chiêu.
- `skyBlackout`: mặc định `true` — Làm tối bầu trời khi tụ chiêu lớn.
- `targetMarker`: mặc định `true` — Đánh dấu mục tiêu.
- `atomicCutscene`, `fugaCutscene`, `gateCutscene`, `swordCutscene`, `iceCutscene`, `purpleCutscene`, `crimsonCutscene`: mặc định `true` — Công tắc cắt cảnh riêng cho từng kỹ năng trong `config/godwand-client.json` (`crimsonCutscene` là **Crimson Shrine camera** trong **K**).
- `cleaveShoulder`, `crimsonShoulder` *(Mới trong 1.10.0)*: mặc định `true` — Góc quay vai ngắn cho **Cleave camera** và **World Slash camera** trong **K**.
- `iceMoveCameras`: mặc định `true` — Góc quay ngắn khi dùng các chiêu Ice Domain (Frost Lance, Slash, Frost Aura).
- `blueRedThirdPerson`: mặc định `false` — Tự chuyển góc nhìn thứ ba khi dùng Blue, Red hoặc Hollow Purple.
- `soundVolume`: mặc định `1.0` (`0.0` đến `1.0`) — Âm lượng hiệu ứng kỹ năng (chỉ áp dụng cho âm thanh của mod).
- `domainBgmVolume` *(Mới trong 1.10.0)*: mặc định `1.0` (`0.0` đến `1.0`) — Thanh trượt **Domain BGM** cho nhạc của Event Horizon và Crimson Shrine (`0.0` tắt nhạc nhưng vẫn giữ hiệu ứng âm thanh).
- `skillHud`: mặc định `true` — HUD kỹ năng (vòng tâm ngắm, thời gian hồi chiêu và bộ đếm block của Block Dominion).
- `dominionGuide`: mặc định `true` — Bảng hướng dẫn phím gọn ở góc dưới bên trái (cho Block Dominion, Purple, Ice Domain và Crimson Shrine, tách riêng với `skillHud`).
- `dominionWingPerch`: mặc định `true` — Chế độ đứng lơ lửng (`true` = bệ đỡ dưới chân + khép cánh khi đứng yên; `false` = vỗ cánh liên tục không cần bệ đỡ).
- `dominionAutoDefense`: mặc định `true` — Tự động phòng thủ bằng cánh (`true` = block tự tách ra đỡ đòn và chặn đạn; `false` = giữ nguyên đôi cánh).
- `dominionCutsceneWings`: mặc định `false` — Hiện Block Wings đang bật ở sau lưng trong lúc phát cắt cảnh.
- `bareHand`: mặc định `true` — Hiện tay trần ở góc nhìn thứ nhất khi dùng Purple và Fuga.
- `redRecoil`: mặc định `true` — Độ giật lùi khi bắn Red tụ đầy.
- `cameraShake`: mặc định `1.0` (`0.0` đến `1.0`) — Độ rung camera.
- `bloomStrength`: mặc định `0.85` (`0.0` đến `1.5`) — Độ sáng tỏa (Bloom).
- `bloomDownsample`: mặc định `4` (`2` đến `8`, chỉ chỉnh trong JSON) — Mức giảm tải hiệu ứng tỏa sáng (số càng cao FPS càng mượt).
