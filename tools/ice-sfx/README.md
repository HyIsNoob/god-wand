# Ice Domain SFX (bản nháp v1)

Dựng bằng `tools/ice-sfx/mix.py` từ `tools/ice-sfx/cues.json`. Video QA đi kèm là r165: 1 frame = 1 tick, 20 fps.

## Sửa trong Filmora
1. Kéo `ice-domain-r165.mp4` (video QA không tiếng) vào timeline ở 0:00.
2. Kéo toàn bộ file trong `stems/` vào, mỗi file một track, tất cả đặt ở **0:00**. Mỗi stem dài bằng cả video và có khoảng lặng phía trước, nên tiếng tự nằm đúng chỗ.
3. Kéo, cắt, chỉnh âm lượng, xóa hay thay clip tùy ý. Muốn thêm âm từ EditingPack thì cứ thêm, nhưng ghi lại tên file để mình thêm vào credit.
4. Xong thì export audio WAV gửi mình, hoặc chỉ cần nói kiểu "s07_click_boom nhỏ lại 3 dB, dời sau 0,2 s" để mình sửa `cues.json` rồi trộn lại.

Tên stem cho biết nó thuộc cảnh nào: `c` = cutscene, `d` = nền domain, `l` = lance, `a` = aura, `s` = slash, `x` = domain kết thúc.

## Mốc (tick → giây = tick / 20)
- **Cutscene:**
  - 0 cast
  - 46 bông tuyết
  - 92 cột băng
  - 132–202 hút trời
  - 202–216 im lặng
  - 216 hoa nở
  - 246 năng lượng chạy xuống
  - 260 sóng băng
  - 360 toàn cảnh
  - 516 quay về
  - 532 vào domain
- **Lance:** 562 bấm, 586 lao, 614 đâm.
- **Aura:** 637 giữ, 647 bung, 671 nhịp đập (cứ 24 tick một lần), 682 thả.
- **Slash:** 680 bấm, 700 chém, 726 tra kiếm vào bao.
- **Domain bị hủy:** 769.

## Nguồn
- Tất cả đều là CC0, đã kiểm giấy phép tại trang Freesound gốc vào 2026-12-09. CC0 không bắt ghi credit, nhưng vẫn ghi lại ở đây.
- Không dùng 3 file CC BY trong SFX-CC0: 846943, 849806, 849807.
- Không dùng file nào từ EditingPack.

| alias | tên | tác giả | giấy phép | link |
|---|---|---|---|---|
| blizzard_loop | blizzard looped.aif | m0ments | CC0 | https://freesound.org/s/679941/ |
| buildup | open-buildup | anational | CC0 | https://freesound.org/s/443955/ |
| crystal_ping | OWI_Crystal class ping.wav | matthewHoldenSound | CC0 | https://freesound.org/s/542561/ |
| darkbell | darkbell | davinci79 | CC0 | https://freesound.org/s/61031/ |
| deep_amb | ominous-and-deep-ambience | resaural | CC0 | https://freesound.org/s/467026/ |
| deep_stab | cinematic-boom-deep-synth-hit-stab | danjfilms | CC0 | https://freesound.org/s/845165/ |
| epic_whoosh | ESE - WHOOSH - EPIC - Sword Smith.wav | EpicSoundEffects | CC0 | https://freesound.org/s/475893/ |
| forcefield | forcefield-hum-2 | zeraora | CC0 | https://freesound.org/s/812392/ |
| glass1 | Glass Shatter 1 | lurpsis | CC0 | https://freesound.org/s/444134/ |
| glass_fall | Glass Shattering and Falling | 221Beimesche | CC0 | https://freesound.org/s/336425/ |
| glass_hit | glass-shattering-hit_01.ogg | C_Rogers | CC0 | https://freesound.org/s/203368/ |
| glass_slow | Slow Motion Glass Shatter | bevibeldesign | CC0 | https://freesound.org/s/349905/ |
| hurricane | wind-hurricane-typhoon-storm | vrymaa | CC0 | https://freesound.org/s/735350/ |
| ice1 | Ice 1 | JarredGibb | CC0 | https://freesound.org/s/263905/ |
| ice10 | Ice 10 | JarredGibb | CC0 | https://freesound.org/s/263910/ |
| ice5 | Ice 5 | JarredGibb | CC0 | https://freesound.org/s/263928/ |
| ice_break | Ice breaking | sim2710 | CC0 | https://freesound.org/s/377484/ |
| ice_sphere | water - ice - a sphere made of ice smashing on concrete.wav | Anthousai | CC0 | https://freesound.org/s/406220/ |
| ice_thin | ice cracks thin brittle.flac | kyles | CC0 | https://freesound.org/s/452261/ |
| iceball | Iceball | stevenmaertens | CC0 | https://freesound.org/s/683180/ |
| icicles | Icicles breaking.wav | GodofPH | CC0 | https://freesound.org/s/114253/ |
| icy_cast | Icy Magic Cast | DustyWind | CC0 | https://freesound.org/s/691005/ |
| implosion | implosion | kanakanna | CC0 | https://freesound.org/s/693655/ |
| juno_sub | juno-sub | breo2012 | CC0 | https://freesound.org/s/268608/ |
| knife_swoosh | FX - Swoosh - Knife (High Pitch) | bolkmar | CC0 | https://freesound.org/s/475136/ |
| lake_boing | Frozen boing in Alaska | angel4audio | CC0 | https://freesound.org/s/497048/ |
| magic_trail | magical-impact-with-trippy-trail-fx | cvltiv8r | CC0 | https://freesound.org/s/849412/ |
| metal_drone | seamlessly-looping-metallic-snare-drone | kkenny101 | CC0 | https://freesound.org/s/854350/ |
| riser098 | riser-hit-sfx-098 | audiopapkin | CC0 | https://freesound.org/s/754772/ |
| riser109 | riser-hit-sfx-109 | audiopapkin | CC0 | https://freesound.org/s/757922/ |
| rumbly | powerful-rumbly-hellish-impact | rohhsadotcom | CC0 | https://freesound.org/s/826216/ |
| scifi_boom | dsgnimpt_synthetic-impacts_boom-impact-sci-fi-synthetic-slow-evolving-recording-8_jw-audio_si | jw_audio | CC0 | https://freesound.org/s/829915/ |
| sheath | sheath_sword.wav | Qat | CC0 | https://freesound.org/s/107590/ |
| sub_drop | subterranean-deep-sub-bass-rumble-drop | brktkrgll | CC0 | https://freesound.org/s/856174/ |
| time_freeze | FX time freeze.wav | v0idation | CC0 | https://freesound.org/s/115141/ |
| trailer_boom | dsgnstngr_basic-trailer-boom-impact | harrisonlace | CC0 | https://freesound.org/s/816376/ |
| twinkle | Crystal Twinkle | LaurenPonder | CC0 | https://freesound.org/s/639429/ |
| unsheath | Sword Unsheath | lucabia | CC0 | https://freesound.org/s/276872/ |
| wham_shatter | Wham n Shatter | eben-frostey | CC0 | https://freesound.org/s/608685/ |
| whoosh_soft | basic-fire-whoosh-2 | lookimadeathing | CC0 | https://freesound.org/s/260555/ |
| wind_aura | wind-water-aura | qubodup | CC0 | https://freesound.org/s/197266/ |
| windstorm | Windstorm.wav | Bengalboss25 | CC0 | https://freesound.org/s/262243/ |
| xylo_chimes | Xylophone crystal chimes | lori.mortimer | CC0 | https://freesound.org/s/707618/ |