---
title: 'Silent Gate  M4  QA （施法者姿勢、眼瞼、法力）- Fabric  1.21.1'
---

運行：構建/gate-m4-run6.log （最終），早期迭代 run2..run5。每次運行前世界都會從gate-qa-primary恢復；探針在 command+20 處停止（標記文件構建/fuga-qa/short）。床單：建構/fuga-qa/gate-sheets-m4/ （build-0-80.png = 每個刻度對幀 0..40，build-10/30/40/60/75/300.png, 命令-6.png）。

## 建造了什麼

- GatePose （客戶/, 不是客戶/silentgate/: Gate* 檔案在 client/ 中平置）：純粹的聯合時間軸（右/left 手臂、頭部）輕鬆自如（緩慢啟動，~3% 超調，穩定），世界空間中的魔杖姿勢（懸停在胸部前，圍繞前臂軸旋轉 25..46，小幅上旋，抓住臀部，釋放到施法者旁邊的浮標上，指向天空 WAIT，拋出命令，最後漂移回來）。 GatePoseMixin 應用關節（單獨的 mixin、Atomic/Fuga
- 魔杖是在世界通行證中繪製的 GodWandItemRenderer。renderFloating （自己的方法，新的提前返回隱藏了手中的魔杖，而門鑄則可見）。皮膚始終是預設模型。
- GateMana：8條絲帶x 24點，彈簧鏈+阻尼，穩定的向後風（業主回授：流在腳輪後面，而不是軌道），溫和的波動/curl, 軟體迴避加硬缸（r .45，h 1.9），每條絲帶閃爍 5 次。添加絲綢和四點閃光瓷磚 GateAtlas。四邊形：368絲+ <=40 glints = <=408 (test caps 1500). Colour 7FE8FF -> 5CFFC8 -> 尾白色。
- GateEyelids：杏仁蓋（拱形頂部/inverted 底部），24 px 羽毛，眨眼 12（30% 接近），暈影消失 30。
- 攝影機：20..45鏡頭移至右前3/4 （看到旋轉和向後流）；握住/WAIT 框架現在很低，靠近施法者後面（舊框架從未顯示過施法者）。

## 數字（1280x720，門 QA 平坦的世界，短期）

FPS BUILD 平均 55.3 分鐘 40； WAIT 平均 59.5 分鐘 59； BARRAGE （僅限前 10 格）平均值 59.3 分鐘 59。每個刻度發出四邊形（整個場景，包括法力，透過 0）： BUILD 平均 1398 最大 2454； WAIT BARRAGE 平均 2709 最大 3362（預算 20000）。伺服器 MSPT 峰值 26 毫秒。

## 誠實的視覺筆記

- 蓋子：在第一幀中可見杏仁開口，但捕捉節奏僅在開口內獲得約 2 幀；經數值驗證 GateManaTest。eyelidsOpenWithABlink。
- 左食指：手臂無法彎曲，因此拳頭覆蓋下臉（“噓”，未建模手指）。
- WAIT：右臂向上，向外傾斜 37 度（滾動 0.64），這樣它就不會隱藏在頭部後面；不完全垂直。
- 前置鏡頭的色帶被縮短；他們在 build-30 中讀得最好/40/60 以及 20..45 次射擊。在旋轉過程中，它們會鞭打一次，然後落入向後的水流中。
- 第 0 格為黑色（閉眼）；第一人稱魔杖位於鏡頭前方 1 個街區。
- 當施法結束時，漂浮的魔杖會彈出到手中的原始魔杖上。

## 適配器/其他目標（未構建，僅 Fabric 1.21.1 檢查； verifySharedSources 通過）

需要每個目標適配器的新通用檔案：mixin/GatePoseMixin.java （setupAnim 簽名於 1.21.11/26.x; 註冊於 fabric, fabric-1.20.1, forge-1.20.1, neoforge mixin json，不在 ports/*)、客戶端/GateEyelids.java （GuiGraphics API 在 26.3 GuiGraphicsExtractor), SilentGateRenderer.魔杖+ GodWandItemRenderer。renderFloating （MultiBufferSource/ModelPart renderWand 簽名於 1.21.11+/26.x 在哪裡 GodWandItemRenderer 被替換為 GodWandItemModel 適配器）， GateMana.tick 使用 Entity.position()/yBodyRot, GatePose 用途 ModelPart （全部相同）。現有適配器保持不變（編輯被插入到其“之前”字串之外）。
