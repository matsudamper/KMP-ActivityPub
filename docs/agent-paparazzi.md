# Paparazzi

## 共通ルール

### UI 変更時
以下の手順は、UI を変更する作業セッション内でのみ適用する。

- `@Preview` を追加/更新しスナップショットを撮影する
- 撮影結果はセッションのチャットに貼る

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
