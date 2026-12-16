---
title: 'Block Dominion'
---

提升並指揮至 `blockDominionCapacity` （預設 48 個，4–96）附近的區塊（AUTO 皮膚： **Command Staff**，請求者 PiuPiu2097）：

- **開啟並收集：** 按 **Shift + 左鍵點選** 啟用或停用。左鍵點擊一個方塊，將其提升到軌道上，或左鍵點擊空氣，一次從周圍的地面、牆壁或柱子上拉出最多 24 個暴露的方塊。
- **Sky Pillar （`2x Shift`):** 按兩下 **Shift** 地面上有 4 個以上的方塊，可以在腳下升起臨時石柱（最高 48 個方塊高），用於躲避小怪或發射到高空。按兩下**Shift** 再次在任何高度停止並棲息（或再次回憶），按 **Space** 跳出，或 **按兩下 Space** 將所有柱塊直接拉入 **Block Wings**。
- **Block Wings & 飛越翼 Slash:** **按兩下 Space**（6+塊）形成 Block Wings。按 **Shift + Space** 在 **懸停** 和 **滑行** 之間切換，按住 **Ctrl** 或 **Space** 提升或保持 *_Shift + 右鍵點選_，將方塊落到下面的敵人身上。高速飛過小怪，用你的翅膀直接砍穿它們。
- **英雄著陸和三層流星俯衝：** 從飛行中著陸會發出衝擊波，將附近的地面方塊拋向空中，然後將它們猛擊回去。飛行時直視下方，進入俯衝狀態 - 俯衝得越高，機翼折疊越緊，穿過三個衝擊層，直到火山**Cataclysm** 碰撞。附近的多人遊戲玩家也會根據距離感受到衝擊波。預設情況下 （`blockDominionLandingCooldown: true`），從翅膀上猛擊下來立即觸發冷卻；伺服器所有者還可以通過以下方式限制機翼飛行時間 `blockDominionWingMaxTicks`。
- **Monolith Cage：** 左鍵點擊一個生物（使用 8 個方塊），將其舉起並鎖定在半空中的石籠內（針對大型生物和 Boss 進行動態縮放），然後用石矛從六個側面將其刺穿。
- **格擋射擊、齊射和被動護盾：** 右鍵單擊可發射單一格擋，或按住右鍵可進行快速齊射（基礎傷害） `blockDominionDamage` = 45.0, 濺 `blockDominionBlastRadius` = 2.5, 火山口 `blockDominionCraterRadius` = 1.8， 速度 `blockDominionProjectileSpeed` = 3.2）。軌道塊會自動保護你（在第一人稱視角中輕輕透視）並將彈體反射回攻擊者 - 較重的打擊會消耗更多的塊，而比你剩餘的塊更強的攻擊會突破你的防禦。
- **安全模式：**何時 `terrainDamage: false` 或者 `blockDominionTerrainDamage: false`, Block Dominion 召喚臨時物塊而不是佔據或破壞世界物塊，造成傷害時不會造成彈坑或地形劇變，並且在關閉時會乾淨地消失。
- **冷卻：** `blockDominionCooldownTicks` 轉動後（4 秒/80 刻） Block Dominion 起飛、俯衝降落或達到機翼飛行極限。
