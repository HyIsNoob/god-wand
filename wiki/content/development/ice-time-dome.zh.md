---
title: 'Ice Domain：時間穹頂（交接筆記）'
---

所有者請求（2026-12-09）：過場動畫結束後，一個形狀像倒置碗的圓頂關閉在域上。在它之下，除了
玩家在減慢的時間裡奔跑。 A 配置滑桿設定速度：0 是完全停止，1 是正常速度。

## 它是如何工作的

- `skill/IceTimeDome` 持有共同規則：
  S8 圓頂建造”， `CURTAIN_START`..`CURTAIN_END`
  舉行於 `startedAt + CURTAIN_END`。傳球（第 9 次射門）從其上滑過，沒有切入。
  - 減慢時間（0 < 速度 < 1）以桑德維斯坦方式運作：一切仍然滴答作響。 `IceTimeMoveMixin` 體重計 `Entity.move` 和重力，以及
    `IceTimeProjectileMixin` 在進入時縮放射彈的速度並在離開時返回。 `IceTimeArrowMixin` 恢復速度
    擊中時，造成傷害。只有句號會跳過刻度。
  - 垂死的生物是豁免的，所以它們會死而不是掛在那裡。
  - 該區域是鑄造地點高度上方的碗加上從其邊緣垂直向下的柱子，並在此處繪製裙牆。
  - `due(closed, now, s)` 表示所持有的物體是否在給定的刻度上移動。 `partial(...)` 表示沿著最後一個刻度繪製了多遠。
  - 伺服器和每個客戶端計算相同的遊戲刻度，因此它們無需發送資料包即可達成一致。
- 滑桿是 `GodWandConfig.SERVER.iceTimeScale`，預設 0。它在伺服器選項卡中為 `gui.godwand.config.ice_time_scale`。
- **伺服器:** `IceTimeServerMixin` （`ServerLevel.tickNonPassenger` HEAD) 取消勾選時 `IceDomainManager.timeHeld(entity)` 是真的。
- **客戶：**
  - `IceTimeClientMixin` （`ClientLevel.tickNonPassenger`) 跳過相同的刻度。
  - `IceTimeRenderMixin` （`LevelRenderer.renderEntity`) 交換減慢的部分滴答聲，因此慢動作保持平滑。
  - `IceTimeParticleMixin` 和 `IceParticleAccessor` 將顆粒固定到位。
- **豁免：**玩家，以及攜帶玩家的任何實體。
- **舊的接近凍結：** `tickDomainAura` （緩慢效果和施法者附近的凍結）現在僅在比例為 1 時運行。
- **視覺的：** `IceDomainDraw.emitDome` 繪製一個從皇冠向下的多面半球（`curtainDrop`），具有明亮的下降沿，
  閃閃發光的臉孔，光線沿著接縫和閃爍的角落。它在解凍的前半段逐漸消失。

## 尚未完成/下一步

- 穹頂內的**雨**仍在下。普通天氣是根據關卡的刻度數每列繪製的，因此它需要天氣渲染
  mixin，或者我們自己用香草雨繪製的冰凍條紋，這些香草雨被擋在圓頂之外。
- **暴徒 AI** 在減慢的時間內全速奔跑（攻擊、轉身）。桑德維斯坦的 MobEntityMixin 和 LookControlMixin 放慢那些。
- **塊實體**（熔爐、料斗）、流體和隨機蜱蟲不被保留。
- **連接埠：** mixin 僅在 1.21.1 Fabric 和 NeoForge json。在 1.21.11 26.x 中，渲染器移至 render
  州和 `ParticleEngine` 已更改，因此每個連接埠在將 mixin 添加到其 json 之前都需要自己的鉤子。
- **過場動畫：** 圓頂還沒有自己的攝影機鏡頭。它在過場動畫結束後立即出現在玩家自己的視野中。

## QA

`tools/ice-qa/IceDomainProbe` 在域刻度 60 處的圓頂下方丟出一顆鑽石和一支箭頭。它記錄
`ICE_QA TIME d=60/120 ... item=... arrow=...`。對於比例 0，兩個位置在 d=60 和 d=120 時必須相同。
