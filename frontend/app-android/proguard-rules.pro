# protobuf-javalite はフィールド名をリフレクションで参照するため、難読化・削除させない
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}

# ML Kit はマニフェストに書いた ComponentRegistrar をリフレクションで生成する。
# ライブラリ同梱のルールはクラスしか残さず、R8 のフルモードでは引数なしのコンストラクタが消えて翻訳を始めるときに落ちる
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    <init>();
}
