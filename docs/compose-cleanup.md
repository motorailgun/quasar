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

A2〜A6、D1、C2、D3、C3 (C3 は挙動が変わるので要相談)、E2 (後回し)。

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

## A. 毎フレーム変わる値をコンポジションで読んでいる

読む場所をレイアウト / 描画の段階 (`Modifier.layout { }`・`offset { }`・`graphicsLayer { }`・`drawBehind { }`、または
`() -> Dp` で渡す) に移す。効果が大きい順。

### A2. 詳細のパネルの `coveredWidth` (タブレット表示) — 確認済み

* 場所: `ui/navigation/DetailPanel.kt:75`・`:239` (`snapshotFlow { ... }.collect { state.coveredWidth = it }`) →
  `ui/navigation/QuasarNavHost.kt:192` (`LocalFloatingPanelInset provides panel.coveredWidth`) →
  `ui/composer/QuickComposerHost.kt:162`・`:188` (`.padding(end = LocalFloatingPanelInset.current)`)。
* 問題: パネルの出入り (約 450ms)・パネルの予測型「戻る」の間、毎フレーム `QuasarNavHost` の本体と `QuickComposerHost` が
  再コンポーズされる。タブレット表示 (2 カラム) のときだけ。
* 直し方: CompositionLocal で値ではなく `DetailPanelState` (か `() -> Dp`) を渡し、使う側は
  `Modifier.layout { }` の中で読んで余白を取る。読み手は `QuickComposerHost` の 2 か所だけ (`DetailPanel.kt:257` は 0 を
  与えているだけ)。
* 確認: 2 カラムの幅が要る (エミュレーターのタブレットの AVD か `wm size` で幅 840dp 以上)。

### A3. タイムラインのヘッダのタブの幅 — 確認済み

* 場所: `ui/timeline/TimelineHeader.kt:174` (`val position = pagerState.currentPage + pagerState.currentPageOffsetFraction`)、
  その下の各タブの `Modifier.weight(weight)`。
* 問題: カラムのスワイプ中、毎フレーム `ColumnTabs` と 4 つの `ToggleButton` (+ `columnTabShapes`・`colors`) が再コンポーズされる。
  幅が指に追従するのは仕様 (AGENTS.md「Timeline」) なので、追従は残す。
* 直し方: ボタンを囲む小さな `Layout` (か `Modifier.layout`) で、測る段階でページ位置を読んで幅を配る。計算は今の
  `weight` の式をそのまま使う (2 カラムのときのまとまりの扱い = `ColumnWindow.kt` も)。
* 注意: 選択中のタブだけラベルを出す切り替え (どのタブがラベルを持つか) はコンポジションに残ってよい (離散的にしか変わらない)。

### A4. 投稿画面のキャレットの矩形 — 1 文字打つたびに `Composer` 全体が再コンポーズ (確認済み)

* 場所: `ui/component/composer/Composer.kt:116` (`mentionAnchorRect`)・`:170` (`mentionAnchorRect.let { caret -> Box(Modifier.offset { ... }.size(...)) }`)。
* 問題: `offset` はラムダで読んでいるが、`size(... caret.height.toDp())` と `let` がコンポジションで読むので、カーソルが
  動くたびに (`Column`・`Row`・`Box` はインラインなので) `Composer` 関数全体が無効になる。`@` を打っていない間はカーソルの
  位置がアンカーなので、1 文字ごとに変わる。文字数 (`characterCount`) は `leading` のラムダの中で読んでいるので問題ない。
* 直し方: 1px のアンカーの大きさと位置を 1 つの `Modifier.layout { }` の中で決め、状態はそこでだけ読む。
* 確認: メンションのメニューの位置が変わらないこと (ギャラリー `quick-post-bar` でフル画面を開き `@al`。AGENTS.md
  「メンションの補完」の位置決めの説明を先に読む)。

### A5. メンションのメニュー — 候補が無くても位置と IME を追っている (確認済み)

* 場所: `ui/component/composer/MentionSuggestions.kt:119` (`Spacer(Modifier.onGloballyPositioned { anchor = ... })`)・
  `:123` (`WindowInsets.ime.getBottom(density)`)。
* 問題: `QuickPostBar` と `Composer` に常に置かれているので、バーが動く・キーボードが出入りするたびに、候補が出ていなくても
  毎フレーム再コンポーズされる。
* 直し方: `Spacer` とインセットの読み取りを候補を出している間 (`suggestions != null` と閉じるアニメーションの間) だけにする。
  **`shown == null` で早めに抜ける形は効かない** (`rememberLastNonNull` なので、一度候補を出すとずっと非 null)。
  または向き・最大の高さの計算を `MenuAnchorPosition.Custom` のラムダ (レイアウトの段階で呼ばれる) の中に移す。

### A6. 引用の本文の高さ (`bodyHeight`) — 確認済み

* 場所: `ui/component/post/QuotedPost.kt:78`〜`:91`。
* 問題: `onSizeChanged` が最初のレイアウトの後に `bodyHeight` を書き、`val overflows = ... bodyHeight > maxPx` が
  コンポジションで読むので、引用付きのポストは一覧に入るたびにカードの中身 (`OutlinedCard` の content のラムダ) が
  1 回余分に再コンポーズされる。
* 直し方: 描画のラムダの中で読む。`bottomFadingEdge(strength = { if (maxPx != null && bodyHeight > maxPx) 1f else 0f })`
  (`strength` は描画の段階でしか読まれない)。`overflows` の変数を消す。

## C. remember / effect のキー

### C2. `QuasarTheme` が毎回 `ColorScheme` を作り直す (確認済み。効果は小さい)

* 場所: `ui/theme/Theme.kt:22`〜`:23`。
* 問題: `dynamicDarkColorScheme(context)` が再コンポーズのたびに新しい `ColorScheme` を返し (`equals` が無い)、
  `remember(colorScheme, darkTheme) { extendedColorsFor(...) }` は一度も当たらず、harmonize が毎回走る。新しいインスタンスは
  `LocalColorScheme` を通じて木全体も無効にする。
* ただし manifest に `configChanges` が無いので、`QuasarTheme` が再コンポーズされるのは Activity を作り直さない Configuration の
  変化 (大きさのしきい値をまたがないウィンドウの大きさの変更等) のときだけで、まれ。`QuasarAppContent` の設定・`LocalNow` は
  `QuasarTheme` の content のラムダの中で読んでいるので、これを再コンポーズさせない。
* 直し方: `remember(context, darkTheme, LocalConfiguration.current) { ... }` で `colorScheme` ごと覚える。
* 注意: 壁紙の色 (dynamic color) が変わったら追従すること。壁紙の変更は Configuration の変化 (uiMode / assets の再読み込み) で
  Activity が作り直されるはずだが、キーが足りずに古い色が残らないか実機 / エミュレーターで確かめる。

### C3. 絵文字ピッカーの検索 — 語が変わっても先頭に戻らない (確認済み。直すかは要相談)

* 場所: `ui/component/composer/EmojiPicker.kt:76` (`LaunchedEffect(results == null) { gridState.scrollToItem(0) }`)。
* 問題: キーが「検索中かどうか」だけ。項目にキー (`search:` + shortcode) があるので、`cat` → `ca` と消すと、より良い (短い)
  候補が今の先頭の上に入って画面の外になる。
* 直し方: 補完の帯 (`ui/component/composer/EmojiSuggestions.kt:93`、`LaunchedEffect(shown.query.query)`) と同じく、
  trim した検索語をキーにする。
* これは挙動の変化 (検索語を変えるたびに先頭へ戻る)。

## D. 状態の持ち方

### D1. クイック投稿バーのフォーカスを二重に持っている (確認済み)

* 場所: `ui/composer/QuickPostBar.kt:150` (`var focused`)・`:164` (`LaunchedEffect(barState, focused) { barState.focused = focused }`)・`:165`。
* 問題: `barState.focused` は既に snapshot の状態で、`ComposerEntryState` (`ComposerEntry.kt:94`〜`:95`) が見ているのもそちら。
  写しは 1 フレーム遅れ、effect が 2 つ要る。
* 直し方: `onFocusChanged` で `barState.focused = it.isFocused` と直接書き、読むのも `barState.focused`。残すのは
  `onDispose` で `false` に戻す方だけ (`barState` は host が持つので、バーを出し直したときは `onFocusChanged` の最初の呼び出しが
  `false` を書く)。
* 注意: フォーカス周りは込み入っている (AGENTS.md「クイック投稿バー」のキーボードを閉じたときの扱い・
  `ButtonOpensBar` の「フォーカスが来るのを 1 秒まで待つ」)。1 フレームの遅れが無くなって順序が変わらないか、
  ギャラリー `quick-post-bar` を 3 つの `composer_entry` で確かめる。

### D3. `PostTranslationStore` の entry の捨て方 (確認済み)

* 場所: `ui/translation/PostTranslationStore.kt:112`〜`:114` (`entries` の `LinkedHashMap`)。
* 問題: 挿入順なので、1000 件を超えると表示中のポストの訳でも古い順に捨てられる (捨てられたポストは次の再コンポーズで
  entry が作り直され、訳し直しになる)。
* 直し方: `LinkedHashMap(16, 0.75f, true)` (アクセス順) にする。`entryFor` の `entries[...]` が毎回順を更新する。
* `entryFor` がコンポジションから map を書き換え・推定のコルーチンを起動している件は直さない (末尾の「手を付けない」)。
* 変えたら [translation-ondevice.md](translation-ondevice.md) とテストも見る。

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
