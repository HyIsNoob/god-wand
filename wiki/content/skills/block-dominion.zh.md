---
title: 'Block Dominion'
---

舉起並指揮最多 `blockDominionCapacity`（預設 48，可調 4–96）個周圍方塊（AUTO 外觀：**Command Staff**，由 PiuPiu2097 提議）：

- **開啟與收集：** 按 **Shift + 左鍵** 啟用或關閉。點方塊可舉起至環繞軌道，對空氣點左鍵一次拉起周圍地面、牆面或石柱最多 24 個方塊。
- **Sky Pillar（`連按兩次 Shift`）：** 持有 4 個方塊以上時在地面連按兩次 **Shift**，於腳下升起最高 48 格的臨時石柱。再連按兩次 **Shift** 可暫停或收回，按 **Space** 躍起，或**連按兩次 Space** 直接將整根石柱轉為 **Block Wings**。
- **Block Wings 與掠翼斬擊：** 持有 6 個方塊以上時**連按兩次 Space** 展開方塊之翼。按 **Shift + Space** 切換**懸停（Hover）**與**滑翔（Glide）**，按住 **Ctrl** 或 **Space** 加速，或按住 **Shift + 右鍵** 對下方敵人灑落方塊雨。高速掠過敵人時雙翼會直接斬擊目標。可在 **K** 選單調整 **Wing Max Speed**（`blockDominionWingMaxSpeedBps`，`20–100 blocks/s`，預設 `62`），或用 `/godwand config wingMaxSpeed` 設定最高飛行速度。
- **英雄落地與三段 Meteor Dive：** 飛行著陸時會放出衝擊波震飛周圍地面方塊。飛行中直視下方會進入俯衝，隨高度累積三段威力直至 **Cataclysm** 重擊。預設（`blockDominionLandingCooldown: true`）俯衝落地立即進入冷卻；伺服器管理員亦可用 `blockDominionWingMaxTicks` 限制單次飛行時間。
- **Monolith Cage：** 左鍵點擊生物（消耗 8 個方塊）將其舉至半空並鎖入石籠（會隨大型生物與 Boss 動態放大），再從六面射出石矛貫穿。
- **方塊射擊、連射與被動護盾：** 點右鍵發射單一方塊，按住右鍵連續齊射（`blockDominionDamage` = 45.0、`blockDominionBlastRadius` = 2.5、`blockDominionCraterRadius` = 1.8、`blockDominionProjectileSpeed` = 3.2）。環繞方塊會自動格擋傷害並反彈投射物。
- **安全模式：** 關閉 `terrainDamage` 或 `blockDominionTerrainDamage` 時，技能會召喚臨時方塊而不破壞世界方塊，照常造成傷害、不留彈坑，關閉後乾淨消失。
- **冷卻：** 關閉技能、俯衝著陸或達到飛行上限後進入 `blockDominionCooldownTicks`（4 秒 / 80 tick）。
