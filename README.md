# 超速警報 (SpeedAlert)

Android App：以 GPS 取得車速，查詢 OpenStreetMap（Overpass API）當前道路 `maxspeed`，超速時以提示音＋語音警報。

- 用 Android Studio 開啟此資料夾即可建置（minSdk 26）。
- 無 `maxspeed` 標註時，依道路類型估計（UI 會標示「估計」）。
- 可設定容許超速值。
- 限制：OSM 限速資料不完整；僅供輔助，請以實際路牌為準。
