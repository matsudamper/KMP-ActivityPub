# Paparazzi

## 共通ルール

### UI 変更時
- `@Preview` を追加/更新しスナップショットを撮影する
- 撮影結果はセッションのチャットに貼る
- 画像なしで UI 作業完了にしない

### 画像の提示と PR レビュー
Paparazzi の画像やスクリーンショットの提示は、作業を行ったセッションのチャットで実施する。実施状況はそのセッション内で確認し、PR レビューでは差分から確認できるコード・設定・成果物を対象とする。PR 上に画像や実施報告がないことを、提示漏れの根拠にしない。

## リポジトリ固有ルール

### 画像の扱い
- スナップショット画像はコミットしない

### 実行
- `./gradlew test` では Paparazzi は自動除外
- Paparazzi は `:frontend:app-android` で個別実行する

```bash
./gradlew :frontend:app-android:verifyPaparazziDebug
./gradlew :frontend:app-android:recordPaparazziDebug -Dpaparazzi.filter="PreviewName"
```
