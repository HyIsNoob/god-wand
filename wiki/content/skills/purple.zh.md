---
title: 'Purple'
---

兩個球體，每隻手一個：

- **藍色（按住左鍵）：** 重力球沿著您的目標移動 8 格，具有動量。將小怪拉入其中 `bluePullRadius` （8塊），優惠 `blueCoreDamage` (20) 每 5 個刻度 (0.25 s) 在其 3 塊核心內，併吞噬其中鬆散的地形 `blueEatRadius` （5 個方塊，當地形傷害開啟時）。交易後變得**準備** `blueReadyDamage` (50) 真實傷害（沒有過度殺傷）或 `blueReadyKills` (3) 殺人；內十字線環變成純青色。在準備好之前放手會讓它消失。準備好後放手，將其輕輕向前拋；它漂流到停下來並錨定 `blueAnchorTicks` （8 秒/160 滴答聲）。在 `blueChargeTicks` （8 秒/160 滴答）限制，就緒的藍色錨會自動錨定，而未就緒的藍色錨會消失。冷卻： `blueCooldownTicks` （3 秒/60 個刻度），從藍色消失時開始。
- **紅色（按住右鍵）：** 費用已滿 `redChargeTicks` （2.5 秒/50 刻）；外十字環順時針填充，滿時閃爍。根據需要繼續按住（點擊 < 0.3 s 或潛行取消，沒有冷卻時間）。釋放開火：飛行 3 格/tick 最多 `redRange` （100 塊），雕刻一個 `redTunnelRadius` （2 個街區）隧道，優惠高達 `redDamage` （500，以裝藥比例縮放 20%-100%），在擊退前有 3 次擊中停止，並引爆成 `redCraterRadius` （5 個方塊）地面上或最大範圍內的隕石坑。全紅將射手踢了回來（`redRecoil`）。冷卻： `redCooldownTicks` （4 秒/80 滴答聲），從發射時開始。
- **滿的 Purple:** A 充滿電紅色（除非 `purpleNeedsFullRed: false`）打出準備好的藍球。 A 準備好了，藍伸出手來 `purpleAssist` (2) 额外的方块来捕捉路过的红球。播放 Purple `purpleRadius` （48 個方塊），將火山口染成紫色，並進行交易 `purpleDamage` (9,999)以內 1.5x 半徑（72 個方塊）。跨玩家工作（玩家 A的藍色 + 玩家 B 的紅色）。鎖定藍色和紅色 `purpleCooldownTicks` （60 秒/1200 滴答聲）。
- **小的 Purple：** 任何其他紅色變成藍色（未就緒的藍色或部分紅色）。沒有過場動畫；後當場爆炸 2.5 s（50 個刻度）。彈坑的大小和傷害隨著藍色的充電量而增加（0.4-0.8 因子，按比例縮放 `smallPurpleStrength`）。禁用與 `smallPurple: false`。快速組合：發射紅色，然後在其路徑上召喚藍色。鎖定藍色和紅色 1/4 的 `purpleCooldownTicks` （15 秒/300 滴答聲）。
- **Hollow Purple （按住兩個按鈕）：** 同時按住左鍵點選和右鍵點選。兩個球徑直衝進來（在 0.9 s / 18 滴答聲，解鎖從 40% 到 100% 功率的早期部分充電發射），並透過就緒環 + 提示音達到完全充電 2.5 s（50 個刻度）。以雙手緊握的姿勢自由環顧四周（當 `blueRedThirdPerson` 0.9 s 直接向前射擊 2.0 區塊/tick 最多 120 個區塊，雕刻 5 個區塊的隧道並進行交易 `purpleDamage * 0.2 * smallPurpleStrength` (1,999.8 充滿電）。之前發布 0.9 s 取消且沒有冷卻時間。按下裡面的兩個按鈕 0.3 s（6 个刻度输入宽限）永远不会单独闪烁蓝色或红色。鎖定藍色和紅色 1/4 的 `purpleCooldownTicks` （15 秒/300 滴答聲）。
- **冷卻 HUD `"Blue: 3s"` 藍色， `"Red: 4s"` 紅色，或 `"Purple: 15s"` 紫色時 Purple 都鎖定了。

## Purple 多人遊戲（玩家 A

- 誰的 Purple： 滿的 Purple =兩者（都看過過場動畫）|小的 Purple = 兩者
- 傷害、死亡、 XP Purple = B（紅色射手）|小的 Purple =B
- 「想像品質」進展（`purple`）： 滿的 Purple = 否（由小 Purple & Purple 球體）|小的 Purple = A 和乙
- 「不，我會贏」進步（`purple_kill`）： 滿的 Purple = A 和 B（殺戮時）|小的 Purple = 否
- 是 A B傷害：滿 Purple = 否 |小的 Purple = 否
- 其他玩家：僅與 `pvp` 上（兩者）
- 冷卻時間：滿 Purple = 均鎖定 60 秒 |小的 Purple = 均鎖定 15 秒

## Event Horizon（1.10.0 新增）

- 手持 Purple 時按 **潛行 + 右鍵** 展開封閉領域。過場動畫結束後，你與周圍水平 48 格內的敵人（上方 40 格、下方 16 格內，頭頂飛行的頭目也算）會被拉進一個專屬的虛空空間。
- 在空間內，敵人在 `horizonDomainTicks`（20 秒 / 400 tick）內無法移動、攻擊、使用物品或施放技能。你可以繼續對它們使用 Blue、Red 和 Hollow Purple。
- 領域本身不造成傷害（`horizonDamage` = 每秒 0）也不破壞方塊。你不會被定身。時間結束、再次按 **潛行 + 右鍵**、或你死亡或離開時，所有人都會回到原位。
- 冷卻：`horizonCooldownTicks`（90 秒 / 1800 tick）。在 `K` 中用 **Domain BGM** 調整音樂音量。
