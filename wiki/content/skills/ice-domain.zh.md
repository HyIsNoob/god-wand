---
title: 'Ice Domain'
---

位於**技能輪**第 2 頁**。展開一個 `iceDomainRadiusBlocks` （160 塊）水晶王國擁有自己的過場動畫、配樂和循環氛圍：

- **時間穹頂 (`Sneak + Right-click`):** 鑄造（或提前結束）160 塊圓頂持久 `iceDomainTicks` （60 秒/1200 滴答聲）。裡面， `iceTimeScale` （`0.0` 預設完整時間停止.. `1.0` 正常速度，可調現場 `K`）停止或減慢生物、其他玩家（移動+轉彎）、箭頭、投擲的彈體、天氣和粒子（`600` FIFO 蓋滿/ `200` 精簡版）。被控制的目標會因冰藍色而顫抖，垂死的生物會乾淨俐落地死去，而不死生物不會在領域的夜空下燃燒。臨時霜透過防碰撞持久日誌乾淨地解凍回原塊；可選的永久冰簇（`icePermanentClusters` = 5) 啟用地形破壞時不變。
- **Frost Lance （`Left-click`):** 形成一根頭頂水晶長矛，猛擊目標，造成傷害 `iceDiveDamage` （24.0） AoE 傷害，增加霜刺/crater 當地形傷害開啟時，冰凍會擊中敵人 `iceFreezeTicks` （15 秒/300 滴答聲）。冷卻： `iceDiveCooldownTicks` （4 秒/80 個刻度）。
- **Slash （`Sneak + Left-click`， 或者 `Left-click` 持有時 Frost Aura):** 繪製冰刃和護套，用冰凍裂縫和深紅色絲帶進行橫掃 100 格的切割（`iceSlashDamage` = 40.0），當地形損壞時，粉碎已經凍結的目標並乾淨地切割地形（解凍時恢復冰凍水）。冷卻： `iceSlashCooldownTicks` （20 秒/400 滴答聲）。
- **Frost Aura （`Hold Right-click`):** 引導內部脈衝冰霜波 `iceAuraRadius` （16塊），交易 `iceAuraDamage` （2.0) 5 次/sec, 將敵人推回原處，並在 3 個脈衝後凍結目標（在空中也有效）。冷卻： `iceAuraCooldownTicks` 釋放時（6 秒/120 滴答聲）。
- **域外移動：** 預設情況下（`iceMovesWithoutDomain: true`), Frost Lance, Slash， 和 Frost Aura 也可以在沒有主動的情況下施放 Ice Domain。
- **冷卻：** `iceCooldownTicks` （120 秒/2400 滴答聲）之後 Ice Domain 結束。
