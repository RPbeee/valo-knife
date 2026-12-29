# valo-knife
valoのナイフをマインクラフト上で再現するプロジェクト
1.20 ~ 26.4 fabric

## 操作
- `0`: ナイフを出す / しまう
- `Y`: ナイフを眺める（インスペクト / RGX・VCT25 は無限スピン対応）
- `-`: ナイフを切り替える

## 収録ナイフ
1. Skymage (Suit of Aeris)
2. Prime//2.0 Karambit
3. RGX 11z Pro Karambit
4. VCT 2025 Karambit
5. Black.Market Butterfly Knife
6. Recon Balisong

## 新しいナイフ（カランビット等）の追加方法
1. モデルバイナリ（`NHA8` 形式、または既存互換 `NHA7` 形式）と任意でサウンドバイナリを `core/src/main/resources/naifuheart/` に配置します。
2. `StandardKnife.builder(...)`（カスタム演出が必要なら `KnifeSpec` 直接実装）で定義し、`KnifeRegistry.register(...)` に登録します。

```java
KnifeRegistry.register(StandardKnife.builder("reaver_karambit", "Reaver Karambit", "/naifuheart/reaver_karambit.bin")
        .soundResource("/naifuheart/reaver_karambit_sounds.bin")
        .attacks(2, 3)                  // 左クリック 2段コンボ
        .altAttacks(4)                  // 右クリック強攻撃
        .inspect(5)                     // インスペクトクリップ
        .inspectLoop(24, 84, false)     // 無限スピン区間 (startFrame, endFrame, holdToLoop)
        .trailSections(1)               // 任意: 軌跡を付けるセクション
        .build());
```

### `NHA8` モデルフォーマットの主な拡張点
- 可変のボーン数（最大256）、セクション数（最大64）、マテリアル数、クリップ数
- 武器パーツ間の親子ボーン階層 (`partParents`: `-1` で右/左手アタッチポイント直下、`>= 0` で武器内親ボーン)
- ブロック圧縮 (`BC1`/`BC5`/`BC7`) に加え、非圧縮テクスチャ (`DXGI 28 = RGBA8`, `49 = RG8`) およびスロット省略時の 1x1 デフォルトフォールバック対応
