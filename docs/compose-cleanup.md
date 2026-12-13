# Compose の作法から外れている所の修正 (作業書)

2026-12-11 のコード監査で見つけた、Jetpack Compose の作法から外れている所の一覧と直し方。別のセッションで作業するための
記録。終わった項目は消し、全部終わったら要点を AGENTS.md に移してこのファイルは消す。

* 行番号はコミット `ff87809` (ブランチ `refactor/simplify-codebase`) 時点。ずれていたら中身で探す。
* パスは `app/src/main/java/es/aria_on_the_planet/quasar/` からの相対。
* 2026-12-12 に全項目の該当箇所を読んで確かめた (「確認済み」)。直し方が合わなかったもの (旧 A1・D3) は直し方を書き直し、
  直さない方がよいと分かったもの (旧 A7・B2・E3) は末尾の「手を付けない」に移した。どれも読んで確かめたもので、
  再コンポーズの回数・負荷は測っていない。
* 見た目・動きは変えない (変わるものは項目に書いてある)。直したら `./gradlew :app:testFullDebugUnitTest :app:compileLiteDebugKotlin`
  とギャラリーでの確認。負荷を比べるなら [performance-wip.md](performance-wip.md) の「測り方」(benchmark ビルド + composition tracing)。

## 進める順 (おすすめ)

残りは C3 (挙動が変わるので要相談) と E2 (後回し) だけ。

## 済み (この監査の後に直したもの)

* コンポジション中の `MutableState` の書き込み (「出ていく間、最後の非 null を持つ」): `rememberLastNonNull`
  (`ui/component/layout/LastNonNull.kt`) に一本化した。同じことをしたくなったらこれを使う。
* `UserIcon` の波紋が四角だった件: `UserIcon(onClick = ...)` を足した。アイコンを押せるようにするときは `modifier` に
  `clickable` を付けずこちらを使う。
* (旧 B1) `PostMenu` を閉じている間は軽くした: `ActionMenu` は開くまでシートの状態・効果を作らない、関係の読み込みの効果は
  開いている間だけ、「本文をコピー」の判定は `postHasText` (HTML を変換しない。`EmojiAnnotatedStringTest`) でコピーする文字は
  開いたときに求める、`OwnPostActions.busyStatusId` は snapshot の状態 (ギャラリーの `GalleryOwnPostActions` も)。
* (旧 A1) クイック投稿バーの高さ: `QuickComposerHost` の `content` の引数を高さを返す関数にし、一覧には
  `DeferredPaddingValues` (`ui/component/layout/`。LazyColumn が測る段階で読む) を渡す。覆いの `Spacer` も layout の段階で高さを決める。
* (旧 D2) ビューア・ピルの戻りのばねを `draggableState.drag(MutatePriority.Default) { ... }` の中で動かす (掴み直すと止まる)。
* (旧 C1) Photo Picker の contract を `remember` した。
* (旧 E1) ライセンスの一覧を LazyColumn にした (`SettingsLazyScaffold` + `settingsGroupItems`)。
* (旧 A2) 詳細のパネルの幅: `LocalFloatingPanelInset` を値ではなく読む関数 (`() -> Dp`) にし、`floatingPanelInsetPadding` が
  レイアウトの段階で読む。
* (旧 A3) タイムラインのヘッダのタブの幅: `ColumnTabs` を `Layout` にし、ページの位置は測る段階で読む。
* (旧 A4) 投稿画面の `@` のアンカー: 位置と大きさを 1 つの `Modifier.layout` の中で決める。
* (旧 A5) メンションのメニュー: 開く向きと高さを `derivedStateOf` にし、結果が変わったときだけ組み立て直す。
* (旧 A6) 引用の本文の高さ: フェードの強さを描くときに求める。
* (旧 C2) `QuasarTheme` の `ColorScheme` を `remember(context, darkTheme, LocalConfiguration.current)` で覚える。
* (旧 D1) クイック投稿バーのフォーカスは `QuickPostBarState.focused` だけに持つ。
* (旧 D3) `PostTranslationStore` の entry をアクセス順の LinkedHashMap にした。

## C. remember / effect のキー

### C3. 絵文字ピッカーの検索 — 語が変わっても先頭に戻らない (確認済み。直すかは要相談)

* 場所: `ui/component/composer/EmojiPicker.kt:76` (`LaunchedEffect(results == null) { gridState.scrollToItem(0) }`)。
* 問題: キーが「検索中かどうか」だけ。項目にキー (`search:` + shortcode) があるので、`cat` → `ca` と消すと、より良い (短い)
  候補が今の先頭の上に入って画面の外になる。
* 直し方: 補完の帯 (`ui/component/composer/EmojiSuggestions.kt:93`、`LaunchedEffect(shown.query.query)`) と同じく、
  trim した検索語をキーにする。
* これは挙動の変化 (検索語を変えるたびに先頭へ戻る)。

## E. 部品の選び方 (小さいもの)

### E2. `zoomable` が `transformable` の再実装

* 場所: `ui/mediaviewer/Zoomable.kt` (`awaitEachGesture` / `calculateZoom` / 手動の consume、`animationJob` の管理 `:48`〜`:76`)。
* 直し方: foundation の `Modifier.transformable(state, canPan = { zoom.isZoomed })`。ピンチは常に受け、1 本指のパンは
  拡大中だけ消費する (等倍ではページャと上下スワイプに届く)。ダブルタップは `TransformableState.animateZoomBy` にすれば
  ジェスチャと同じ排他に乗り、`animationJob` / `stopAnimation()` が要らなくなる。`ZoomTransform.applyGesture` と範囲の
  丸め (ユニットテストあり) は `rememberTransformableState` のコールバックとして残す。
* 注意: 置き換えの効果は行数と堅さで、今の動きに不具合は見つかっていない。ページャ・`DismissibleViewer` とのジェスチャの
  取り合いが変わらないことを実機で確かめる必要があり、**後回しでよい**。[media-viewer.md](media-viewer.md) を先に読む。

## 手を付けない (確かめた結果)

* `PostActionRow` (`ui/component/post/PostCard.kt`) の入れ子の `Row`: 外側の `Row` は倍率を掛ける前の密度で呼び出し側の
  modifier を受けている。内側に移すと dp の丸めが変わりうる。
* `PostActionButton` / `StickToTopEffect` の `SideEffect`、`ActionMenu` の `showing` の写し、IME を閉じたときの `delay`、
  `closeBarWhenIdle` の 1 秒待ち: AGENTS.md に理由のある意図した作り。
* プロフィールのヘッダの `onGloballyPositioned` (`ui/profile/ProfileHeader.kt:160`・`:192`、旧 A7): スクロールの間毎フレーム
  `headerBounds` / `avatarBounds` を書くが、読むのはタップのラムダの中だけなので再コンポーズは起きない。残るのは State の
  書き込みだけで効果が小さい (`MediaAttachments` と同じ `onPlaced` + State でない入れ物にするなら、ついでの時に)。
* `CollapsibleContent` のアニメーションをあふれる本文だけにする (`ui/component/layout/CollapsibleContent.kt:66`〜`:77`、旧 B2):
  あふれない本文でも、訳を出す・原文に戻す (`PostBody` が `CollapsiblePostText` の本文を差し替える) と高さが変わり、今は
  `animateContentSize` でなめらかに伸び縮みしている。あふれる側だけにすると短いポストで高さが跳ぶようになる。減るのは
  項目ごとのコルーチン 1 本 (`animateFloatAsState`) と軽い layout のノードだけ。
* `PostTranslationStore.entryFor` がコンポジションから書き込み・起動している件 (`:193`・`:212`、呼び出しは
  `ui/component/post/PostTranslation.kt:45`): 監査の直し方 `remember(store, store.version, post.statusId, post.text, post.contentWarning)`
  は動かなくなる。`entryFor` は言語の推定の結果 (`detectedLanguages`) とモデルの準備 (`modelState`。変わっても `version` は
  増えない) を読んでいて、キーに無いので `remember` が取り直さず、言語の無いポスト・モデルを入れた直後のポストに訳が出なく
  なる。今の作りは推定の重複を `detecting` で防いでいて実害が無いので、そのまま。
* `AudioArtwork` の `BoxWithConstraints` (`ui/component/player/MediaPlayer.kt:113`、旧 E3): 音声の添付でしか使わず効果が無い。
  監査の直し方 `sizeIn(max 240).fillMaxSize(0.5f).aspectRatio(1f)` は「最大 240 の半分」(= 120dp) になり、今の
  「短辺の半分、最大 240dp」と大きさが変わる (逆順にしても `fillMaxSize` の固定の制約に `sizeIn` が負けて効かない)。
