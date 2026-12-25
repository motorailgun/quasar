# Quasar — AGENTS.md

Jetpack Compose + Material 3 Expressive で作る Mastodon クライアント。
API リファレンス: https://docs.joinmastodon.org/api/ , https://docs.joinmastodon.org/methods/

## 技術スタック

| 用途 | ライブラリ |
| --- | --- |
| UI | Jetpack Compose, `androidx.compose.material3` 1.5.x (Expressive API: `MaterialExpressiveTheme`, `LoadingIndicator` 等) |
| アイコン | Material Symbols (Rounded・weight 300) を `scripts/icons/generate.py` で ImageVector にしたもの (`ui/component/icon/Symbols.kt`)。material-icons-extended は使わない |
| ぼかし | Haze (`dev.chrisbanes.haze:haze-blur`。クイック投稿バー・タイムラインのヘッダ・︙のメニューのシート) |
| 状態管理 | `androidx.lifecycle` ViewModel + `StateFlow` |
| 設定 | Preferences DataStore (`androidx.datastore:datastore-preferences`) |
| キャッシュ | Room 2.8 (KSP。API の結果の JSON を持つ。`data/cache/`) |
| 裏での定期実行 | WorkManager (`androidx.work:work-runtime-ktx`。通知の確認だけ。`ui/pullnotification/`) |
| 画面遷移 | Navigation 3 (`androidx.navigation3` + `lifecycle-viewmodel-navigation3`)。Activity は MainActivity 1 つ (他アプリからの共有の受け口 `ShareActivity` だけ別) |
| 通信 | OkHttp + kotlinx.serialization (薄い自前 API クライアント) |
| 画像 | Coil 3 (`coil-compose`, `coil-network-okhttp`, `coil-gif`)。APNG は LINE の apng-drawable (`com.linecorp:apng`) |
| 色 | Material Components (`com.google.android.material`) の `MaterialColors` (Custom colors の harmonize のみに使用) |
| 差分 | java-diff-utils (`io.github.java-diff-utils`。編集履歴の版どうしの差分のアルゴリズムだけ。`domain/model/VersionDiff.kt`) |
| ビルド | AGP 9 (built-in Kotlin), Kotlin 2.4 (compose / serialization プラグイン), version catalog `gradle/libs.versions.toml` |
| SDK | compileSdk 37.2 (`release(37) { minorApiLevel = 2 }`。Compose / Coil の最新版が要求)、targetSdk 37 (下記「targetSdk 37 (Android 17)」)、minSdk 33 |
| オンデバイス翻訳 (実験的機能) | llama.cpp (git submodule `third_party/llama.cpp`、タグ v1.0.0 = b12359) を `:llama` モジュール (NDK 29 + CMake + 薄い JNI) で。モデルは PLaMo 3 Translate 0.8B の GGUF (Q4_0)。フレーバー `full` だけ (下記「オンデバイス翻訳」) |

DI フレームワークは現時点では使わず、`AppContainer` (手動 DI) で依存を組み立てる。ログイン中のアカウント 1 つ分の依存は
`AccountContext` / `AccountUiContext` にまとめる (下記「アカウントの依存」)。

## パッケージ構成

```
es.aria_on_the_planet.quasar
├── QuasarApplication.kt / MainActivity.kt   MainActivity が主の Activity (中身は QuasarNavHost)。共有の受け口は ui/share/ShareActivity
├── di/AppContainer.kt              手動 DI (アプリ全体のもの + アカウントごとの AccountUiContext を作る。AccountManager を持つ)
├── data/streaming/                 Streaming API (StreamingClient / StreamEvent)
├── data/network/                   サーバが端末と同じサブネットか (LocalNetwork。Android 17 の ACCESS_LOCAL_NETWORK 用)・今のネットワークの従量制 / データセーバー (NetworkCost)
├── data/media/                     アップロード元 (UploadSource / ContentUriUploadSource) と進み具合付きの RequestBody、
│                                   メディアの保存 (MediaDownloader / SystemMediaDownloader = DownloadManager)、
│                                   種類の分からない添付の判定 (UnknownMediaResolver / MediaSniffing)
├── data/
│   ├── cache/                      API の結果のキャッシュ (Room: CacheDatabase / CacheDao / EntityCache。版で比べて書く CAS)
│   ├── remote/
│   │   ├── MastodonApi.kt          REST 呼び出し (OkHttp)
│   │   └── dto/                    API の JSON そのままの形 (Account, Status, CustomEmoji)
│   ├── mapper/                     DTO → domain 変換
│   ├── account/                    AccountContext (アカウント 1 つ分のセッション・キャッシュ・設定・Repository・StreamingClient) /
│                                   AccountStore (アカウントの一覧 + 使っているアカウント。StoredAccount / AccountKey)
│   ├── session/                    Session (サーバ URL / アクセストークン) + SecureStorage (Keystore で暗号化。KeyValueStore)
│   ├── auth/                       OAuth (OAuth.kt = 純粋関数・定数 / OAuthLogin = ログインの段取り・ログアウト)
│   ├── settings/                   設定の保存 (SettingsStore = DataStore。端末共通 / アカウントごと / SettingsPreferences = 項目とキーの対応)
│   ├── licenses/                   設定の「ライセンス」(LicenseRepository。依存の一覧 = AboutLibraries のプラグインが作る raw の JSON を
│   │                               parseLibraryDefinitions で読む + BundledComponent = POM の無いもの。本文は assets/licenses/。
│   │                               llama.cpp・libc++・PLaMo はフレーバー full の FlavorLicenses)
│   ├── notification/               通知の読んだ位置 (NotificationReadStore = 手元で読んだ位置・サーバの位置・Android の通知に出した位置。
│   │                               アカウントごとの SharedPreferences / NotificationMarkers = `/api/v1/markers` と新しい通知の取得。DB を開かない)
│   ├── translation/                オンデバイス翻訳 (PlamoPrompt = PLaMo 3 Translate の PFML3 の組み立て・言語コード /
│   │                               TranslatableHtml = 本文の HTML と訳させる形の変換・訳文の検査 / PostTranslator =
│   │                               ポストを訳す + translationOfferFor / TranslationModelFiles = モデルのダウンロード・削除 /
│   │                               TranslationEngine。実装はフレーバーごと: src/full = llama.cpp、src/lite = 無し)
│   └── repository/                 TimelineRepository, AccountRepository, StatusRepository, InstanceRepository, EmojiRepository,
│                                   MediaRepository, SearchRepository
├── domain/model/                   UI が扱うモデル (User, Profile, Relationship, Page, Post, PostAction, Timeline, CustomEmoji, PreviewCard, MediaAttachment, Poll, Quote,
│                                   PostDraft, PostLanguage, ComposeLimits, PostLength, MediaSave, Reply, Mention, Hashtag,
│                                   PostVersion = 編集履歴の版,
│                                   ProfileEdit = ProfileSource / ProfileLimits)
└── ui/
    ├── theme/                      MaterialExpressiveTheme
    ├── component/
    │   ├── icon/Symbols.kt         アイコン (Material Symbols Rounded・weight 300 の生成物。Outlined = FILL 0 / Filled = FILL 1)
    │   ├── text/EmojiText.kt       カスタム絵文字対応テキスト (Text のラッパー)
    │   ├── post/PostCard.kt        ポスト 1 件 (+ PostActionRow)
    │   ├── post/PostBody.kt        ポストの中身 (CW / 本文 / 投票 / メディア / カード / 引用。PostCard・PostDetail 共通) + PostMedia / PostExcerpt
    │   ├── post/PostMenu.kt        ポストの︙のメニュー + PostMenuPreview.kt (メニューの上に出す対象のポスト)
    │   ├── post/PostHistoryMenu.kt 編集履歴の版の一覧のシート (ポスト詳細の「Edited」から)
    │   ├── post/PostCallbacks.kt   ポストへの操作の口 (タップ・投票・アクション・返信・ハッシュタグ) をまとめたもの
    │   ├── post/PostActionHandler.kt アクション行のハンドラ (操作の決定 + 確認の差し込み口)
    │   ├── post/PostList.kt        ポストの集合 (LazyColumn)
    │   ├── post/PostFeedList.kt    PostFeedState の PostList + 空・読み込み中・失敗の表示 (PTR は含まない。DetailScaffold 等が持つ)
    │   ├── post/PostDetail.kt      詳細画面の主役ポスト (大きめ本文 + 詳細日時)
    │   ├── post/PostTime.kt        詳細日時のフォーマット
    │   ├── post/QuotedPost.kt      引用ポストの縮小表示 / 表示不可時のプレースホルダ
    │   ├── post/ThreadLines.kt     スレッドの縦線 (ポスト画面・返信画面の返信先)
    │   ├── poll/PollView.kt        投票 (選択肢 / 結果) + PollMath.kt (割合・残り時間)
    │   ├── scaffold/DetailScaffold.kt 詳細画面共通の骨組み (戻る付きトップバー + スクロールでタイトル切替 + PTR)
    │   ├── card/LinkPreviewCard.kt リンクプレビュー
    │   ├── media/MediaAttachments.kt 添付メディアの並び + 1 件 (MediaAttachmentItem、インライン再生) + MediaClick
    │   ├── user/UserIcon.kt        ユーザーのアイコン (形は avatarShape) / UserName.kt 表示名 + 印
    │   ├── user/UserList.kt        ユーザーの集合 (LazyColumn) + UserListItem (フォロー / フォロワー一覧)
    │   ├── user/UserFeedList.kt    FeedState<User> の UserList + PTR + 空・読み込み中・失敗の表示 (タブ 1 つ分)
    │   ├── tabs/ConnectedTabRow.kt 画面内のタブ (Expressive の連結 ToggleButton。ExtraSmall 32dp・角丸 10dp で控えめに。
    │                               各タブは `ConnectedTab(label, icon, selectedIcon)`。幅は `layoutTabs`: 等幅で収まれば
    │                               ラベル、収まらなければ選択中だけラベル + 他はアイコン、それでもはみ出せば横スクロール + 端のフェード)
    │   ├── dialog/ConfirmDialog.kt 確認ダイアログ (投稿の破棄・フォロー / 解除) / ChoiceDialog.kt ラジオボタンで 1 つ選ぶダイアログ
│   │                           (中身は LazyColumn。設定の `SettingsChoiceItem`・投稿の言語)
    │   ├── dialog/ActionConfirmation.kt 設定に従う操作前の確認 (ActionConfirmationHost / LocalActionConfirmer)
    │   ├── settings/               AOSP 風の設定の部品 (SettingsScaffold / SettingsGroup / Switch・Choice・Slider 等の項目)
    │   ├── blur/SurfaceBlur.kt     浮かぶ UI の背景のぼかし (rememberSurfaceBlurStyle。半径・濃さは DisplaySettings)
    │   │                           + BackdropBlur.kt (画面全体を元にしたぼかし。︙のメニューのシート用)
    │   ├── player/                 再生部品 (PlaybackController / MediaPlayer / InlineControls / FullControls / LocalInlinePlayback)
    │   ├── image/                  RemoteImage / LocalImage (画像表示の唯一の入口) + ImageKind / BlurHash デコーダ + プレースホルダ Painter
    │   │   └── loader/             Coil の ImageLoader とデコーダ (AnimationGate / APNG のデコーダ・再生・時刻計算・ヘッダの判定)
    │   ├── link/NewTaskUriHandler.kt 外部リンクを開く (NEW_TASK 付き。LocalUriHandler として提供)
    │   ├── permission/LocalNetworkPermission.kt ローカルネットワークの権限を求める (ログインの始め) / Android の設定のアプリのページを開く
    │   ├── menu/ActionMenu.kt      ︙のメニュー (画面下からのシート。項目の上に header を置ける) + MenuItemText (項目の文字、Regular)
    │   ├── account/AccountActions.kt アカウントへの操作 (ブロック・ミュート・ブーストの非表示) の口 (LocalAccountActions) とメニューの項目
    │   ├── list/LoadMoreEffect.kt  末尾付近で追加読み込みを呼ぶ (PostList / NotificationList 共通)
    │   ├── list/ListStatus.kt      一覧が空のときの読み込み中 / 失敗 / 空の表示 (一覧の header に置く) + LoadErrorMessage.kt (失敗の文言 + 401 / 403 なら「ログインし直す」)
    │   ├── time/Now.kt             表示用の現在時刻 (LocalNow、一定間隔で進む)
    │   ├── composer/               投稿欄の部品 (ComposerState / Composer / ComposerTextField / VisibilityButton / LanguageButton / ComposerToolbar /
    │   │                           AttachmentStrip / PollEditor / ComposerAccountIcon / EmojiSuggestions・MentionSuggestions + Autocomplete / EmojiPicker /
    │   │                           ReplyTarget = 返信先の表示: ReplyTargetPreview / ReplyContext / ReplyingToLabel)
    │   ├── layout/                 折りたたみ (CollapsibleContent / rememberExpandedState / ShowMoreToggle / ChevronToggle) /
    │   │                           CollapsingHeaderLayout (スクロールで畳まれるヘッダ + 残るタブ + 本体) /
    │   │                           rememberLastNonNull (閉じるアニメーションの間も最後の中身を出しておく)
    │   └── modifier/               汎用 Modifier (FadingEdges: 左右 / 下端)
    ├── feed/                       PagedFeed<T> (max_id ページングの状態管理) / PostFeed / PollVoting / PostActions /
    │                               PostInteractions (ViewModel の投票・アクションの口) / PostFeedViewModel + PostFeedScreen
    │                               (ポスト一覧 1 つの画面: ハッシュタグ・お気に入り等) / UserFeed (userFeed・TabbedFeedViewModel) /
    │                               UserTabsScaffold (タブごとのユーザーの一覧の画面: フォロー一覧・リアクションしたユーザー)
    ├── notification/               通知一覧 (NotificationList / NotificationItem)
    ├── login/                      ログイン画面 (サーバを入力 → ブラウザで OAuth)
    ├── account/                    アカウントの UI 側の依存 (AccountUiContext = 下書き・編集・メニューの操作 + AccountContext /
    │                               SessionAccountActions) / AccountManager (アカウントごとの AccountUiContext と
    │                               使っているアカウント) / AccountScope (切り替えで画面を作り直す + アカウントごとの ViewModelStore)
    ├── navigation/                 画面遷移 (Route = 画面のキー / Navigator + LocalNavigator = 遷移の口 / QuasarNavHost = NavDisplay と
    │                               各画面の配線 / OverlaySceneStrategy = 重ねて出す画面 / Transitions = 横スライド / PredictiveBackDamping = 予測型「戻る」の動きを抑える)
    ├── settings/                   設定画面 (SettingsScreen = 各ページ) + LocalDisplaySettings
    ├── timeline/                   タイムライン画面 + ViewModel + ヘッダ (TimelineHeader) / 下のナビゲーションバー (TimelineNavigationBar) +
    │                               ドロワー (TimelineDrawer / DrawerAccounts = アカウントの切り替え)
    ├── profile/                    プロフィール (Screen / Header / ActionButton / ViewModel) + 編集 (ProfileEditScreen / ProfileEditor / ProfileEditFields)
    ├── follows/                    フォロー / フォロワー一覧 (Screen / ViewModel)
    ├── mediaviewer/                メディアビューア (Entry / Screen / ViewModel / Args / ページ / DismissibleViewer)
    ├── hashtag/                    ハッシュタグのタイムライン (Screen / ViewModel)
    ├── search/                     検索 (SearchScreen / ViewModel。アカウント / 投稿 / ハッシュタグのタブ)
    ├── personal/                   ドロワーから開く自分の一覧: お気に入り / ブックマーク / 非公開の返信 (PersonalPostsScreen / ViewModel)、
    │                               フォローリクエスト (FollowRequestsScreen / ViewModel)
    ├── post/                       ポスト詳細 (Screen / ViewModel / ReplyList) / 編集履歴の版 (PostHistoryScreen / ViewModel)
    ├── composer/                   投稿 (ComposerSession / DraftStore / ComposerScreen / QuickPostBar /
    │                               QuickComposerHost / ComposerEntry = バー / 投稿ボタンの状態 / AttachmentUploads / MediaPickerHost)
    ├── pullnotification/           通知の確認 → Android の通知 (PullNotifications = 判断の純粋関数 / PullNotificationChecker = 確認 1 回分 /
    │                               PullNotificationWorker = WorkManager / PullNotificationScheduler = 設定に合わせて予定・チャンネルを整える /
    │                               PullNotificationPoster = 通知の組み立て・チャンネル / NotificationReadTracker = 通知のカラムで読んだ位置 /
    │                               PullNotificationIntents = タップで開くもの)
    ├── translation/                ポストの訳の状態 (PostTranslationStore。アプリ全体で 1 つ、LocalPostTranslations) / 言語の表示名
    ├── reactions/                  通知のユーザー単位のまとめの中身 (AccountReactionsScreen / ViewModel) /
    │                               ポストをブースト・お気に入りにしたユーザーの一覧 (PostReactionsScreen / ViewModel)
    ├── share/                      他アプリからの共有 (ShareActivity / ShareViewModel / SharedContent = intent の解釈)
    ├── openlink/                   共有された URL を開く (OpenLink = intent・文字列の解釈 / OpenLinkScreen / ViewModel)
    └── shortcut/                   ホームの画面のショートカット (AccountShortcuts = アカウントごとにそのホームを開く動的ショートカット /
                                    ShortcutIcons = アイコンを Compose の外で描く)
```

レイヤ依存は `ui → domain ← data` の一方向。UI は DTO を直接触らない。

debug / benchmark ビルドだけに入るもの (`app/src/debug/`、release には入らない):

```
es.aria_on_the_planet.quasar.debug  DebugGalleryActivity / GalleryScenario (+ 表示設定の上書き) / GalleryFixtures
assets/gallery/                     固定データ (API と同じ形の JSON + 画像)。scripts/gallery/generate.py が生成
```

別モジュール `:llama` (`llama/`、パッケージ `es.aria_on_the_planet.quasar.llama`): llama.cpp の JNI (`src/main/cpp/quasar_llama.cpp`) と
`LlamaModel` (読み込み・生成)。llama.cpp の API はこの中だけで使う。app からはフレーバー `full` だけ (`fullImplementation`)。

**フレーバー** (次元 `translation`): `full` (端末内の翻訳あり、既定) / `lite` (無し)。build type (debug / benchmark / release) と
掛け合わせて `fullDebug`・`liteRelease` 等。applicationId は同じで、互いに上書きして入れ替えられる (lite は起動時に full の残した
モデル・ダウンロードを消す。翻訳の設定の値は残るが lite では使わない)。翻訳のギャラリーは `src/fullDebug` (lite は
`src/liteDebug` の「無い」と出すだけ。benchmark は `src/{full,lite}Debug` を共有)。

`scripts/gallery/generate.py` (ギャラリーの固定データの生成)、`scripts/icons/generate.py` (アイコンの生成)、`scripts/perf/measure.sh` (描画の負荷の測定)。

## アカウントの依存 (`AccountContext` / `AccountUiContext`)
* Repository (Timeline / Account / Status / Notification / Search / Media) と `StreamingClient` はアカウントごとのインスタンスで、
  `Session` をコンストラクタで受ける (**メソッドで `session` を受けない**。別のアカウントのセッションを渡せないように)。まとめて
  持つのが `data/account/AccountContext` (`key`・`session`・専用のキャッシュの DB・アカウントごとの設定 `settings`・`scope`・
  `close()` = DB を閉じる)。`InstanceRepository` / `EmojiRepository` (サーバ単位・トークン無し) と `MastodonApi` はアプリ全体で共有。
* UI 側の 1 アカウント分は `ui/account/AccountUiContext`: `account` (上の `AccountContext`)・`draftStore` / `panelDraftStore` /
  `postEditStore` (ポストのメニューの編集・削除して再編集・削除の口 `OwnPostActions` も兼ねる)・`accountActions` (`SessionAccountActions`)・`composerSession(...)`
  (投稿欄を作る)・`close()` (下書き・編集を止め、`AccountContext` も閉じる)・`closed` (閉じられたか。`AccountScope` の外で持つ共有の画面が見る)。`AccountContext` は data 層なので UI のものはこちらに分けている。
* アカウントの保存は `AccountStore` (`data/account/`): SecureStorage の 1 項目 (`accounts`) に `StoredAccount` の一覧 (キー・サーバ・
  トークン・クライアント・`accountId`・表示用の情報 `StoredProfile`) と使っているアカウントのキー。`AccountKey` は端末で振る UUID
  (String の value class。`hashCode` がプロセスをまたいで変わらない) で、アカウントごとのファイルの名前にも使う。変更は純粋関数
  (`StoredAccounts.withLogin` / `without` / `withActive` / `withProfile`、`AccountStoreTest`)。最後に使った順のキー (`recentKeys`、
  最大 4 つ。使うアカウントになるたびに先頭へ) も同じ項目に持つ (下記「ホームの画面のショートカット」)。ログインで足して使うアカウントにする・
  切り替え (`setActive`)・ログアウトで除く (使っていたら残りの先頭に切り替わる)。表示用の情報・`accountId` は `fetchMe` (`myAccount`)
  の結果で埋める (開いたら必ず `fetchMe` を呼ぶ)。**同じアカウント (サーバ + ID) を 2 つ保存しない** (下記「Login」。ID の無い
  アカウントは以前の保存から移したものだけ)。
* **`AccountManager`** (`ui/account/`、`AppContainer.accountManager`) が `AccountKey → AccountUiContext` を持つ: 使うアカウントになったときに
  作り、**切り替えても閉じずにログアウトまで持つ** (下書きが切り替えて戻っても残る。使っていないアカウントは画面が無いので通信しない。
  ログインし直しでトークンが変わったら作り直すので、下書きはそこで消える)。
  `active` (`StateFlow<ActiveAccount?>`: `context` と、そのキーの依存を作り直した回数 `generation`)・`switchTo(key)`・`logout(key)`。
  `AccountStore.state` を見て、一覧から消えた・トークンが変わったキーの依存を `close()` し (新しいものを開く前に閉じる = 同じキーの DB
  を 2 つ開かない)、消えたキーはファイル (キャッシュのディレクトリ・設定のファイル) を消す (`deleteAccountData`)。起動時に一覧に無い
  アカウントのファイルを消すのは `AppContainer` (の初期化)。
* **切り替えは画面ごと作り直す** (`AccountScope`、MainActivity): `key(アカウントのキー, generation)` + アカウントごとの
  `ViewModelStoreOwner` (Activity の ViewModel `AccountViewModelStores` に置き、切り替えのときだけ `clear`) + 外側の
  `SaveableStateHolder` で保存した状態をアカウントごとに分け、使っていないアカウントの分は捨てる。切り替えた先は `[Timeline]` から。
  `QuasarNavHost` は `account` を引数で受け (作り直されるまで変わらない)、`WithSession` で各画面に渡す。`ShareActivity` は
  開いたときの `AccountManager.active` のキーに固定し、`AccountManager.context(key)` の依存を使う (切り替えても追わない。依存が
  閉じられた = `AccountUiContext.closed` なら閉じる)。ViewModel には `account` を渡し、寿命の間ずっと同じものを使う (「今のアカウント」をその都度読まない)。
  複数アカウントの計画・決めたことは [docs/multi-account.md](docs/multi-account.md)。

## ドメインモデル

```kotlin
data class CustomEmoji(val shortcode: String, val url: String, val staticUrl: String)

data class User(
    val inServerId: String,   // サーバ内のアカウント ID (Account.id)
    val screenName: String,   // @username または @username@remote (Account.acct)
    val displayName: String,  // 表示名 (カスタム絵文字を含みうる)
    val serverUrl: String,    // ユーザーが所属するサーバ (Account.url から導出)
    val iconUrl: String,      // Account.avatar
    val note: String,         // プロフィール文 (HTML, カスタム絵文字を含みうる)
    val emojis: List<CustomEmoji>,
    val iconStaticUrl: String = iconUrl, // Account.avatar_static (アニメーションを止めるとき用)
    val locked: Boolean = false, // Account.locked (承認制)
    val bot: Boolean = false, // Account.bot
)
// User.nameOrAcct: 表示名が空なら acct (displayName.ifBlank { screenName } を書かない)

// User は一覧表示に必要な最小限。プロフィール画面用の詳細は Profile に分ける
// User.fullScreenName: ローカルユーザーにも所属ドメインを付けた username@domain

data class Profile(
    val user: User,
    val headerUrl: String?,        // header。未設定時の .../missing.png は null にする
    val headerStaticUrl: String?,  // header_static
    val postsCount: Int,           // statuses_count
    val followingCount: Int,       // following_count
    val followersCount: Int,       // followers_count
    val fields: List<ProfileField>,
    val createdAt: Instant?,
    val movedTo: User? = null,     // moved (引っ越し先)。引っ越していなければ null
)

data class ProfileField(val name: String, val value: String /* HTML */, val verifiedAt: Instant?)

data class Post(
    val id: String,
    val author: User,              // ユーザー 1 : ポスト N
    val text: String,              // 本文 (HTML)
    val createdAt: Instant,
    val repliesCount: Int,         // replies_count
    val boostsCount: Int,          // reblogs_count
    val reactionsCount: Int,       // favourites_count (将来絵文字リアクション対応時に拡張)
    val emojis: List<CustomEmoji>,
    val mediaAttachments: List<MediaAttachment>,  // media_attachments (0〜15 件)
    val card: PreviewCard?,        // 本文中の URL のリンクプレビュー
    val poll: Poll?,               // poll
    val quote: Quote?,             // quote (Quote / ShallowQuote の両方を QuoteDto で受ける。Quote.postId は ShallowQuote でも入る)
    val quotePermission: QuotePermission?, // quote_approval.current_user (Automatic / Manual / Denied / Unknown)。無ければ null (4.5 未満)
    val application: PostApplication?, // application (name, website)。リモートのポストでは null
    val contentWarning: String?,   // spoiler_text (空なら null)
    val sensitive: Boolean,        // sensitive (メディアの閲覧注意)。CW とは独立
    val visibility: PostVisibility, // visibility (Public / Unlisted / Private / Direct)。未知の値は Public
    val viewer: PostViewerState,   // 自分がこのポストに行った操作
    val boostedBy: User?,          // ブーストの場合、ブーストしたユーザー
    val statusId: String,          // 本文を持つ Status の ID (ブーストなら中身)。詳細画面・スレッドはこれを使う
    val inReplyToId: String?,      // in_reply_to_id (中身の値)
    val mentions: List<Mention>,   // mentions (id / username / acct / url)。返信の宛先・本文のメンションのタップに使う
    val tags: List<Hashtag>,       // tags (name / url)。本文のハッシュタグのタップに使う
    val language: String?,         // language (ISO 639)。翻訳の元の言語。無いことがある
    val editedAt: Instant?,        // edited_at (最後に編集された日時)。編集されていなければ null
)

/** ログイン中ユーザーから見た状態。 */
data class PostViewerState(
    val bookmarked: Boolean,       // bookmarked
    val reblogged: Boolean,        // reblogged
    val favourited: Boolean,       // favourited
)

data class PreviewCard(
    val url: String,
    val title: String,
    val description: String,      // 空文字のことがある
    val imageUrl: String?,         // image
    val blurhash: String?,
)

data class Poll(
    val id: String, val expiresAt: Instant?, val expired: Boolean, val multiple: Boolean,
    val votesCount: Int, val votersCount: Int?, val options: List<PollOption>, val emojis: List<CustomEmoji>,
    val voted: Boolean, val ownVotes: List<Int>,   // ログイン中ユーザーの投票
)
data class PollOption(val title: String, val votesCount: Int? /* 結果非公開中は null */)

data class Quote(val state: QuoteState, val post: Post?)   // post は accepted 等で quoted_status がある時のみ
enum class QuoteState { Pending, Accepted, Rejected, Revoked, Deleted, Unauthorized, BlockedAccount, BlockedDomain, MutedAccount }
// 未知の state は Unauthorized 扱い (API ドキュメントの指示)

enum class MediaType { Image, Video, Gifv, Audio, Unknown }

data class MediaAttachment(
    val id: String,
    val type: MediaType,
    val url: String?,              // url (処理中は null。リモートのメディアは接続中サーバのキャッシュ)
    val remoteUrl: String?,        // remote_url (元サーバの原本。ローカルなら null)
    val previewUrl: String?,
    val meta: MediaMeta?,          // original / small のサイズと duration だけを取り出す
    val blurhash: String?,
    val description: String?,      // 代替テキスト
) {
    val viewUrls: List<String>     // 表示・再生の候補 [url, remote_url]。読めなければ次を試す
    val originalUrl: String?       // 保存・ブラウザで開く用 (remote_url ?: url)
}

data class MediaMeta(val original: MediaSize?, val small: MediaSize?, val durationSeconds: Double?) {
    val aspectRatio: Float?        // small 優先、なければ original。width/height から計算
}

enum class TimelineType { Home, Local, Global }

data class Timeline(val type: TimelineType, val posts: List<Post>)  // タイムライン 1 : ポスト N
```

* 件数・`viewer` フラグ・メディア・カードはブーストの場合も中身 (`reblog`) の値を使う。
* `meta` はメディア種別やサーバで中身が異なる (動画の original には `aspect` が無い等) ため、DTO では
  `width` / `height` / `duration` のみを nullable な `Double` で緩く受け、アスペクト比は自前で計算する。
* ブースト (`reblog != null`) は中身のポストを `Post` とし、`boostedBy` にブーストしたユーザーを入れる。
  ページングには元の Status ID が必要なので、`Post.id` は外側の Status ID を使い、表示用 ID と区別しない。
* `User` は `inServerId + serverUrl` で一意。

## タイムライン API 対応

| TimelineType | エンドポイント |
| --- | --- |
| Home | `GET /api/v1/timelines/home` |
| Local | `GET /api/v1/timelines/public?local=true` |
| Global | `GET /api/v1/timelines/public` |

ページングは `max_id` (古い方向) を使う。`TimelineRepository.fetch(type, maxId)` が `List<Post>` を返す。

アプリはログインしている前提で、API はすべてログイン中のアクセストークン付きで呼ぶ (`Session.accessToken` は non-null。
サーバ情報・カスタム絵文字・OAuth の呼び出しだけはトークン無し)。Repository・ViewModel・画面に未ログイン用の分岐は置かない。

| 用途 | エンドポイント |
| --- | --- |
| プロフィール | `GET /api/v1/accounts/:id` |
| プロフィールの投稿一覧 | `GET /api/v1/accounts/:id/statuses` (初回 `limit=15`、以降 40) |
| ピン留めポスト | `GET /api/v1/accounts/:id/statuses?pinned=true&limit=20` |
| メディア一覧 | `GET /api/v1/accounts/:id/statuses?only_media=true` (40 件ずつ。ブーストは含まれない) |
| 自分のお気に入り / ブックマーク | `GET /api/v1/favourites` / `bookmarks` (**Link ヘッダ**でページング。他人のものを取る API は無い) |
| フォロー / フォロワー一覧 | `GET /api/v1/accounts/:id/following` / `followers` (**Link ヘッダ**でページング。下記) |
| ポストをブースト / お気に入りにしたユーザー | `GET /api/v1/statuses/:id/reblogged_by` / `favourited_by` (**Link ヘッダ**でページング。`StatusRepository.fetchRebloggedBy` / `fetchFavouritedBy`) |
| 相手との関係 | `GET /api/v1/accounts/relationships?id[]=:id` |
| フォロー / 解除 | `POST /api/v1/accounts/:id/follow` / `unfollow` (鍵アカウントは `requested` になる) |
| ブロック / 解除 | `POST /api/v1/accounts/:id/block` / `unblock` (応答は Relationship) |
| ミュート / 解除 | `POST /api/v1/accounts/:id/mute` / `unmute` (期限なし・通知もミュート = API の既定) |
| ブーストの非表示 / 表示 | `POST /api/v1/accounts/:id/follow` (form `reblogs=false/true`。フォロー中のときだけ。フォロー外だとフォローになる) |
| 自分へのフォローリクエストの一覧 | `GET /api/v1/follow_requests` (**Link ヘッダ**でページング。`AccountRepository.fetchFollowRequests`) |
| 非公開の返信 (ダイレクト) の会話 | `GET /api/v1/conversations` (**Link ヘッダ**でページング。各会話の `last_status` だけを出す。`TimelineRepository.fetchConversations`) |
| 相手からのフォローリクエストの承認 / 拒否 | `POST /api/v1/follow_requests/:account_id/authorize` / `reject` (応答は Relationship) |
| 自分がフォローしている人のうちのフォロワー | `GET /api/v1/accounts/familiar_followers?id[]=:id` |
| 通知 (グループ) | `GET /api/v2/notifications` (Mastodon 4.3+、既定) |
| 通知 (個別) | `GET /api/v1/notifications` (max_id ページング。`NotificationApi.Ungrouped` 時。通知の確認は設定に関わらずこれを `since_id` で) |
| 通知の読んだ位置 | `GET /api/v1/markers?timeline[]=notifications` / `POST /api/v1/markers` (form `notifications[last_read_id]`。Mastodon Web と共有。3.0+。`NotificationMarkers`) |
| ハッシュタグのタイムライン | `GET /api/v1/timelines/tag/:hashtag` (max_id ページング) |
| ポスト | `GET /api/v1/statuses/:id` (まとめの中身は 1 件ずつ・同時 4 件まで。`StatusRepository.fetchPosts`) |
| 編集履歴 | `GET /api/v1/statuses/:id/history` (StatusEdit の配列。今の版も含む。`StatusRepository.fetchHistory`。最近 8 件分をプロセス内で覚える = `cachedHistory`) |
| 投票する | `POST /api/v1/polls/:id/votes` (form `choices[]`) |
| ブースト / 取り消し | `POST /api/v1/statuses/:id/reblog` / `unreblog` |
| お気に入り / 取り消し | `POST /api/v1/statuses/:id/favourite` / `unfavourite` |
| ブックマーク / 取り消し | `POST /api/v1/statuses/:id/bookmark` / `unbookmark` |
| スレッド | `GET /api/v1/statuses/:id/context` |
| 投稿 | `POST /api/v1/statuses` (form、`Idempotency-Key` 付き。引用は `quoted_status_id`、Mastodon 4.5+) |
| 編集用の原文 | `GET /api/v1/statuses/:id/source` (本文・CW のプレーンテキスト) |
| 編集 | `PUT /api/v1/statuses/:id` (form。公開範囲・返信先は送らない。代替テキストは `media_attributes[][id/description]`) |
| 削除 | `DELETE /api/v1/statuses/:id` (添付が元のポストから外れて使い回せるようになるのは応答の後。下記「Post」の「削除して再編集」) |
| ログイン中のアカウント | `GET /api/v1/accounts/verify_credentials` (`source.privacy` が既定の公開範囲。`source.note` / `source.fields` がプロフィール編集の原文。`source.follow_requests_count` がドロワーのフォローリクエストの件数) |
| プロフィールの編集 | `PATCH /api/v1/accounts/update_credentials` (multipart。画像も同じリクエスト。フィールドは送ったもので丸ごと置き換わる) |
| メディアのアップロード | `POST /api/v2/media` (multipart、要 `write:media`)。動画等は 202 で処理待ち → `GET /api/v1/media/:id` で `url` が入るまで待つ (この GET はポストに付いているメディアには 404 を返す) |
| 代替テキストの更新 (投稿前) | `PUT /api/v1/media/:id` (`description`) |
| カスタム絵文字 (補完・ピッカー) | `GET /api/v1/custom_emojis` (`EmojiRepository` がプロセス内でキャッシュ、`visible_in_picker` のみ) |
| 検索 | `GET /api/v2/search?q=...&type=accounts/statuses/hashtags&limit=20&offset=...` (種類ごとに `offset` でページング。最初のページだけ `resolve=true`。`SearchRepository.searchAccounts` 等) |
| メンションの補完 | `GET /api/v1/accounts/search?q=...&limit=8&resolve=false` (前方一致・フォロー中が上。`SearchRepository.suggestAccounts`) |
| URL・`@user@domain` を引く | `GET /api/v2/search?q=...&resolve=true&limit=1` (サーバが知らなければ AP / WebFinger で取りに行く。`SearchRepository.resolve`) |
| サーバ情報 (上限・ストリーミング URL) | `GET /api/v2/instance` (`InstanceRepository` がプロセス内でキャッシュ) |
| OAuth クライアントの登録 | `POST /api/v1/apps` (ログインのたびに登録) |
| 認可 / トークン / 無効化 | `GET /oauth/authorize` (ブラウザ) / `POST /oauth/token` (PKCE) / `POST /oauth/revoke` (ログアウト時) |

`:id` は接続中サーバ内の ID (`User.inServerId`)。リモートユーザーでも接続中サーバに問い合わせる。

### PagedFeed / PostFeed (`ui/feed/`)
`PagedFeed<R, T>` は max_id ページングの状態 (`FeedState<T>`: items / isRefreshing / isLoadingMore / endReached / error /
loaded / nextMaxId) と `refresh()` / `loadMore()` / `updateItems()` をまとめた汎用クラス。`R` は API の 1 件、`T` は表示の
1 件で、`append(current, page)` (純粋関数) で一覧を組み立て、`nextMaxIdOf(page)` で取得した生ページから次の `max_id` を
決める。`appendDistinct` は重複を捨てる標準の append。`PostFeed` はそのポスト版 (`PostFeedState = FeedState<Post>`、
`.posts` は `.items` の別名)。通知は `PagedFeed<NotificationGroup, NotificationEntry>`。
`max_id` が項目の ID ではない一覧 (フォロー / フォロワー: `max_id` はフォロー関係の ID で、Link ヘッダの `rel="next"` で
渡される) は、主コンストラクタの `fetchPage` で `Page(items, nextMaxId)` を返す (`nextMaxIdFromLinkHeader`、
`MastodonApi.accountRelations`)。`nextMaxId == null` で終端。`ensureLoaded()` はタブを初めて開いたとき用。
ユーザーの一覧は `userFeed(scope, fetchPage)`、タブごとに一覧を持つ ViewModel は `TabbedFeedViewModel` (`feedOf(tab)` だけ書く)。

## 再利用 UI コンポーネント

### アイコン (`ui/component/icon/Symbols.kt`)
* アイコンは**`Icons.*` (material-icons) を使わず必ず `Symbols.Outlined.*` / `Symbols.Filled.*` を使う**。Material Symbols の
  Rounded・weight 300 (GRAD 0・opsz 24)。未リアクション等の通常は Outlined (FILL 0)、リアクション済み・選択中等は Filled (FILL 1)。
* `Symbols.kt` は生成物で手で編集しない。足すときは `scripts/icons/generate.py` の `ICONS` に 1 行足して実行する
  (fonts.gstatic.com から SVG を取る)。名前は Material Symbols の名前の PascalCase。向きのあるもの (矢印・返信・送信等) は
  `autoMirror` で RTL では反転する (呼び出し側で反転しない)。

### EmojiText (`ui/component/text/EmojiText.kt`)
アカウント名・ポスト本文・プロフィール文はカスタム絵文字 `:shortcode:` を含みうるため、**`Text` を直接使わず必ず `EmojiText` を使う**。

* `EmojiText(text: String, emojis: List<CustomEmoji>, isHtml: Boolean, ...)`
  * `isHtml = true` のとき Mastodon の HTML を `AnnotatedString.fromHtml` で変換 (リンク付き)。
    `fromHtml` は `FROM_HTML_MODE_COMPACT` で段落の間に改行を 1 つしか入れず空行が消えるので、`simplifyMastodonHtml` が
    段落の切れ目 (`</p><p>`) を `<br><br>` にしている (本文の空行は Mastodon では段落の切れ目になる)。
    Android の `Html` は `<pre>` / `<code>` を知らず空白・改行をまとめるので、`<pre>` は中の改行を `<br>`・空白を `&#160;`・
    タブを 8 桁の区切りまでの空白にして `<tt>` (等幅) の段落に、`<code>` は `<tt>` にしている。画面より広い行は折り返す (横スクロールは無い)。
    変換後の前後で削るのは HTML の空白 (`isHtmlWhitespace`: 半角の空白・タブ・改行等) だけ。`isWhitespace` は全角スペースも
    含み、全角スペースで行頭を揃えたポストの 1 行目が崩れるので使わない。
  * `:shortcode:` を `emojis` と照合し、`InlineTextContent` + Coil の `AsyncImage` で画像に置換。
  * `onLinkClick` を渡すとリンクのタップを横取りする (引数は href とリンクの文字列、未指定なら `LocalUriHandler` で開く)。
    Compose のリスナーにはリンク (href) しか渡らないので、文字列は変換後の AnnotatedString から引いている。
  * `postContent = true` はポストの中身 (本文・CW・投票・通知の抜粋)。絵文字のアニメーションの設定が「本文」と
    「それ以外」(表示名・bio・フィールド等、既定の `false`) で分かれているため。
  * `language` はポストの中身の言語 (`Post.language`。訳を出している間は訳した先、編集履歴の版は `Route.PostHistory.language`
    で渡すポストの言語)。文字のロケール (`TextStyle.localeList`、`withContentLanguage`、`ContentLanguageTest`) にして、漢字を
    その言語の字形で出す (端末の言語に日本語が無いと、言語の無い日本語のポストは中国語の簡体字の字形になる)。ポストの中身を
    出す所 (`PostBody` / `QuotedPost` / `PostExcerpt` / `PollView` / 編集履歴) は必ず渡す。ギャラリーの post-variety の末尾で見比べられる。
  * 段落の向き (右から左 / 左から右) は中身から決める (`contentDirection = true` が既定 → `withContentDirection`、
    `TextDirection.Content`)。Compose の文字は `textDirection` が未指定だと画面のレイアウトの向きで組むので、指定しないと
    アラビア語等のポストが左寄せになり、文末の句読点が逆側に付く。**UI の文に名前を差し込んだもの** (通知の文・「〇〇 boosted」・
    followers you follow・フォローリクエストのカード) は `contentDirection = false` (名前が右から左の文字だと文全体が右から左になる)。
    そのうえで差し込む名前は `bidiIsolated()` (FSI … PDI、UAX #9 の分離。Android の `BidiFormatter.unicodeWrap` と同じ考え方) で囲む
    (段落は UI の言語の向きのまま、名前の中は名前の向き。名前の直後の記号・数字が名前の側に並び替わらない)。HTML ならエスケープの後・`<b>` の内側。
    ユーザーが打つ入力欄 (投稿欄・CW・投票の選択肢・代替テキスト・プロフィール・検索) も `textStyle` に `withContentDirection()`。
  * 絵文字の高さは文字スタイルの行の高さ (`lineHeight`、未指定なら 1.2em) に合わせ、幅は画像の縦横比から決める
    (横長の絵文字は横長に表示)。API はサイズを返さないため、画像読み込み時に `EmojiAspectRatios` (URL ごとの
    アプリ全体キャッシュ) へ記録し、記録されると再レイアウトする。未読み込みの間は正方形。比率は 1/4〜8 に丸める。
    画像は高さだけで大きさを決めて読む (`RemoteImage(fitHeight = true)`)。Coil は最初に測った枠の大きさで縮めて読み、枠が
    後から広がっても読み直さないので、仮の正方形の枠で読むと横長の絵文字が引き伸ばされてぼやけたままになる。
* 変換処理 (`replaceEmojiShortcodes`, `simplifyMastodonHtml`) は純粋関数として分離し、ユニットテスト可能にする。

### UserName (`ui/component/user/UserName.kt`)
ユーザーの名前を単独で出す所 (ポストの投稿者行・引用・ユーザー一覧・通知のアカウントの行・プロフィール・引っ越し先) は
**`EmojiText` で表示名を直に書かず `UserName(user, style = ...)` を使う**。表示名の右に印 (bot、`showLocked = true` なら承認制。
今はプロフィールのヘッダだけ) を並べ、名前が省略されても印は残す。印の大きさは `style` の文字の大きさに合わせる。
新しい印 (アカウントの種類等) はここに足せば全部の場所に出る。文の一部の名前 (「〇〇 boosted」・通知の文・トップバーの
タイトル等) は `user.nameOrAcct` の文字列で出し、印は付けない。

### RemoteImage / LocalImage (`ui/component/image/`)
画像は**`AsyncImage` を直接使わず必ず `RemoteImage` (サーバ上の画像) / `LocalImage` (投稿欄の添付等、端末内) を使う**。
Coil を触るのは `ui/component/image/` の中だけ、apng-drawable (`com.linecorp.apng`) は `loader/ApngDecoder.kt` と `loader/ApngAnimationDrawable.kt` だけ。

* `RemoteImage(url, contentDescription, kind: ImageKind, staticUrl, placeholder, error, contentScale, onLoaded(Size), onError)`。
  Coil の API は包み切らず、使っているものだけ通す (`onLoaded` は画像の本来の大きさ、別 URL の再試行は呼び出し側)。
  既定では表示の枠に収まる大きさまで縮めて読む (AsyncImage の `ConstraintsSizeResolver`)。拡大して見るメディアビューアは
  `originalSize = true` で元の解像度で読む (縮めると拡大でぼやける。Coil の上限 `maxBitmapSize` = 4096×4096 まで)。
* アニメーション (GIF / APNG / Motion WebP) を動かすかは `DisplaySettings.animates(kind)`。`ImageKind` は PostEmoji /
  OtherEmoji / Avatar / Other。止めるときは `staticUrl` (`static_url` / `avatar_static` / `header_static`) があればそれを読み、
  無ければ先頭 (既定) のフレームを静止画で出す。
* 仕組み (`loader/`):
  * `newQuasarImageLoader` が ImageLoader を作る。**ServiceLoader の自動登録は切っている** (`serviceLoaderEnabled(false)`)。
    自動登録された coil-gif は下記の止める仕組みを通らずアニメーションさせてしまうため。コンポーネントは全部ここで並べる。
  * リクエストの `animate(enabled)` (Extras + メモリキャッシュのキー) を `AnimationGate` が見て、止めるならアニメーション用の
    デコーダを飛ばす (Coil 標準のデコーダが静止画で読む)。メモリキャッシュのキーを分けないと、切り替えても前の結果が出る。
  * GIF / Motion WebP は coil-gif の `AnimatedImageDecoder` (Android の ImageDecoder)。APNG は ImageDecoder がアニメーション
    しないので `ApngDecoderFactory` (apng-drawable)。APNG の判定は `readApngInfo` (純粋関数、`ApngHeaderTest`): `acTL` が
    最初の `IDAT` より前にあれば APNG。拡張子・Content-Type は普通の PNG と同じなので見ない。2 フレーム未満は静止画扱い。
  * apng-drawable は全フレームを先に展開する (ネイティブ)。`newDrawable()` / `mutate()` (Coil が描く前に呼ぶ) は内部で
    `Apng.copy()` を呼ぶが、フレームは共有され、コピーごとに増えるのは 1 フレーム分の Bitmap だけ (96x96・30 フレームで
    全体 1.1MB に対し 1 回あたり約 130KB と計測)。展開後 16MB を超える APNG はアニメーションさせない。同じ画像を
    何度も展開しないよう `ApngFrameCache` (URL = `diskCacheKey` ごと、32MB の LRU) に元を持ち、表示には
    `ConstantState.newDrawable()` を返す。元は描かない。追い出しても `recycle()` しない (表示中の別インスタンスがありうる)。
  * **再生は `ApngAnimationDrawable` が行い、`ApngDrawable` を `start()` しない**。`ApngDrawable` は再生中ずっと毎フレーム
    `invalidateSelf()` し、描くたびにネイティブでコマを Bitmap へ書き出すので、14〜50fps の APNG でも 120Hz で描き直し続ける
    (実機のピッカーで 124fps・1 コアの 18%)。自前の Drawable で、コマの位置は純粋関数 `ApngTimeline` (`ApngTimelineTest`。
    10ms 以下のコマは GIF と同じく 100ms 扱い) で求め、コマが変わる時刻にだけ `scheduleSelf` する (同じ場面で 78fps・12.5%)。
    コマの指定は `seekTo(開始時刻)`。**`seekToFrame` は `loopCount = 0` (無限) で例外を投げる** (ライブラリの不具合) ので使わない。
    `Apng` クラスは Kotlin の `internal` で参照できないため、`ApngDrawable` を「再生させない入れ物」として使っている。
  * フレームレート上限: `DisplaySettings.emojiAvatarAnimationMaxFps` (既定 30、`null` で上限なし。設定画面で変える) を
    `DisplaySettings.animationMaxFps(kind)` が絵文字・アイコンにだけ渡し (添付メディア等は上限なし)、リクエストの Extras
    (`animate(enabled, maxFps)`) → `ApngDecoderFactory` → `ApngAnimationDrawable` と届く。次の描き直しの時刻を
    `nextDrawTime` (純粋関数) で時刻 0 起点・`1000 / maxFps` ms の共通の刻みに切り上げるので、1 つあたり上限以下になり、
    同じ画面の APNG の描き直しも同じフレームにまとまる。**APNG のみ** (GIF / WebP は上記のとおり Coil 任せ)。
    上限のある APNG が読めたら、`RemoteImage` がその要素に `Modifier.preferredFrameRate(上限)` を付け、描き直すたびに画面の
    リフレッシュレートの希望を**数値で**出す。付けないと Android 16 の View は `Normal` のカテゴリを出すだけで、OnePlus 13 は
    カテゴリ (Low でも) では 120Hz から下げなかった (数値なら 60Hz、タッチ中・fling 中は 120Hz)。GIF / WebP
    (`AnimatedImageDrawable`) は RenderThread だけでコマを進め、View が希望を出す機会が無いので 120Hz のまま。確かめ方は
    `dumpsys SurfaceFlinger` の `activeMode=` と、アプリのレイヤの `requestedFrameRate`。
  * メモリ不足: `ApngFrameCache` は `ComponentCallbacks2` (`newQuasarImageLoader` で登録)。Coil のメモリキャッシュと同じく
    `TRIM_MEMORY_BACKGROUND` 以上 / `onLowMemory` で空にする (logcat の `ApngFrameCache` に空けた量)。表示中のコピーはフレームを
    共有しているが、空けた後も再生・展開し直しとも問題ないことを実機で確認済み (`am send-trim-memory <pkg> BACKGROUND`)。
  * Bitmap 以外 (アニメーション) の結果は Coil のメモリキャッシュに入らない (1 つの Drawable は 1 箇所でしか再生できない
    ため)。GIF / WebP は表示のたびにデコードされるが、ImageDecoder は少しずつ読むので軽い。

### 外部リンク (`ui/component/link/NewTaskUriHandler.kt`)
* 外部のリンクは `LocalUriHandler.current.openUri(url)` で開く (`QuasarAppContent` が `NewTaskUriHandler` を提供)。
  `Intent` を直接投げるときは `externalViewIntent(url)` を使う。どちらも `FLAG_ACTIVITY_NEW_TASK` を付ける。
  付けないと、受け口が standard の Activity のアプリ (Pixiv 等) が Quasar のタスクに積まれ、recents で 1 枚にまとまる。

### PostCard (`ui/component/post/PostCard.kt`)
ポスト 1 件の表示。タイムライン・プロフィール・詳細画面などで再利用する。

* `PostCard(post: Post, modifier, callbacks: PostCallbacks, mediaHeight: Dp = PostCardDefaults.MediaHeight, ...)`
* **ポストへの操作は `PostCallbacks` (`onUserClick` / `onPostClick` (statusId で受ける) / `onMediaClick` / `onVote` / `onAction` / `onReply` /
  `onHashtagClick`) 1 つで受け渡す**。画面 (またはナビゲーションの口と ViewModel が揃う所) で 1 回組み立て、
  `PostList` / `NotificationList` / `PinnedPosts` / `PostCard` / `PostDetail` / `QuotedPost` は中身を見ずに中継する。
  コールバックを 1 本ずつ引数に足さない。`@Immutable` の data class なので、作り直しても中身が同じなら等しく、一覧の項目の
  skip を妨げない (`@Immutable` を外すと suspend 関数型の `onVote` のせいで安定性が推論できず、画面の組み立て直しのたびに
  全項目が組み立て直される。Compose コンパイラのレポートで `stable callbacks` を確かめる)。
* 中身 (CW / 本文 / 投票 / メディア / リンクプレビュー / 引用) は `PostBody` (`PostBody.kt`) で PostCard と PostDetail が共有する
  (間隔・文字の大きさ・折りたたみの行数だけが違う)。メディアの並びは `PostMedia`、通知・返信先の控えめな抜粋は `PostExcerpt`。
* リプライ表示: `inReplyToId` があるポストは、ブースト表示と同じ形 (アイコン + tertiary 色) で「Reply to @acct」を出す。
  acct は `in_reply_to_account_id` を、自分へのリプライなら投稿者、それ以外は `mentions` から引いて求める
  (見つからなければ「Reply」)。Post 画面のスレッドでは縦線で関係が分かるので `showReplyIndicator = false`。
* 本文のリンク: 行き先は純粋関数 `Post.linkTarget(href, text)` (`domain/model/Hashtag.kt`、`PostLinkTargetTest` / `MentionTest`)
  で決め、`rememberPostLinkHandler` (`PostLinks.kt`) が PostCard / PostDetail / QuotedPost の本文に渡す。
  * メンション: href と `Post.mentions` の `url` の一致 (`findByUrl`。Mastodon Web と同じ)。`class="mention"` は
    ハッシュタグにも付き、他実装では付き方が揃わないので見ない。タップで `onUserClick` (`Mention.asUser()` は ID・acct・
    サーバだけの `User`。プロフィールを開く用で表示には使わない)。url が一致しない実装 (本文が AP の id を指す等) はブラウザ。
  * ハッシュタグ: href と `Post.tags` の `url` の一致、またはリンクの文字列 `#名前` と `tags` の名前の一致 (大文字小文字無視)。
    `tags` の url は接続中サーバのページなので、他サーバ (Misskey 等) のポストは文字列の方で当たる。タップで
    `onHashtagClick(name)` (`PostCallbacks` の 1 つ。`null` ならブラウザ)。
  * それ以外はブラウザ。
* 公開範囲: 投稿者行 (名前 / @acct) と同じ高さの右端に `VisibilityIcon` (公式 Web UI を元に、公開・フォロワー限定は出さず、
  未収載=月、ダイレクト=手紙)。`PostDetail` も 2 段の名前 / @acct の右端 (縦中央)。引用 (QuotedPost) には出さない。
* 構成: (ブースト表示) / (リプライ表示) / アイコン + 表示名 (EmojiText) (`UserName`) + screenName / 本文 (EmojiText) / 投票 (PollView) /
  添付メディア (MediaAttachments) / リンクプレビュー (LinkPreviewCard) / 引用 (QuotedPost) / アクション行
* `mode = PostCardMode.ReplyContext` は返信画面の上の返信先用: 本文 (CW・長文の折りたたみ込み) とメディアだけで、ラベル・
  公開範囲・投票・カード・引用・アクション行を出さず、カード全体のタップも受けない。`authorTrailing` は投稿者行の右端 (✕ 等)。
* `mode = PostCardMode.Preview` はポストのメニューの上の対象のポスト用 (下記「ポストのメニュー」): 出すものは ReplyContext と
  同じだが開閉できない。CW は開いたまま (`PostBody(fixed = true)`: 警告のアイコン + 警告文の下に本文)、長文は設定に関わらず
  6 行で切ってフェードするだけ (`CollapsiblePostText(showToggle = false)`、「Show more」を出さない)。
* `avatarSize` (既定 48dp、本文の列との間は `PostCardDefaults.AvatarGap` = 10dp。ラベルの左端・スレッドの縦線 (`ThreadLineDefaults`)・通知の行の左の列もこれに合わせる。返信画面の返信先 (`ReplyContext`) だけは下の投稿欄のアイコンと繋ぐので 40dp) / `contentPadding` (既定 左右 16dp・上下 12dp) で大きさ・余白を変えられる。
* `mediaHeight` はそのまま `MediaAttachments` に渡す (`PostList` も同名パラメータで中継する)。
* アクション行: リプライ数・ブースト数・リアクション数・ブックマーク。`viewer` のフラグが立っているものは
  塗りアイコン + 色付き (ブースト=extendedColors.reblog (緑), リアクション=extendedColors.favourite (黄),
  ブックマーク=secondary) で表示する。
  ブースト・お気に入り・ブックマークは押せる (`onAction`。`null` なら表示のみ = ギャラリー等)。リプライは `onReply`
  (トグルではないので `PostAction` とは別の口。どちらも `PostCallbacks` の中。「投稿」の「返信」)。
* `PostActionRow(reactionDetail = true)` (ポスト詳細の `PostDetail(reactionDetail = true)` から): X の一時期の詳細画面の形で、
  リプライ / ブーストのアイコン +「N boosts」/ お気に入りのアイコン +「M favourites」(件数の文字は labelLarge = Medium・onSurfaceVariant、plurals) / 右端に
  ブックマーク。アイコンのタップは通常の操作、件数のタップは `onReactionCountClick(PostActionType.Boost / Favourite)` で
  リアクションしたユーザーの一覧 (`Route.PostReactions`)。
* `Post` 以外の状態を持たない (stateless)。
* **ポストのメニュー** (`PostMenu.kt`): 投稿者の行の右端、公開範囲のアイコンのすぐ右 (間の余白なし。︙ のアイコン自体の左右の
  余白で足りる) の︙ (押せる範囲は外にはみ出させ、行の高さは変えない)。ポスト詳細も投稿者の行 (`PostDetail(menu = ...)`)。
  どの画面でも中身は同じで、自分のポストなら編集・削除して再編集・削除 (下記「Post」の「自分のポストの編集・削除」) も出る。
  * メニューは浮かぶメニューではなく**画面下からのシート** (`ActionMenu`、`ModalBottomSheet` に `DropdownMenuItem` を並べる。
    Material 3 Expressive に下から出るメニューの部品は無い)。区切り線は入れず、項目の文字は `MenuItemText` (メニュー標準の
    Medium ではなく Regular)。項目を押したらシートを下へ閉じてから確認ダイアログ等を出す。プロフィールのメニューも同じ。
    シートの中身は全体を縦にスクロールできる (横画面等で画面の高さを超えても全項目に届く)。
    背景は設定 (`menuBlur`) に従って後ろの画面をぼかす (下記「設定」のぼかし)。シートの面は透明にし、持ち手 (`DragHandle` を自分で
    置き、タップで閉じる)・インセット (`modalWindowInsets`) も含めて中身の側で背景を描く。シートの `modifier` はシートの位置の
    ずれ (ドラッグ・開閉) より外側に付くので、そこにぼかしを付けると画面の上端に描かれる。開くときに弾むとシートの面だけが縦に
    伸びるので、背景は下へ 64dp はみ出させて描いている (`extendDownward`)。
  * **`PostMenu` は一覧の全ポストに置かれるので、閉じている間は軽くしておく**: `ActionMenu` は開くまで (と閉じるアニメーションの間しか)
    シートの状態・効果を作らない。関係の読み込みの効果も開いている間だけ。「本文をコピー」を出すかは HTML を変換しない軽い判定
    (`postHasText`) で、コピーする文字 (`postPlainText`) は開いたときに求め、空なら項目を出さない。編集・削除の最中のポスト
    (`OwnPostActions.busyStatusId`) は snapshot の状態で、ポストごとに flow を collect しない。
  * **項目の上に対象のポスト** (`PostMenuPreview`、`ActionMenu(header = ...)`): 下からのシートだとどのポストへの操作か分かり
    づらいため。`PostCard(mode = Preview)` を文字・アイコンはタイムラインと同じ大きさ、メディアだけ 96dp で出す。面の背景は
    敷かず、左右の余白は項目 (`DropdownMenuItem`) の中の余白と同じ 12dp にしてアイコンの左端を項目と揃える。押せない: 上に
    `pointerInput` だけの覆いを重ね (リンク・メディア・CW / 長文の開閉が効かない。シートのドラッグは親が受ける)、
    `LocalInlinePlayback` を `null` にしてその場の再生も止める。ブーストは中身のポスト (操作の対象が `post.author` なので)。
    プロフィールのメニュー・ポスト詳細の主役のポストのメニュー (`PostMenu(preview = false)`) には出さない (画面そのものが対象)。
    ポスト詳細でも祖先・リプライ (`PostCard`) のメニューには出す。
  * 中身は上から「ブラウザで開く」(接続中サーバの `/@acct/:statusId`)、リモートのポストなら「<ホスト>で開く」(`Status.url`、
    無ければ `uri`)、「本文をコピー」(`postPlainText`: 短縮表示の URL も全体を残す。本文が無ければ出さない。コピーの通知は OS が
    出す)、他人のポストなら「ミュート」・「ブロック」/「ブロックを解除」(どちらも error 色)・「@acct さんのブーストを非表示」(フォロー中のみ)。URL は純粋関数
    (`domain/model/WebPage.kt`、`WebPageTest`)。
  * 項目は設定 (アプリの設定 →「ポストのメニュー」のページ、`Route.SettingsPostMenu`) で 1 つずつ出さないようにできる (`DeviceSettings.hiddenPostMenuItems`。出さない方を
    持つので、後から足した項目は既定で出る)。`QuasarAppContent` が `LocalHiddenPostMenuItems` で渡し、そのポストに出る項目は純粋関数
    `visiblePostMenuItems` (`domain/model/settings/PostMenuItems.kt`、`PostMenuItemsTest`) で決める。1 つも無ければ︙自体を出さない。
    プロフィールのメニューには効かない。項目を足すときは `PostMenuItem` と設定画面 (`PostMenuSettingsPage`) にも足す。
  * 操作の口は `LocalAccountActions` (`ui/component/account/AccountActions.kt`、`QuasarNavHost` が `AccountUiContext.accountActions`
    = `SessionAccountActions` を提供)。無い所ではメニュー自体を出さない (ギャラリーは手元だけで関係を持つ `GalleryAccountActions` を提供。固定データの carol (ID `3`) を自分として扱う)。関係はメニューを開くたびに読む (キャッシュが新しければそれ)。
  * 読み込みの前後でメニューの高さを変えない: 項目 (ミュート・ブロック・ブーストの非表示) は常に 3 つ出し、使えないものは
    グレーアウトする (`AccountActionMenuItems`)。読み込むまでは仮の関係 (`ProvisionalRelationship`: ブロック・ミュートしていない)
    でミュート・ブロックを押せるようにしておく (ミュート・ブロックの API は済みでも成功するので先に押されても困らない)。ブーストの
    非表示はフォローしているか分かるまで、分かった後もフォロー外ならグレーアウト。自分のポストかは `AccountActions.myAccountId`
    (`fetchMe` のキャッシュ) で判断し、まだ分からなければ 3 つともグレーアウト (関係の読み込みにも失敗していたら項目ごと出さない)。プロフィールも送信中は 3 つともグレーアウト。
  * ブロック・ミュートは設定に関わらず `ConfirmDialog` で確認する (解除・ブーストの表示切り替えは確認しない)。失敗は Toast。
  * 成功すると `AccountRepository.relationshipChanges` に流れ、タイムライン・ハッシュタグの一覧がその相手のポスト・ブーストを
    除く (`Post.isHiddenBy`、`PostFeed.hidePostsBy`)。通知・スレッド・プロフィールの一覧からは消さない。

### PostList (`ui/component/post/PostList.kt`)
ポストの集合。タイムライン以外 (プロフィールの投稿一覧など) でも使う。

* `PostList(items, modifier, state, contentPadding, isLoadingMore, onLoadMore, callbacks, header, footer, ...)`
* `LazyColumn` + `key = post.id`。末尾付近で `onLoadMore` を呼ぶ。
* データ取得には関与しない (呼び出し側の ViewModel が担当)。
* 末尾付近にいる間は項目数が増えるたびに `onLoadMore` を再度呼ぶ (1 ページが画面に収まる場合も続きを読む)。
* `PagedFeed` の一覧を出すときは `PostFeedList(feed, empty, errorFormat, ...)` (空のときの `ListStatus` 込み。`header` は
  その上に置く。ハッシュタグ・お気に入り等・プロフィールのタブ・検索の投稿のタブ)。ユーザー版の `UserFeedList` と違い PTR は含まない。

### 相対時刻の更新 (`ui/component/time/Now.kt`)
* 一覧の時刻は `postTimeText(at)` (`ui/component/post/PostTime.kt`)。1 週間未満は「3m」等の経過時間、それ以上は日付
  (今年なら `Aug 18` / `8/18`、去年以前は `Apr 10, 2023` / `2023/04/10`)。中身は純粋関数 `relativeTime` (`PostTimeTest`)。
* 相対時刻・投票の残り時間は `LocalNow.current` を現在時刻として計算する (`postTimeText(at)` の中、
  `timeLeft(expiresAt, LocalNow.current)`)。`Instant.now()` を直接使うと時間が経っても表示が進まない。
* `QuasarAppContent` が `rememberTickingNow()` で `NowTickIntervalMillis` (15 秒) ごとに進めて提供する。
  前面 (STARTED) の間だけ進め、前面に戻ったら即更新する。間隔はこの定数で調整する。

### 折りたたみ (`ui/component/layout/`)
* 開閉状態は `rememberExpandedState(key)` (statusId 等のキー付き rememberSaveable) で持ち、CW・長文・ピン留めで共通。
* 「上限を超えたら切ってフェード + 開閉ボタン」は `CollapsibleContent(collapsedMaxHeight, expanded, toggle)` に一本化。
  ボタンは差し替え式で、`ShowMoreToggle` (「Show more >」、CW・長文) と `ChevronToggle` (中央の `>` ボタン、ピン留め)。
* 長文 (`CollapsiblePostText`): PostCard の本文を `LocalDisplaySettings.current.longPostMaxLines` 行 (既定 8) で折りたたむ。
  本文は行の高さ固定 (カスタム絵文字も行の高さに揃えている) なので、N 行 = 行の高さ × N として `CollapsibleContent`
  に渡す。Post 画面の本体 (`PostDetail`) は全文を読む場所なので折りたたまない。
* CW は本文側を丸ごと差し替える (切るのではない) ので `CollapsibleContent` には乗せず、状態とボタンだけ共有する。

### Content Warning / NSFW
* CW (`ContentWarning.kt`): `spoiler_text` があるポストは、本文の位置に警告文 (EmojiText) と、その下に primary 色の
  「Show more >」を出す。タップで本文・投票・リンクプレビュー・引用を展開 (`>` は上向きに回り「Show less」)。
  展開状態は `rememberContentWarningExpanded(post)` (statusId ごとの rememberSaveable)。PostCard / PostDetail / QuotedPost 共通。
* NSFW: `sensitive` のポストのメディアは、初期状態でぼかし (BlurHash があればそれを表示し本体は読み込まない。無ければ
  `Modifier.blur`) + 右上に目アイコン。アイコン (またはぼかし中のメディア自体) のタップで切り替え。状態はメディアごと。
  `sensitive` でないポストでは目アイコンを出さない。CW とは独立 (CW で隠れるのは本文側のみで、メディアは sensitive に従う)。

### ブースト・お気に入り・ブックマーク (`PostAction`)
* ドメイン: `PostActionType` (Boost / Favourite / Bookmark) と `PostAction(type, undo)`。`type.toggleOn(post)` で
  押されたときの状態から「する / 取り消す」を決める (済みなら取り消し)。
* 流れ: `PostCard(onAction)` → `rememberPostActionHandler(perform, confirmation)` (`ui/component/post/PostActionHandler.kt`)
  → `ViewModel.performAction(post, action)` → `PostInteractions.perform` → `PostActionController` (`ui/feed/PostActions.kt`)
  → `StatusRepository.perform`。画面側は `rememberPostActionHandler(viewModel::performAction)`。ViewModel は
  `PostInteractions(scope, statusRepository, tag, update)` を 1 つ持ち、`vote` / `performAction` はそれに渡すだけ (違うのは `update` だけ)。
* **確認モーダルの差し込み口**: `PostActionConfirmation.confirm(post, action): PostAction?`。既定は
  `rememberPostActionConfirmation()` で、設定 (`DeviceSettings.confirmations`) で確認する操作なら `LocalActionConfirmer` のダイアログで
  答えを待ち、`null` で取りやめ (下記「設定」)。操作を変えて返してもよい (将来ブーストの公開範囲を選ばせる等)。
  ViewModel 側は確認の有無を知らない。
* `PostActionController`: 見込みで反映 (`Post.withAction`) → 送信 → 応答の件数・状態で上書き (`Post.withInteractionsOf`)、
  失敗なら巻き戻し (`withAction(action.inverse())`) + `onError`。同じポスト・同じ種類が送信中の間は次の操作を無視する。
  反映は `statusId` 一致で、ブーストの外側・引用先も含めて、ViewModel が持つ全一覧 (全カラム + 通知、ピン留め、スレッド全体) に当てる。
  `withAction` は既にその状態なら何もしない (重ねても件数がずれない)。テストは `PostActionTest` / `PostActionControllerTest`。
* `reblog` の応答はブースト自体の Status (中身は `reblog`) だが、`toDomain` で中身の件数・状態が取り出される。
* フォロワー限定・ダイレクトのポストはブーストボタンをグレーアウトする (`PostVisibility.boostable`。既にブースト済みなら
  取り消しのため押せる)。自分のフォロワー限定ポストはサーバ上はブーストできるが、ログイン中のアカウントをまだ持っていない
  ので一律に不可としている。
* 失敗時の UI 通知 (スナックバー等) は無い (ログのみ)。
* 押下時のアニメーション: 押している間の縮小・オン時の弾み (motionScheme の spring)、件数の上下スライド、オン時に
  アイコンの後ろから粒が散る `Modifier.actionBurst` (`ActionBurst.kt`、clip より外側で描く)。

### PollView (`ui/component/poll/PollView.kt`)
* `PollView(poll, modifier, onVote: (suspend (List<Int>) -> Boolean)?)`。`PostCard` / `PostDetail` が本文の直後に置く。
* 結果表示: 終了済み・投票済み・`onVote == null` (引用内・ギャラリー) のとき。割合バー (最多得票は primaryContainer +
  太字、0% でも細いバーを出す)・右端に割合 (10% 未満は小数 1 桁)・自分の選択にチェック。複数選択の分母は voters_count。
* 投票: 枠線のピル型ボタンを中央寄せで並べる。最小のタッチ領域 (48dp) の上下の余白は外し、結果と同じ 40dp の行・間隔にしている。単一選択はタップで即投票、複数選択はトグルで選んで「Vote」。
  投票中はボタン無効、失敗時はエラー文言。
* フッタ: 「N votes · 6 days left」/「Final results」(複数選択は「N people」)。
* 投票処理は ViewModel の `suspend fun vote(post, choices)` (`PostInteractions.vote` → `ui/feed/PollVoting.kt` の `submitVote`)。
  viewModelScope 上で実行し、成功したら `Post.withPoll()` で各一覧 (引用先含む) の該当投票を差し替える。
  画面側は `PostCallbacks(onVote = viewModel::vote, ...)` で渡す。

### QuotedPost (`ui/component/post/QuotedPost.kt`)
* 角丸の OutlinedCard に、小さいアイコン (20dp) + 表示名 + @acct · 時刻 / 本文 / 投票 (結果のみ) / メディア (0.75 倍の高さ)。
  タップで引用元のポスト詳細を開く。カード (リンクプレビュー) とアクション行は出さない。
* 本文側 (ヘッダ・本文・投票) の高さは呼び出し側の `mediaHeight` (添付画像と同じ高さ) を上限とし、超える分は
  下端フェードで切る。メディアはこの上限とは独立して、本文の下に常に全体を表示する。
* 引用の引用はさらに入れ子にせず、引用符のアイコン +「Quoted another post」の primary 色のリンク風の 1 行 (`NestedQuote`。
  灰色の面のプレースホルダは押せなさそうに見えるので使わない)。API も中身を返さない: 引用先の `quote` は ShallowQuote
  (`state` と `quoted_status_id` だけ)。accepted なら存在するので `Quote.postId` で `onPostClick` する (開いた先では
  トップレベルなので中身付きで返る)。表示できない状態 (deleted・blocked 等) の入れ子は何も出さない。
* 表示不可 (pending / deleted / blocked / muted / その他) は状態に応じた文言のプレースホルダ。
* 本文の引用フォールバック「RE: <リンク>」は `simplifyMastodonHtml` で除去する
  (Mastodon は `<p class="quote-inline">`、Misskey 由来は `<br><br><span class="quote-inline">`)。

### LinkPreviewCard (`ui/component/card/LinkPreviewCard.kt`)
* `LinkPreviewCard(card: PreviewCard, modifier, onClick: ((PreviewCard) -> Unit)? = null)`
* `OutlinedCard` で、左に画像 (あれば。BlurHash プレースホルダ付き)、右にホスト名・タイトル・説明文。
* `onClick` 未指定時は `LocalUriHandler` でリンク先を開く。

### MediaAttachments / MediaAttachmentItem (`ui/component/media/MediaAttachments.kt`)
* `MediaAttachments(attachments, height: Dp, modifier, onClick)` が `MediaAttachmentItem` を横に並べる。
* 全アイテムを `height` に揃え、幅は `height * アスペクト比`。合計幅が収まらない場合は `horizontalScroll`。
* まだスクロールできる側の端はフェードさせる。強さは残りのスクロール量から描画時に決める (コンポジションでは読まない)。
  タップ時の各メディアの位置は `onPlaced` の座標系を持っておきタップ時に求める (`onGloballyPositioned` はスクロールの毎フレーム呼ばれる)。
  汎用の `Modifier.horizontalFadingEdges` (`ui/component/modifier/FadingEdges.kt`) を使い、スクロール Modifier より外側に付ける。
* アスペクト比不明時は 1:1、極端な比率は 1/3〜3 に丸めて Crop 表示する。
* 種別ごとの表示: video=再生アイコン、gifv=「GIF」ラベル、audio=プレビューが無ければ音声アイコン。
* プレースホルダ/エラー時は BlurHash (`rememberBlurHashPainter`) を使う。
* タップ: メディアのタップはメディアビューア (unknown もビューアで種類を調べ、分からなければそこからブラウザ。[docs/media-viewer.md](docs/media-viewer.md))。video / gifv / audio は**中央の再生ボタンだけ**
  その場でミュート再生 (`LocalInlinePlayback`。**自動再生はしない**。帯域の細いサーバが多いため)、再生中のタップで再生位置ごとビューアへ。
  呼び出し側へは `onMediaClick: (MediaClick) -> Unit` (ポスト + メディア + 再生位置 + 一覧での各メディアの位置) で伝え、
  `Navigator.openMedia` に渡す。位置はビューアを上下スワイプで閉じるときに縮んで戻る先。
* 再生・ビューアの詳細は [docs/media-viewer.md](docs/media-viewer.md)。
* `sensitive` (閲覧注意) のぼかしと目アイコンは「Content Warning / NSFW」を参照。

## 画面

* **画面遷移** (`ui/navigation/`): Activity は MainActivity 1 つ (共有の `ShareActivity` を除く。下記「他アプリからの共有」) で、画面の行き来は Navigation 3 (`QuasarNavHost` の `NavDisplay`)。
  計画と経緯は [docs/navigation3-migration.md](docs/navigation3-migration.md)。
  * 画面のキーは `Route` (`@Serializable`。引数は開き直すのに要る最小限 = ID 等。`rememberNavBackStack` がプロセスの再生成でも
    復元する)。画面からは `Navigator` (`openProfile` / `openPost` / `openMedia` 等、`LocalNavigator`) で遷移する。
    各画面 (`ProfileScreen` 等) はコールバックで遷移を受け、`QuasarNavHost` が `Navigator` から組み立てる。
  * ViewModel は画面 (エントリ) ごと (`rememberViewModelStoreNavEntryDecorator`)。下に積まれた画面はコンポジションから外れる
    (状態は `rememberSaveable` で残る)。`LaunchedEffect` / `repeatOnLifecycle` で動くもの (ストリーミング・インライン再生) は、
    別の画面を開くと止まり、戻ると再開する。
  * 使っているアカウントが変わったら (ログイン・切り替え・ログアウト) `QuasarNavHost` ごと作り直す (上記「アカウントの依存」の
    `AccountScope`)。ログイン中は `[Timeline]`、ログアウト中は `[Login]` から始まる。`Login` 以外の画面は
    ログイン中だけ描く (`WithSession`。使っているアカウントの `AccountUiContext` を渡す)。書きかけの投稿 (`DraftStore`) は
    `QuasarNavHost` がアカウントごとに開く。
  * 遷移は横スライド (`Transitions.kt`、AOSP の設定画面と同じ)。メディアビューアだけは `OverlaySceneStrategy` で
    下の画面に重ね、出入りは自分で描く。
  * **詳細のパネル** (`DetailPanel.kt`、計画・経緯は [docs/tablet-layout.md](docs/tablet-layout.md)): タイムラインが 2 カラムの間は、
    ポスト・プロフィール等 (`DetailPanelSceneStrategy.panel()` の印。`NavKey.opensInPanel` と揃える) をタイムラインの上に浮かぶ
    右半分の角丸カードで開く。どの画面もこの Scene で描き、キーは下地の画面のキー (パネルを積んでも NavDisplay の遷移が起きない)。
    出入り・中の切り替え・予測型「戻る」はカードが描き、閉じる・戻るはアニメーションの後にバックスタックから外す
    (`Navigator.back()` もパネルを通る)。パネルの最初の画面の戻るボタンは ✕ (`LocalBackClosesPanel`)。
    `OverlayScene` にしないこと: NavDisplay は重ねる Scene をキーで 1 つにまとめて最初のものを描き続けるので、中身が替わらない。
  * 予測型「戻る」も同じ向きのスライドだが、指で引いている間は引いた量に対して log で伸び、幅いっぱい引いても
    `PredictiveBackSettings.maxDragFraction` (既定 20%) までしかずれない。離すと残りを抜ける (`PredictiveBackDamping.kt`)。
    * NavDisplay は引いた量をそのまま遷移の進み具合として seek し、離した後は同じ遷移の残りを等速で再生するだけ
      (Nav3 1.2.0 のソースで確認。ドキュメントには無い)。なので遷移 (`predictivePopTransition`) は直線にし、引いている間だけ
      NavEntryDecorator で各画面に補正の translationX を足して、離したら NavDisplay と同じ時間で 0 に戻す。
    * 指を戻すとき (取り消そうとするとき) は log を逆にたどらず、一番引いたときのずれから指の距離 (`NavigationEvent.touchX`) に
      比例して戻す (`BackDragTracker`)。log は引き始めほど急なので、たどると少し戻しただけで元の位置まですっと戻っていた。
      詳細のパネルも同じ。
    * 引いている間の補正は、届いた進み具合ではなく遷移が実際に表示している位置 (エントリの
      `LocalNavAnimatedContentScope` の `transition.playTimeNanos / totalDurationNanos`) から描くときに求める。NavDisplay は
      進み具合を composition で読んで `LaunchedEffect` で seek するので 1 フレームほど遅れ、届いた値で補正すると進み具合が
      大きく変わったとき (指を戻したとき) に 1 フレームだけ跳ねていた。
    * 補正は NavDisplay がジェスチャを受けているとき (dispatcher の `history` の今の情報が `SceneInfo`) だけ。画面の中の
      `NavigationBackHandler` (下記) が受けたジェスチャには効かない。
    * **Nav3 を上げたら、引いている間・離した後・取り消しの動きを実機で確かめる**。
  * 画面の中の `NavigationBackHandler` (投稿の破棄確認・クイック投稿バーのフル画面・ビューア) は `NavDisplay` より先に「戻る」を受ける。
* **Profile** (`Route.Profile(accountId)`)。
  * X のプロフィールを参考にした構成: ヘッダ画像 + 半分重なるアイコン (UserIcon, 88dp) / 表示名 (EmojiText) +
    鍵・bot バッジ / `@username@domain` / bio (EmojiText, HTML) / フィールド / 登録日 / 投稿・フォロー・フォロワー数。
  * フィールドは角丸の面に key: value で並べ、`verified_at` があるものは tertiary 色 + 認証アイコン。
  * 件数は 1 万以上で短縮表記 (`CompactDecimalFormat`)。
  * ヘッダ部分は `PostList` の `header` スロットに入れ、投稿一覧と 1 本の LazyColumn にする。
    ヘッダが画面外に出るとトップバーに表示名と投稿数を出す。
  * フィールドの認証アイコン枠は常に確保し、認証有無で key/value の列位置がずれないようにする。
  * **ピン留めポスト**: `GET /api/v1/accounts/:id/statuses?pinned=true`。サーバによっては多いので 20 件で打ち切る
    (`AccountRepository.MaxPinnedPosts`)。ヘッダ直下に `PinnedPosts` として 1 つの LazyColumn アイテムで置く
    (通常一覧にも同じポストが含まれうるため、キー衝突を避ける)。セクション見出しは置かず、各ポストに
    `PostCard(pinned = true)` で小さな Pinned ラベル (12dp アイコン + labelSmall) を付ける。画面高の 30% を超える場合は `CollapsibleContent`
    で折りたたみ、下端フェード + `>` (下向き、展開時は上向き) ボタンで展開する。
  * **自分がフォローしている人のうちのフォロワー** ("followers you follow"): `GET /api/v1/accounts/familiar_followers?id[]=:id`
    統計行の下に、重ねたアイコン最大 3 つ + 「Followed by A, B, and N others you follow」。
  * ピン留め・フォロワー情報は補助情報 (`ProfileExtras`) 扱いで、取得失敗時はログのみで非表示にする。
  * **フォローボタン** (`ProfileActionButton`): ヘッダ画像の下・アイコンの右 (X と同じ位置) に置く。関係の取得前 / 失敗は
    出さない。自分 (`fetchMe` の ID と一致) なら「Edit profile」(下記「プロフィールの編集」)。他人は
    `Relationship.followState` (Relationship エンティティの `following` / `requested` / `blocking` / `blocked_by`) で決める:
    * NotFollowing: Follow (塗り)。相手からフォローされていれば Follow back、**鍵アカウントなら Request to follow** (リクエスト送信)。
    * Requested (リクエスト送信済み・承認待ち。リモートの応答待ちでも立つ): Pending (枠線。日本語は「保留中」)。押すとリクエストの取り下げ (`unfollow`)。
    * Following: Following (枠線)。押すと解除。
    * Blocking: Unblock (error 色の塗り + onError の文字で目立たせる。確認なし)。
    * BlockedBy: 押せない「Blocked」(グレーアウトではなく、error 色の枠線と文字)。サーバは投稿・ピン留め・
      フォロー一覧を空で返すので、投稿一覧 (Posts / Media) の空の表示も「No posts yet」ではなく
      「You can't see @acct's posts because you're blocked」(`profile_blocked_by_posts`) にする (`ProfileTabPage(blockedBy)`)。
      ヘッダ (bio・統計・followers you follow) はそのまま出る。
    フォロー・リクエスト送信・解除・取り下げはどれも `ConfirmDialog` で確認してから `ProfileViewModel.setFollowing`。
    成功したら応答の関係で置き換え (鍵アカウントへの follow は `requested = true` で返る)、フォロワー数を手元で ±1。失敗はログのみで元に戻す。
  * **引っ越し済みのアカウント** (`Account.moved` → `Profile.movedTo`): ヘッダ画像の上に「Moved to:」(引っ越し先:) と、その下に
    ↳ (`SubdirectoryArrowRight`) + 引っ越し先のアイコン・表示名・@acct の行 (`MovedTo`)。行全体のタップで引っ越し先のプロフィール (`onUserClick`)。フォローボタンは
    NotFollowing なら押せない Follow (フォロー中・リクエスト中なら解除・取り下げはできる)。フォロー / フォロワー一覧はそのまま開ける。
  * **メニュー** (`ProfileMenu`): トップバーの右端の︙。戻るボタンと同じ `OverlayBarIconButton` (`OverlayDetailScaffold(actions = ...)`。
    ヘッダ画像の上では丸い下地を敷き、バーが不透明になるにつれて普通のアイコンになる)。メニューはポストと同じ下からのシート
    (`ActionMenu`)。ブラウザで開く / リモートなら所属サーバで開く (`Account.url`) /
    他人ならミュート・ブロック・ブーストの非表示 (フォロー中のみ) (ラベルは「ブロック」等の短い形、`AccountActionMenuItems(named = false)`)。
    `ProfileViewModel.performAccountAction` が応答の関係で置き換える (ブロックでフォローが切れたらフォロワー数を手元で -1)。
  * @acct の横に相手 → 自分の関係のラベル: `followed_by` なら「Follows you」。
  * **相手からのフォローリクエスト** (`requested_by`、Mastodon 4.1+): 統計の下に `FollowRequestCard` (`OutlinedCard` に
    「**名前** has requested to follow you」+ Expressive の `ButtonGroup` で承認 (`Button`) / 拒否 (`OutlinedButton`)、どちらも
    `ButtonDefaults.shapes()`。ボタンは `FollowRequestButtons` で、フォローリクエストの一覧は `compact` = アイコンだけ)。送信中は押した方のアイコンを `LoadingIndicator` にし、もう片方を無効にする。拒否は設定
    (`ConfirmTarget.RejectFollowRequest`、既定でオン) で確認する。`ProfileViewModel.answerFollowRequest` が応答の関係で置き換え、
    承認なら相手のフォロー数を手元で +1。カードは `AnimatedVisibility` (motionScheme) で閉じ、フォローボタンは「Follow back」等に変わる。
    失敗はログのみで、ボタンが押せる状態に戻る。follow_request の通知のタップはこれまでどおりプロフィール。
    フォローリクエストの一覧はドロワーから (`Route.FollowRequests`)。
  * **構成**: `CollapsingHeaderLayout` で 上からヘッダ (`ProfileHeader`) / タブ (`ConnectedTabRow`) / `HorizontalPager`
    (タブごとの `PostList`、それぞれ別の LazyListState)。一覧を上へスクロールするとまずヘッダが畳まれ (nested scroll の
    pre-scroll)、タブは上端に残る。下へは一覧が先頭に着いてからヘッダが開き、開き切った余りが pull-to-refresh へ回る。
    ヘッダ自体の上でのドラッグも同じ扱い (`scrollable` で拾って nested scroll に流す)。
    一覧はタブの裏から描き (`pinnedOverlapsContent = true`、一覧の先頭にタブの高さ分の余白)、タブの背景は Haze のぼかし
    (ページャが `hazeSource`、`backgroundColor` 必須は他と同様)。表示中のページの一覧が先頭から動いていない間は不透明な
    surface を重ねて今までどおりに見せ、スクロールしたらそれを消してぼかしにする。トップバーは不透明のまま。ヘッダが畳まれ切ったらトップバーに名前
    (`DetailScaffold(titleRevealed = ...)`)。ヘッダの畳み具合は両タブで共有し、タブごとのスクロール位置とは同期しない (X と同じ)。
  * **タブ** (Posts / Media / Favourites / Bookmarks): ボタンでも左右スワイプでも切り替わる (`pagerState.targetPage` を `selectTab` に渡す)。
    表示中のタブをもう一度押すとその一覧を先頭へ (`scrollToTop`)。ヘッダは開かない (畳み具合は nested scroll でしか
    動かず、プログラムからのスクロールは届かない。開くなら `CollapsingHeaderState.offset` を別に 0 へ動かす)。Media は
    `only_media=true` で絞り込んだポストの一覧 (別の `PostFeed`。初めて開いたときに読む) を同じ `PostList` で出すだけ。
    ピン留めは Posts のみ。投票・ブースト等の反映は全タブの一覧に当てる。
    Favourites / Bookmarks は**自分のプロフィールだけ** (`ProfileTab.ownOnly`・`ProfileScreenState.tabs`。`fetchMe` で自分と
    分かってから右端に足す) で、`GET /api/v1/favourites` / `bookmarks` を `PostFeed.linked` (`max_id` はお気に入り・
    ブックマークの ID なので Link ヘッダの次ページ) で読む。ここで外しても一覧からは消さない (Mastodon Web と同じ)。
  * フォロー数・フォロワー数のタップで `openFollowList(accountId, tab)`。
  * アイコン・ヘッダ画像のタップでメディアビューア (`openMediaViewer(MediaViewerArgs.singleImage(...))`、1 枚ずつで左右スワイプ無し)。
    ID は合成 (`avatar:<id>` / `header:<id>`)、読み込み中は static の URL を出す。開く前にピン留めポストのインライン再生を止める。
  * **プロフィールの編集** (自分のプロフィールの「Edit profile」): 編集画面 (`ProfileEditScreen`) をプロフィール画面の上に
    下から重ねる (`ProfileContent` の中の `AnimatedVisibility`。Route は作らず `ProfileViewModel` を共有。投稿画面と同じ形)。
    * 普通の `Scaffold` (トップバーは ✕ /「Edit profile」/ 保存)。プロフィール画面のようにヘッダ画像をステータスバーの裏まで
      描かない (読みにくいため)。中身は `verticalScroll` で、`contentWindowInsets = safeDrawing` でキーボードを避ける。
    * 上からヘッダ画像 (3:1) + 半分重なるアイコン (プロフィールと同じ並び。暗い膜 + 写真のアイコン `ImageEditOverlay`、タップで
      Photo Picker (`PickVisualMedia`、画像のみ)。選んだものは送る前に `LocalImage` で差し替えて見せる) / 表示名 / 自己紹介 /
      カスタムフィールド / 保存の失敗 (サーバの文言)。入力欄 (`ProfileTextField`) は 16dp の角丸、カスタム絵文字の補完・強調は
      投稿欄の部品。入力欄は自分ではカーソルの行しか見せないので、欄・文字数・候補まで `bringIntoView` する。
    * カスタムフィールド (文言は公式 Web の新しい編集画面 `account_edit.*` に合わせ、日本語は未訳なので見出しは直訳の
      「カスタムフィールド」、ほかは旧設定画面の「ラベル」「内容」) は、表示と同じ見た目の行を項目ごとに独立した 28dp の
      角丸の面 (`shapes.extraLarge`) にして並べ、右端の編集ボタンでその行だけを入力欄にする (`FieldEditorRow`。開けるのは
      1 つ、ボタンは完了に替わる。`ProfileEditor.editingFieldKey`)。さらに右に削除 (error 色)。「Add field」は空の行を足して
      そのまま開く。名前も値も空のまま閉じたら除く。開いたら行ごとキーボードの上に出す。
    * 原文は HTML の表示用ではなく `verify_credentials` の `source` (3.5 も返す) を、編集を始めるたびに取り直す
      (`AccountRepository.fetchProfileSource`。取得中は Edit profile のボタンに LoadingIndicator、失敗は Toast)。入力は
      `ProfileEditor` (TextFieldState。ViewModel が持つ。プロセスが終わると消える)。
    * 上限は `configuration.accounts` (4.x の途中から。表示名 40 等) → 無ければ Mastodon の既定 (表示名 30 / 自己紹介 500 /
      フィールド 4・各 255)。数え方はサーバに合わせ、表示名はコードポイント、自己紹介は投稿と同じ (URL 23 文字)、フィールドは
      書記素 (`ProfileEdit.kt`、`ProfileEditTest`)。超えたら保存できない。
    * 保存は `update_credentials` (`toUpdateCredentialsParams`、`ProfileMappersTest`)。フィールドは送ったもので丸ごと置き換わり、
      送らなければ変わらないので、全部消したときは空のものを 1 つ送る (3.5 / 4.8 で確認)。変更が無ければ送らずに閉じる。
      成功したら応答で表示を置き換え、投稿の一覧を読み直す。ログイン中のアカウント (`AccountRepository.myAccount`) にも流れ、
      タイムラインのヘッダ・投稿欄のアイコンが追従する。
    * 変更があれば ✕ /「戻る」で破棄の確認。保存の送信中は入力も閉じるのもできない。
    * 画像は上限 (2MB) を超える・受け付けない形式なら送る前に作り直す (下記「画像の作り直し」。プロフィールは設定に関わらず常に)。
    * 未実装: 鍵・bot・`hide_collections` 等のスイッチ、画像の削除 (`DELETE /api/v1/profile/avatar`)、画像の切り抜き、
      画像の代替テキスト、フィールドの並べ替え、featured tags。
  * 未実装: 返信のタブ、familiar followers の一覧画面。
* **ハッシュタグ** (`Route.Hashtag(name)`、`#` 無しの名前)。
  `GET /api/v1/timelines/tag/:hashtag` (max_id ページング、`TimelineRepository.fetchHashtag`) を `PostFeed` で読み、
  `DetailScaffold` (タイトル `#名前`、PTR) + `PostList`。ストリーミングは受けない。返信はプロフィールと同じく投稿画面 (`Route.Composer`)。
  同じタグのタップでは遷移しない。未実装: タグのフォロー (`POST /api/v1/tags/:id/follow`)・利用状況 (`history`)、
  複数タグ (`any[]` / `all[]`)、`local` / `only_media` の絞り込み。
* **フォロー / フォロワー一覧** (`Route.FollowList(accountId, tab)`)。
  トップバー (表示名 + @acct) の下に `ConnectedTabRow` (Following / Followers) + `HorizontalPager` (スワイプでも切り替え)。
  各タブは開いたときに読み込み、PTR と追加読み込みあり。行は `UserList` (アイコン / 名前 / @acct / bio 3 行)。タップでプロフィール。
  一覧を隠しているアカウント (`hide_collections`) は空で返るので「Nothing to show」。行ごとのフォローボタンは未実装 (`trailing` スロットのみ)。
  * 注: API の Profile エンティティ (`/api/v1/profile`) はログイン中ユーザー自身の編集用 (raw な値) で、
    他人のプロフィール表示には Account を使う。ドメインの `Profile` は表示用で、API の Profile とは別物。
* **Post** (`Route.Post(statusId)`、ブーストなら中身の ID)。
  * 構成: 祖先 (古い順、PostCard をアイコン位置の縦線で連結) / 本体 (`PostDetail`) / リプライ一覧。
    初回表示時は本体ポストまでスクロールする。
  * `PostDetail`: PostCard の全要素 + 大きめの本文・メディア高さ 240dp + 詳細日時 + 区切り線付きアクション行。
    詳細日時は `yyyy MM/dd HH:mm:ss` (システム設定が 12 時間なら `yyyy MM/dd h:mm:ss a`)。
    日時の隣に投稿アプリ (`Status.application`) を「日時 · アプリ名」で出し、`website` があればリンクにする。
    application は他サーバからのポストでは返らないため、表示されるのは主にローカルユーザーのポスト。
    編集されたポスト (`Post.editedAt`) はさらに「 · Edited」(編集済み) を続ける (アプリが無ければ日時の直後)。
  * **編集履歴** (Mastodon Web のスマホの形): 「Edited」(primary 色のリンク、`PostDetail(onEditedClick)`) で版の一覧のシート
    (`PostHistoryMenu`。ポストのメニューと同じ `ActionMenu`。見出し「N 回編集」、新しい順に「(鉛筆) **編集** <日時>」/「(鉛筆) **Edited** <日時>」、最後が「(post_add) 作成」。種類の欄は広い方の幅に揃え、日時の位置を揃える。名前は出さない)。
    開くたびに `/history` を取り直す (`PostViewModel.showHistory`、取得中は LoadingIndicator)。版を選ぶと版の画面
    (`Route.PostHistory(statusId, index)`、`Navigator.openPostHistory`。詳細のパネルでも開く): `HorizontalPager` で版を左右に送る
    (左が古い。トップバーの ‹ › と「2 / 4」)。各版は投稿者の行 (`PostDetailAuthor`) / `PostBody(fixed = true, extras = false)`
    (見比べるので CW は開いたまま・長文も折りたたまない・訳さない) / 投票の選択肢 (件数は返らないので文言だけの枠線のピル) /
    「日時 · 編集 / 作成」。版を `Post` にするのは `PostVersion.asPost` (`statusId` は版ごとに `<id>#<番号>`、開閉の状態を分けるため)。
    版の一覧はシートで取ったもの (`cachedHistory`) を使い、無ければ (プロセスの再生成等) 取り直す。
    * **差分の色付け** (2 つ目以降の版。1 つ前の版と比べる): 本文・CW は単語単位で足された所 (緑の背景) と消された所 (赤の背景 +
      取り消し線) を 1 つの文に両方出す (`EmojiText(diffFrom = 前の版)` → `AnnotatedString.withDiffFrom`。`fromHtml` の後・絵文字の
      置き換えの前に書き込むので、リンク・絵文字はそのまま)。投票の選択肢は、選択肢ごと足された / 消されたものはピルより一回り (左右 6dp・上下 4dp) 大きい
      四角形 (本文の差分と揃えて角は丸めない)を差分の色で後ろに敷き (`diffBackdrop`。描くだけで高さは変えない)、同じ位置で文言だけ変わったもの
      (`diffList(pairChanges = true)` の `Changed`) はピルはそのままで文言に本文と同じ差分。投票ごと足された / 外された版は欄全体に同じ形の四角形。添付は ID で比べ、足された / 外されたものの左上に ＋ / － の印
      (`MediaAttachments(overlay)`)。外された添付・選択肢・CW も元の位置に出す。CW ごと足された / 外された版は警告文だけでなく警告のアイコンまで塗る。
    * 差分は純粋関数 `diffText` / `diffList` (`domain/model/VersionDiff.kt`、`VersionDiffTest`)。単語の区切りは
      `java.text.BreakIterator` (Android では ICU で日本語も辞書で区切る。JVM のテストでは区切り方が違うので、テストは英語か
      区切りに依らない性質で書く)。`:shortcode:` は 1 単位。変わった所に挟まれた短い一致 (空白を除いて 2 文字以下) は変わった所に
      含め、変わった所は「消された分 → 足された分」の 1 組にまとめる。
    * 色は `extendedColors.diffAdded` / `diffRemoved` (`textDiffStyles()`)。カスタム絵文字 (inline content) には背景が付かないので、
      足された・消された絵文字は色で見分けられない。
  * リプライ (`ReplyList.kt`): ツリーにはせず、API (`descendants`) の順のまま一列に並べる。インデント・折りたたみは無し。
    直前の行へのリプライが続く場合はアイコン位置の縦線で繋ぎ (X と同様)、繋がらない行の間は区切り線。
  * トップバーは「Post」、本体が画面外に出ると投稿者名 + `@acct` に切り替わる。
  * 本体のアクション行は `reactionDetail = true`。件数のタップで **リアクションしたユーザーの一覧** (`Route.PostReactions(statusId, tab)`、
    `Navigator.openPostReactions`): トップバー「Reactions」の下に `ConnectedTabRow` (Boosts / Favourites) + `HorizontalPager`。
    中身はフォロー一覧と同じ `UserFeedList` (各タブは開いたときに読む、PTR・追加読み込みあり)。タップでプロフィール。
    画面は `PostReactionsScreen` (ViewModel を持つ) → `PostReactionsContent` (状態とコールバックだけ。ギャラリーからも使う)。
  * **自分のポストの編集・削除**: ポストのメニュー (`PostMenu`) は、自分のポスト (`AccountActions.myAccountId` = `fetchMe` の ID、
    まだなら関係の読み込みの `AccountMenuTarget.Me`) なら、**どの画面 (タイムライン・プロフィール・ハッシュタグ・通知・詳細) でも**
    編集 / 削除して再編集 / error 色の削除 + ブラウザで開く・本文をコピーを出す。口は `LocalOwnPostActions` (`ui/component/post/OwnPostActions.kt`、
    `QuasarNavHost` が `AccountUiContext.postEditStore` (`PostEditStore` が実装) を提供。無い所では出さない。ギャラリーは押すと Toast を出すだけの `GalleryOwnPostActions`)。中身はアカウントごとに 1 つの
    `PostEditStore` (`AccountUiContext.postEditStore`、`ui/composer/`)。準備・削除の最中は︙が読み込み中になる。
    * 編集: `PostEditStore.edit` が原文 (`/source`) を取り、編集用の `ComposerSession` (`EditTarget`、`AccountUiContext.composerSession`)
      を作る。**`DraftStore` の下書きとは別**で、`QuasarNavHost` が全画面の上に `PostEditorHost` で `ComposerScreen` を下から重ねる。中身は純粋関数 `editDraftOf`
      (`PostEditTest`): 添付は投稿済みのメディアを Uploaded 扱い、投票の期間は残り時間に最も近い選択肢 (編集で数え直しになる)。
      公開範囲は変えられない (`Composer(visibilityEditable = false)`)。送信は Save (`toEditFormParams`、`DraftMappersTest`)、
      保存できたら閉じる。× / 戻るは変更があれば破棄の確認 (`ComposerSession.hasChanges`)。
      投稿済みのメディアは `PUT /api/v1/media/:id` で変えられないので、編集中の代替テキストは編集の送信でまとめて送る。
    * **削除して再編集** (Mastodon Web の「削除して下書きに戻す」に当たるが、Web と違い**選んだ時点では消さない**。名前も変えている):
      `PostEditStore.redraft` が編集と同じ投稿欄を開き (`EditTarget.redraft` = `RedraftContext`。`ComposerSession.isRedrafting`。
      `isEditing` はその場の編集だけ)、「投稿」で確認 (`ConfirmTarget.RedraftPost`、既定でオン) してから送る。新しいポストなので、
      公開範囲も変えられ、返信先・引用先も引き継ぐ (`ComposerState.restoreContext`。返信ボタンと違い本文等を書き換えない)。開くときに
      取り直し、消された・引用できなくなったものは外してスナックバーで知らせる (そのまま送ると、元のポストを消した後で断られるため)。
      * 送信は `RedraftSubmission` (`ui/composer/`、`RedraftSubmissionTest`): 元のポストを消す → 引き継ぐ添付が外れるのを待つ → 変えた代替
        テキストを `PUT /api/v1/media/:id` → 投稿。投稿済みのメディアは元のポストを消すまで新しいポストに付けられず、外れるのは削除の応答の
        後の裏の処理 (`RemovalWorker`)。**外れる前に投稿すると 4.3 以降は 422、3.5 は添付の無いポストが黙って投稿される**ので、
        `GET /api/v1/media/:id` (付いている間は 404) が通るまで待つ (最大およそ 40 秒。通報されたポストは消しても外れないことがある)。
      * 途中で失敗したら投稿欄は残り、もう一度「投稿」を押すと続きから (消し終えていれば消さない。確認も普通の投稿の `ConfirmTarget.Post`)。
        文言は段階ごと (`SendStage`)。元のポストを消した後は中身がこの投稿欄にしか無いので、閉じるときは必ず破棄の確認を出す。
        プロセスが終わると失われる (下書きの永続化は TODO)。
      * 新しいポストは `StatusRepository.redrafts` に流れ、ポスト画面が返信ならスレッドに足す (元のポストの削除は下の `postChanges`)。
    * 削除: 確認 (`ConfirmTarget.DeletePost`、`PostMenu` が行う) の後 `PostEditStore.delete`。
    * 結果は `StatusRepository.postChanges` (`PostChange.Edited` / `Deleted`) に流れ、各 ViewModel が一覧に当てる
      (`PostFeed.applyChange` / `List<Post>.withPostChange`。編集は差し替え、削除はブーストごと除く。通知は中のポストの差し替えのみ)。
      ポスト画面は本体が消えたら画面を閉じる。
    * 失敗は Toast (`PostEditorHost`)。
* **DetailScaffold** (`ui/component/scaffold/`): Profile と Post で共通の骨組み。戻る付き TopAppBar、
  pull-to-refresh、`revealTitleAfterIndex` 番目のアイテムが画面外に出たら `title` / `subtitle` → `revealedTitle` /
  `revealedSubtitle` に切り替え。2 段のタイトルは M3 の `TopAppBar(title, subtitle)` で出す (自前の `Column` で組まない)。
  補助として `DetailTitleName` (タイトルの欄に出す表示名。絵文字入り・1 行で省略)、`DetailLoading`、`DetailMessage` を持つ。
* 遷移: `PostCard` のアイコン・表示名 (+ screenName)・「〜 boosted」ラベルのタップで `onUserClick`。
  タイムラインとプロフィールの両方から `openProfile` する (プロフィール中の本人の投稿からは遷移しない)。
  ポスト本体のタップ (`onPostClick`) はタイムライン・プロフィール (ピン留め含む)・ポスト詳細から `openPost` する。
* 既知の挙動: Compose はテキスト内リンクのタッチ判定を最小 48dp に広げるため、本文先頭のリンクの直上
  (投稿者行・時刻) をタップするとリンクが開くことがある。
* **メディアビューア** (`Route.MediaViewer(MediaViewerArgs)`、`Navigator.openMedia(MediaClick)`)。下の画面に重ねて出す (`OverlaySceneStrategy`)。
  同じポストのメディアを左右スワイプ、上下スワイプ (ゴムのように引っかかり、離すと一覧の元の位置へ縮んで戻る。下の画面が透ける)、
  右上メニュー (保存・ブラウザで開く。保存は DownloadManager で `Pictures/Quasar/` 等へ、権限なし)。video / gifv / audio は Media3 で再生し、ダブルタップ ±10 秒・シークバー・「現在 / 全体」・ミュート。
  設計・PiP への準備・注意点は [docs/media-viewer.md](docs/media-viewer.md)。

* **Login** (`LoginScreen`、`data/auth/`): サーバを入力 → OAuth の認可コード + PKCE (S256)。
  * `OAuthLogin.begin` が `POST /api/v1/apps` (client_name `Quasar`、scope `read write push`。push は Web Push 対応時に
    再ログインを求めないため) で登録し、認可画面の URL を返す。画面が Custom Tabs (`androidx.browser`) で開く。
  * 戻り先は `OAuthConfig.RedirectUri` = `es.aria-on-the-planet.quasar://oauth` (manifest の MainActivity の intent-filter と
    合わせる。スキームに `_` は使えないので `-`)。MainActivity は `singleTask` で、Custom Tab の上に重ならず `onNewIntent`
    で受けて `OAuthLogin.handleRedirect` に渡す (起動時は `savedInstanceState == null` のときだけ)。
  * 途中の状態 (`PendingAuthorization`: クライアント・code_verifier・state) は `SecureStorage` に保存し、ブラウザにいる間に
    プロセスが終わっても続けられる。戻りを受けた時点で消す (コードは 1 回しか使えない)。進行中のものが無い戻りは無視する。
    state の不一致は `InvalidResponse`。URI の解釈・認可 URL の組み立ては純粋関数 (`OAuth.kt`、`OAuthTest`)。
  * トークンを得たら `verify_credentials` でアカウント (ID・表示用の情報) を確かめて `AccountStore.addLogin` (使うアカウントになる)。
    **確かめられなければログインを失敗にする** (得たトークンは無効化を試みる)。ログインで足すアカウントは必ず ID を持つ。
    同じアカウント (サーバ + `accountId`) が既にあれば足さずにトークン・クライアントを差し替え、古いトークンは無効化する
    (キーは同じで、依存は作り直す)。
  * **同じアカウントを 2 つ保存しない・保存しているアカウントを自動では除かない** (除くと設定も消える。除くのはログアウトだけ):
    `addLogin` の前に、同じサーバの ID の無いアカウント (以前の保存から移したもの。`StoredAccounts.withoutIdOn`) の ID を
    それぞれのトークンで `verify_credentials` を呼んで埋める (`OAuthLogin.resolveMissingIds`)。埋められなければ足すのを失敗にする:
    401 / 422 → そのアカウントのログインし直しかログアウトを促す、403 → 今はサーバで使えない (無効・凍結・承認待ち等) と伝える
    (`storedTokenError`)、通信・5xx → 後でもう一度。ログには失敗の種類だけ。
  * アカウントの追加・ログインし直しでは認可の URL に `force_login=true` を付ける (最初のログインでは付けない)。ドキュメントの説明と
    違い、サーバ (3.5 / 4.x) はログインの画面を出さず、同じクライアントのトークンがあるときの自動承認を止めるだけ (Quasar は毎回
    クライアントを登録するので今は効いていない)。別のユーザーで認可するには、認可画面のブラウザ側のログアウトを使ってもらう。
  * **ログインし直す** (`Route.Relogin`、設定のトップの「アカウントの設定」のまとまりの末尾、ログアウトの上): 使っているアカウントのサーバで OAuth をやり直し
    (`PendingAuthorization.reloginKey`)、同じキーのままトークン・クライアントを差し替える (設定・キャッシュは残る。古い
    トークンは無効化)。依存 (`AccountUiContext`) は作り直すので、**書きかけの投稿・編集中の投稿・アップロード中の添付は消える**
    (下書きの永続化は TODO。下記「投稿」の「未実装」)。別のアカウント (サーバ・ID が違う) でログインしたら失敗にして保存しているものは触らない。ID の無い (移した)
    アカウントなら ID を埋める (他に同じ ID が保存されていたら失敗)。純粋関数 `StoredAccounts.withRelogin` (`AccountStoreTest`)。
    使うアカウントが変わると画面が作り直される (`AccountScope`)。
    ログインし直しの認可を待つ間に別のアカウントへ切り替えていても、認可を終えたら対象のアカウントに切り替わる (`withRelogin` が
    使うアカウントにする。アカウントの追加と同じく、認可を終えたアカウントを出す)。
  * **読み込みの失敗が 401 / 403 なら「ログインし直す」のボタン** (`Navigator.openRelogin` → `Route.Relogin`): 失敗は文字列ではなく
    `LoadError` (`ui/feed/LoadError.kt`。`toLoadError()` で `MastodonApiException` の 401 / 403 を `needsLogin` にし、文言はサーバの
    `error` の文 (`userMessage`)、`LoadErrorTest`) で持ち、一覧が空のときの表示 (`ListStatus`・タイムラインのカラム) と
    詳細画面の全面の表示 (`DetailMessage`)・共有された URL を開く画面 (`OpenLinkState.Failed`) が文言の下にボタンを出す
    (`LoadErrorMessage`。どれも `LoadError` と文言の書式を受け、文言の組み立て・ボタンを出すかはその中で決める)。一覧があるときのタイムラインの失敗はスナックバーの操作。ストリーミングの 401 は
    今までどおり再接続を続ける (ボタンは出さない)。
  * **アカウントの追加**: ログイン中にドロワーの「アカウントを追加」で `Route.Login` を積む (戻るボタン付き。戻るボタンでは進行中の
    認可待ちもやめる。システムの「戻る」では画面を閉じるだけで認可待ちは残り、ブラウザで認可を終えればそのアカウントが足される)。流れはログアウト中のログインと同じで、途中の状態 (`PendingAuthorization`) も 1 つだけ。ログインできたら
    そのアカウントに切り替わる。
  * 進み具合は `OAuthLogin.status` (`LoginStatus`: Idle / Registering / InBrowser(`serverUrl`) / Exchanging / Failed(`LoginError`, `account` = 文言に入れる
    `@acct@host` かサーバのホスト。要らなければ `null`))。
  * 保存: `AccountStore` (上記「アカウントの依存」) は `SecureStorage` (Android Keystore の AES-256-GCM 鍵で暗号化して SharedPreferences `secure` に置く。書き込みは同期 (`commit`)。
    項目名を AAD にする。`EncryptedSharedPreferences` は非推奨なので使わない)。鍵は端末外に出ないので `secure.xml` は
    バックアップ・端末間移行から除外 (`backup_rules.xml` / `data_extraction_rules.xml`)。読めない値は消す。
    以前の 1 つのセッションの保存 (`secure` の `session`、さらに前の平文の SharedPreferences `session`) は、最初の起動で使っている
    1 つ目のアカウントに移して消す (`AccountStore.load`。トークンの無い保存 = 最初期の未ログインでの利用の名残はログアウト状態。
    平文の頃のトークンはクライアント情報が無いのでログアウト時に無効化できない)。
  * ログアウト: 設定画面のトップの「アカウントの設定」のまとまりの末尾 (error 色、補足に `@acct@host`)。対象はその画面のアカウント (= 使っているアカウント)。**設定に関わらず必ず**
    `ConfirmDialog` で確認してから `AccountManager.logout(key)` → `OAuthLogin.logout(key)` (一覧から除いてから `POST /oauth/revoke`。
    失敗はログのみ)。残りのアカウントがあればその先頭に切り替わり、無ければログインの画面。そのアカウントのキャッシュ・
    アカウントごとの設定のファイルは `AccountManager` が閉じてから消す。端末共通の設定は残る。
* **カラム** (`ColumnType`): Home / Notifications / Local / Global (常に 4 つ)。
  4 つでは等幅にラベルが収まらないため、選択中のボタンだけラベルを出して幅を広げる (他はアイコンのみ)。
* **通知カラム** (`ui/notification/`): `NotificationGroup` 単位の一覧。
  * 取得 API はアカウントごとの設定 (`AccountSettings.notificationApi`) で切り替え、`NotificationRepository.fetch(api, ...)` に渡す。既定は `Grouped` (`GET /api/v2/notifications`、Mastodon 4.3+、
    サーバが favourite / reblog / follow を「同じ種類・同じ対象・近い時間帯」でまとめる)。`Ungrouped` は v1 で、
    各通知を 1 件のグループ (`Notification.asGroup()`) にする。切り替えたら通知を読み直す。サーバのバージョン確認は未実装。
    グルーピングの仕様はサーバ任せとし、クライアント側で独自にまとめることはしない。
  * 一覧の行は `NotificationEntry` (`Single` = サーバ側グループ 1 つ / `AccountReactions` = 1 人のユーザーが複数ポストに
    した同じ種類のリアクションをクライアント側でまとめたもの「〇〇 favourited 3 of your posts」)。
  * `AccountReactions` の行のタップで `Route.AccountReactions(accountId, type, statusIds)` (`Navigator.openAccountReactions`)。
    `DetailScaffold` (タイトルは表示名 +「Favourited N of your posts」) + `PostList` でまとめたポストを通知と同じ新しい順に並べ、
    末尾 (`PostList(footer = ...)`) にそのユーザーの要約 (`UserSummary`: タイムラインと同じ大きさのアイコン / 太字の表示名 /
    控えめな色・小さめのプロフィール文。タップでプロフィール)。ポストは通知の一覧から受け取らず ID で取り直す (プロセスの
    再生成でも開き直せるように)。消された・見られないポスト (404) は飛ばし、それ以外の失敗 (401 / 403 等) は画面の失敗にする。開いた後に届いた分は反映しない。
  * 一覧の組み立ては純粋関数 `appendNotificationPage(current, page)` (`ui/notification/NotificationGrouping.kt`) が行い、
    `PagedFeed(append = ...)` から呼ぶ。refresh は空の一覧に足す。手順:
    1. ページ境界で分かれたサーバ側グループの続き (同じ `group_key`) は既存行の中で `NotificationGroup.mergeOlder` で統合
       (件数は総数なので足さない、アカウントは和集合)。
    2. 既存の行のうち下から 2 番目までを固定部分、最後の行 (分解) + 新しいページを再評価部分とする。
    3. 再評価部分のリアクションのユーザーが固定部分にいれば、ユーザー単位の行へ吸収 (位置は変えない)、または単体の行と
       合わせて閾値以上なら最も新しい位置に作り直す (他の単体の行は削除)。
    4. 残りは再評価部分の中だけでまとめる。閾値 (`AccountGroupingThreshold` = 3 ポスト) 未満はまとめない。
    * 対象は favourite / reblog (別々に数える) で、サーバ側グループが 1 人・1 件・ポスト付きのもの。複数人がまとまった
      サーバ側グループには手を付けない。時間の窓は設けていない (同じユーザーなら古い分も同じ行に入る)。
    * 変更時は `NotificationGroupingTest` を必ず更新する (キーの一意性・取りこぼし無しの不変条件テストあり)。
  * 次ページの `max_id` は表示上の並びではなく、取得した生ページの最古 ID (`nextNotificationMaxId`、各グループの
    `page_min_id` の最小) から決める (`FeedState.nextMaxId`)。並び替えで末尾が最古でなくなっても正しく辿れる。
  * コンパクト表示ではアイコンを最大 6 つ並べ、「**A** and N others 〜」。行のタップは対象ポスト、個々のアイコンの
    タップはそのユーザーのプロフィール (グループのアカウント一覧画面は作らない)。
  * リアクション (favourite / reblog) とフォロー (follow / follow_request) はコンパクト表示 (x_notifications.png 参考):
    左に種別の塗りアイコン (お気に入り=extendedColors.favourite, ブースト=extendedColors.reblog, フォロー=extendedColors.follow)、右に**した側**のアイコン →
    「**名前** 〜しました · 時刻」(名前は HTML エスケープして `<b>`) → 対象ポストの抜粋 (onSurfaceVariant・最大 3 行、
    CW があれば警告文)。メディアがあれば右端に 56dp のサムネイル (閲覧注意は BlurHash のみ)。タップで対象ポスト。
  * mention は見出しを付けず PostCard だけ (本文に @ユーザー名 が入るため。Reply to も出さない)。
  * それ以外 (status / quote / update / poll 等) は「アイコン + 〜しました + 時刻」の見出しと PostCard。
  * 未対応の種別 (admin.* 等) は `Unknown` として汎用文言。
* **Timeline**: トップバーは無く、上端にヘッダ (`TimelineHeader`、Google マップの検索欄・チップ風) を浮かべる。
  中身は `PostList`。各タイムラインの状態は `TimelineViewModel` が `TimelineType` ごとに保持。
  * ヘッダ: 左にメニューのボタン (≡。タップで左から `ModalNavigationDrawer` のドロワー `TimelineDrawerSheet` (X のアプリの形):
    ログイン中のアカウントのアイコン・名前・@acct (`ComposerSession` が取得したもの。タップで自分のプロフィール) /
    右に他のアカウントの小さなアイコン 1 つ (大きなアイコンと下揃え) (タップで切り替え)、[v] で全アカウントの一覧 +「アカウントを追加」(`DrawerAccounts.kt`。
    保存している表示用の情報で描く。ドロワーの幅は変えない) / 設定 /
    検索 (`Route.Search`。トップバーが検索欄で、キーボードの検索で確定。結果は `ConnectedTabRow` (Accounts / Posts / Hashtags) +
    `HorizontalPager`、各タブは開いたときに読む。検索し直すたびに 3 つの一覧を作り直す。`PagedFeed` の `max_id` に次の offset を入れる。
    投稿の全文検索はサーバの設定次第で、無ければ自分のポスト・URL だけが当たる) /
    お気に入り・ブックマーク・非公開の返信 (`Route.PersonalPosts`。`DetailScaffold` + `PostList`、`PostFeed.linked`。外しても一覧からは
    消さない) / フォローリクエスト (`Route.FollowRequests`。`UserList` の行の右端に承認・拒否。拒否は設定に従って確認、返事をしたら一覧から除く。
    項目の右端に件数 = `CurrentAccount.followRequestsCount`。M3 のドロワーの形で丸の無い数字だけ、0 なら出さない。件数は `fetchMe` の
    メモリのキャッシュで、承認・拒否 (`AccountRepository.answerFollowRequest`) で手元で 1 減らし、取得・ストリームで届いた通知に
    follow / follow_request があれば `refreshMeAfterFollowNotification` で取り直す (最後に取った時刻 − 1 分より後の通知だけ・同じ
    通知では 1 回。純粋関数 `needsRefreshForFollowNotification`、`FollowNotificationRefreshTest`))。
    どれも詳細のパネルで開く。
    開くのはボタンだけ (左右のスワイプはカラムの切り替え)、状態は保存しないので別画面から戻ると閉じている。開いている間の「戻る」は閉じる (`NavigationBackHandler`。`ModalNavigationDrawer` 自身は「戻る」を受けない))、
    右にカラムのタブ (Expressive の連結 `ToggleButton`)。
    連結ボタンは押下・選択で形が変わり、ボタンごとのぼかしは切り抜きを合わせられないので、ぼかしはタブ全体の後ろに
    形の変わらないカプセルを 1 枚敷く (クイック投稿バーと同じ `hazeState`。`backgroundColor` 必須は同様)。
    未選択のボタンは透明 (カプセルが見える)、選択中は primary で塗る。表示中のカラムのボタンをもう一度押すと一覧の先頭へ
    スクロールする (`LazyListState.scrollToTop`、`ui/component/list/`。遠いときは 10 件目まで飛んでから動かす)。
  * **タブを下に置く** (実験的機能。設定の「実験的機能」→「タイムラインのタブの位置」、`DisplaySettings.timelineNavigation`: `Top` (既定) / `Bottom`):
    `Bottom` ならカラムの切り替えは画面下の `TimelineNavigationBar` (M3 Expressive の `ShortNavigationBar`。選択中は塗りの
    アイコン、背景はヘッダと同じぼかし (色味は surfaceContainer)、システムのナビゲーションバーの裏まで描く) で、ヘッダは ≡ だけ
    (`TimelineHeader(showTabs = false)`)。一覧の上端の余白はステータスバーの分だけで、表示中のカラムの一覧が先頭付近にいる間は ≡ も
    出さない (`menuVisible`。先頭では ≡ が最初のポストに重なるため)。`HeaderScrollThreshold` (80dp = 1 行だけのポストの
    0.8 個分) スクロールすると拡大 + フェードで出る。一覧が出ていない (読み込み中・失敗・空) カラムでは出す (ドロワーを開く手段が
    無くなるため)。押したときの動き (表示中なら先頭へ) はヘッダのタブと同じ `selectColumn`。選択の表示は `pagerState.targetPage`。
    **2 カラムの間は設定に関わらず上のヘッダ** (見えている 2 つを示せず、詳細のパネルにも覆われるため)。
    ナビゲーションバーは `QuickComposerHost(bottomBar = ...)` に渡し、クイック投稿バーはその上 (キーボードが出ていればキーボードの上。
    ナビゲーションバーはキーボードの裏に隠れる) に乗る。ポスト画面にはナビゲーションバーは出さない。
  * **スクロールでタブを隠す** (設定の Display →「レイアウト」→「スクロールでタブを隠す」、
    `DisplaySettings.hideTimelineTabsOnScroll`、既定オフ): タブ (上のヘッダ / 下のナビゲーションバー) を、下へスクロールしている間は
    引っ込め、上へスクロールしたら出す (Chrome・Firefox のアプリのツールバーと同じ)。向きはページャに付けた `NestedScrollConnection`
    の `onPostScroll` (一覧が実際に動いた量。指でも fling でも) の向き (`scrollingDown`)。指を置いたまま小さく上下させただけで
    出入りしないよう、今と逆の向きへ続けてヘッダの高さの半分以上動いたら切り替える (途中で今の向きへ戻ったら数え直す)。
    加えて、見えているカラムのどれかが `HeaderScrollThreshold` より上 (先頭付近) か、一覧が出ていない (読み込み中・失敗・空) なら
    出す (≡ と同じ条件。`tabsScrolledAway`)。
    * 上のヘッダ: `TimelineHeader(hidden)` が `graphicsLayer` で自分の高さ分だけ上へずらす。タブを下に置いているときの ≡ には効かない。
    * 下のナビゲーションバー: `QuickComposerHost(bottomBarHidden)` が自分の高さ分だけ下へずらし、クイック投稿バー (と覆い) もその分
      下げてシステムのナビゲーションバーの上に乗せる (キーボードが出ていればキーボードの上のまま)。
    * どちらも motionScheme の spatial の spring で、大きさ・測った高さは変えないので一覧の余白は変わらず一覧も動かない。
      隠れている間は押せない。
  * 一覧は画面の最上端から描き (edge-to-edge)、上端の余白はヘッダの高さ (ステータスバー込み) を `contentPadding` で取る。
    スクロールするとステータスバー・ヘッダの裏に入る。ステータスバーの部分には読みやすさのため薄いグラデーション
    (`StatusBarScrim`)。PTR のインジケータはヘッダの下から出す。
  * カラムは `HorizontalPager` で、左右スワイプでも切り替わる (ページごとに PTR・LazyListState を持つ)。吸着とボタンでの
    切り替えは `motionScheme.defaultSpatialSpec()` の spring。タブの幅はページ位置 (小数) から決め、指に追従する
    (位置は毎フレーム変わるので、`ColumnTabs` の `Layout` が測る段階で読む。組み立てでは読まない)。
  * 読み込み: 指で引き出し始めたカラム / 落ち着いたカラムだけ `ensureLoaded`。ボタンで遠くへ飛ぶ時に通過するカラムは読まない。
    選択 (`viewModel.select`) はボタン押下時と `settledPage` の変化時。
  * ドラッグにゴムの抵抗を付けた版は `timeline-swipe-rubber-band` ブランチにある (60fps 出ていないように見えたので保留)。
  * **タブレット表示** (計画・範囲外のものは [docs/tablet-layout.md](docs/tablet-layout.md)): ウィンドウの幅が 840dp 以上
    (Expanded) ならカラムを 2 つ並べる (設定 `DisplaySettings.columnLayout` で 1 / 2 カラムに固定できる)。ページャのページ幅を
    半分にするだけで、`currentPage` は左端のカラム。タブは見えている 2 つを 1 つのまとまりとして塗り、見えていないカラムを
    押すとずらす量が最小の組へ。計算は純粋関数 (`ColumnWindow.kt`、`ColumnWindowTest`)。クイック投稿バーは幅 640dp まで。
  pull-to-refresh と追加読み込みに対応。読み込み中は `LoadingIndicator` を使う。

## 投稿 (`ui/composer/`, `ui/component/composer/`)

* **入口**: メイン画面とポスト画面の下のクイック投稿バー (`QuickPostBar`。FAB は廃止)。ピルを上へ引っ張ると
  (または投票・CW のチップ / 添付の ALT のタップ)、同じ画面内でフルの投稿画面 (`ComposerScreen`) が下から伸びて開く。
  バー + フル画面 + 送信エラーのスナックバーは `QuickComposerHost` にまとめてあり、両画面はそれで一覧を包む
  (一覧は `hazeSource` を付け、下端の余白に引数の `barSpace` を足す)。`barSpace` は高さを返す関数で、バーの伸び縮みの間は毎フレーム
  変わるので、コンポジションでは呼ばず `DeferredPaddingValues` (`ui/component/layout/`。一覧が測る段階で読む) を `contentPadding` にする。
  単独の投稿画面 (`Route.Composer`、`Navigator.openComposer()`) はバーの無い画面 (プロフィール・ハッシュタグからの返信) 用。閉じても下書きは残す。
  * **投稿ボタン (FAB) にする** (実験的機能。設定の「実験的機能」→「投稿ボタンとバー」、`DisplaySettings.composerEntry`: `Bar` (既定) /
    `ButtonOpensBar` / `ButtonOpensFullScreen`): バーの代わりに右下に M3 Expressive の `FloatingActionButton` (通常の 56dp・鉛筆。画面の端から
    16dp、`animateFloatingActionButton` で出入り) を出す。`QuickComposerHost` が設定を読むので、タイムラインとポスト画面で同じ。
    * `ButtonOpensBar`: 押すとバーが開いてフォーカス。下書きが空 (バーと同じ判定。自動で入れた宛先だけも空) でフォーカスが外れたら
      ボタンに戻る (開いた直後はフォーカスが来るのを 1 秒まで待つ)。下書きが残っている間はバーのまま。開いた空のバーは「戻る」でも
      ボタンに戻る (フォーカスが来る前の「戻る」で画面が閉じないように)。
    * `ButtonOpensFullScreen`: 押すとフル画面 (`ComposerScreen`)。下書きが残っていればボタンに印 (`Badge`)。
    * 返信・引用 (`QuickPostBarState.requestInput`) の行き先も合わせる (バーを開いてからフォーカス / フル画面)。`requestInput` は依頼を
      `Channel` に流すだけで、host (`ComposerEntryState`) が受けてモードに合わせて振り分ける。本文欄へのフォーカスの依頼は別の `Channel`
      (どちらも CONFLATED) なので、バーが出る前に来た分も出たときに受け取る。
    * モードの状態と段取り (バーを出すか・ボタンを出すか・書き始めの行き先・開いたバーを閉じる・「戻る」) は `ComposerEntryState`
      (`ComposerEntry.kt`、`rememberComposerEntryState`) にまとめ、`QuickComposerHost` はレイアウトだけを持つ。
    * バーを出していない間は下の覆い (`blockPointerInput`) を置かない。一覧の下端の余白は出しているもの (ボタン) の高さ。
* **下書きの共有**: 書きかけの投稿は `ComposerSession` (入力 `ComposerState`・添付のアップロード・送信・上限・アカウント・絵文字)。
  `DraftStore` (`AccountUiContext.draftStore`) がアカウントごとに 1 つ持ち、バー・フル画面・単独の投稿画面が同じものを使う。
  例外として、詳細のパネル (タブレット表示) の中の画面は別の `AccountUiContext.panelDraftStore` を使う (`LocalInDetailPanel` で
  決める。パネルから開いた単独の投稿画面は `Route.Composer(panelDraft = true)`)。パネルを閉じても下書きは残る。
  session は自分のコルーチンの範囲 (`SupervisorJob` + Main) で動くので、画面を切り替えてもアップロードは止まらない。
  投稿・破棄で `DraftStore.finish()` → 空の下書きに替わる。ログアウトで `AccountUiContext.close()` が止める。ログインし直し
  (トークンが変わって依存を作り直す)・プロセスの終了でも消える (保存しない。**TODO: 下書きの永続化**)。
  * 投稿できたら `DraftStore` 自身が `finish()` し、`DraftStore.published` (SharedFlow) に投稿を流す。同じ下書きを複数の画面
    (メイン画面とポスト画面) が表示しているので、後始末は画面ではなくここで 1 回だけ行う。画面はそれを受けてフル画面を閉じる・
    スレッドに足す (`PostViewModel.addPublishedReply`) だけ。
  * フル画面 (バーから): × / 戻るはバーに戻るだけ (下書きは残るので確認しない)。単独の投稿画面も同じ (閉じても下書きは残る)。
* **クイック投稿バー** (`ui/composer/QuickPostBar.kt`): 浮かぶ角丸の面で、後ろの一覧を Haze (`dev.chrisbanes.haze:haze-blur`) で
  ぼかす (一覧の `HorizontalPager` に `hazeSource`、バーに `hazeBlur(HazeInput.Sources(state))`)。
  * **ぼかしには `backgroundColor` (surface) が必須**: 一覧そのものは背景が透明 (Scaffold が塗っている) なので、下地が無いと
    ぼかした結果が透けて後ろの実物がくっきり見える。
  * 内容: ピル (引っ張って広げる) / 絵文字の候補 / 添付 (64dp) / 投票・CW のチップ (フル画面で編集) /
    アイコン + 本文 (最大 5 行) + 送信 / フォーカス中か入力があるときだけ「残り文字数・公開範囲 (アイコン)・絵文字・メディア」。
  * 引っ張る: ピルの縦ドラッグでバーが伸び、96dp を超えるか上へ速く払うと広げる。足りなければ戻る。
  * 入力していない間はバー全体がタップ領域 (どこを押しても本文にフォーカスしてキーボードを出す)。ボタンが受けたタップは
    ボタン優先、押せないもの (空の送信ボタン等)・アイコン・ピルのタップはバー全体に回る。ピルはドラッグのみ。
  * 一覧はバーの後ろまで描き (ぼかしの元)、下端の余白は `contentPadding` (ナビゲーションバー + バーの高さ + 余白) で取る。
    `bottomBar` (タイムラインのタブを下に置いたときのナビゲーションバー) があれば、バーと覆いはその上に乗り、`content` に渡す
    余白にもその高さ (システムのナビゲーションバーを除く) を足す。
    バーはキーボードの上に乗る (`WindowInsets.ime ∪ navigationBars`)。スナックバーはバーの上。
  * バーの下 (余白・ナビゲーションバー) と左右の余白は一覧が透けて見えるが、タップ・スクロールを受けて捨てる
    (`QuickComposerHost` の `blockPointerInput`。指が少しずれただけで後ろのポストが開くのを防ぐ)。バーより上は覆わない。
  * 「戻る」でキーボードだけ閉じられたらフォーカスも外して縮める (`WindowInsets.isImeVisible` が出ていた → 消えたとき)。
    公開範囲のメニュー・絵文字 / メディア (In-app) のピッカー・OS 標準のピッカーは別ウィンドウ (別画面) に移ってキーボードが閉じるので、
    閉じてから少し待って、まだこの画面のウィンドウにフォーカスがある (`LocalWindowInfo.isWindowFocused`) ときだけ縮める。
    Embedded のメディアのピッカー (キーボードと入れ替わりに下端に出るパネル) を開いている間も縮めない。キーボードが出ていないときの「戻る」もフォーカスを外すだけ。バーからの投稿の結果・エラーはタイムラインのスナックバー。
  * メディアのピッカー (`rememberMediaPicker`、In-app / Embedded / Legacy。中身は `QuickComposerHost` が置く) と絵文字の挿入 (`TextFieldState.insertEmoji`) はフル画面と共通。
* 画面 (フル): 下記は `ComposerScreen` の説明。
  X の投稿画面 (`x_posting.jpg`) を参考に、トップバー (× / Post)・アイコン + 本文・下端のツールバー
  (左端に残り文字数、右寄せで公開範囲 / 絵文字 / メディア / 投票 / CW)。
  アイコンの色はオン = primary、オフ = primary を背景色へ寄せた色、選べない (メディアと投票の排他等) = 標準の無効色
  (`ComposerIconColors`)。
  `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)` + `consumeWindowInsets` でツールバーをキーボードの直上に置く。
  入力があるときの「戻る」/ × は破棄の確認 (`NavigationBackHandler`)。成功したら閉じる (タイムラインにはストリーミングで載る)。
  失敗はスナックバー (Mastodon の `{"error": ...}` の文言) で、入力は残す。
* 部品は**クイック投稿バーでも組み直せるよう分離**している。どれも状態を持たず、値とコールバックだけを受ける:
  `ComposerAccountIcon` (`UserIcon` + 取得前のプレースホルダ) / `ComposerTextField` (枠無しの `BasicTextField` + `TextFieldState`) /
  `ContentWarningField` / `VisibilityButton` (メニューで選ぶ。`compact` でアイコンのみ) / `ComposerToolbar` (スロット) +
  `AttachMediaButton` / `PollButton` / `ContentWarningButton` / `CharacterCounter` / `AttachmentStrip` + `SensitiveMediaToggle`。
  例外は `PollEditor` で、本文と同じく入力欄の状態を受けて直接書き換える (`PollEditorState`: 選択肢ごとの `TextFieldState` + 期間・
  複数選択。選択肢は端末内の番号 `key` で並べ、途中を消しても後ろの欄の状態がずれない)。
  `Composer` はそれらを X の配置で並べた全体のラッパー (高さいっぱいを使う前提。別の配置では部品を直接使う)。
* 状態は `ComposerState` (`TextFieldState` + snapshot state。投票は `PollEditorState`)。バー・フル画面・共有・編集のどれも `ComposerSession` が持つ
  (画面に閉じた `rememberSaveable` の版は無い)。`toDraft()` で `PostDraft` にする。
* ドメイン: `PostDraft` / `PollDraft` / `DraftAttachment` (+ `UploadState`)。送信可否は純粋関数 `PostDraft.problems(limits)`
  (空・文字数超過・メディアと投票の併用・未アップロード・選択肢の数/空/長さ)。メディアと投票は同時に付けられない (Mastodon の制約)
  ので、片方があるともう片方のボタンを無効にする。
* 文字数は `countPostCharacters` (`PostLength.kt`): Mastodon の `StatusLengthValidator` に合わせ、CW + 本文、URL は一律
  `characters_reserved_per_url` (23)、`@user@domain` は `@user` 分、書記素単位。URL の判定は twitter-text より簡略化している。
* 上限 (`ComposeLimits`) は `InstanceRepository` から。取得前・失敗時は Mastodon の既定値 (500 字 / 4 枚 / 4 択)。
  `InstanceRepository` はサーバごとにプロセス内で 1 回だけ取得し (失敗はキャッシュしない)、ストリーミング URL もここから取る。
* 公開範囲・閲覧注意の初期値は `AccountRepository.fetchMe` (`verify_credentials` の `source`、Repository (= アカウント) ごとにキャッシュ)。
  取得前にユーザーが変えていたら上書きしない。
* **カスタム絵文字の補完**: カーソル直前の `:sho` (2 文字以上) で、ツールバー直上に候補の帯 (`EmojiSuggestionStrip`) を出す。
  タップで `:shortcode: ` に置き換える。フォーカスのある欄 (本文 / CW) が対象。
  * 純粋関数 (`Autocomplete.kt`、テストは `AutocompleteTest`): `findAutocompleteQuery` (検出。全角 `：` も可、`12:30` や
    英数字・かな直後の `:` では出さない)、`rankEmojis` (前方一致 → 部分一致、短い順)、`insertEmoji`、`findEmojiShortcodes`。
    `AutocompleteQuery` は引き金の文字を持つ (メンションも同じ形。ハッシュタグの補完も載せる想定)。
  * 状態は `rememberEmojiSuggestions(field, emojis)` (`derivedStateOf` で `TextFieldState` に追従)。
  * 入力中の実在する `:shortcode:` は `OutputTransformation` (`EmojiShortcodeHighlight`、`TextFieldBuffer.addStyle`) で
    primary 色 + SemiBold にする (本文は変えない)。判定はサーバ (`CustomEmoji::SCAN_RE`) と同じ前後条件で、Ruby の
    `[[:alnum:]]` に合わせ、かな・漢字の直後も絵文字にならない。
  * `BasicTextField(TextFieldState)` は `InlineTextContent` 非対応のため、入力欄内で画像にはしない。
* **メンションの補完**: 本文のカーソル直前の `@us` (ユーザー名 2 文字以上。`@user@dom` の途中も) で候補を出し、タップで `@acct ` に
  置き換える。CW では出さない (サーバは CW からメンションを拾わない)。バーは入力中だけ出す。
  * 候補は Material 3 Expressive のメニュー (`MentionSuggestionMenu`: `DropdownMenuPopup` + `DropdownMenuGroup` + `DropdownMenuItem`)。
    バーではバー全体、フル画面では本文の打っている `@` の位置 (`ComposerTextField(onTextLayout)` の `getCursorRect(@ の位置)`。打っている間は動かない) をアンカーにし、上下の
    空きの大きい方に開く。横はアンカーの始端 (`@`) から始め、収まらなければ収まる範囲でいちばん近い位置 (`MenuAnchorPosition.Custom`
    で横の候補を 1 つにすると、M3 の位置決めは収まらない最後の候補を画面の端から 8dp の内側に押し込む。標準の `Below` / `Above` は
    最後の候補が「画面の左端 / 右端」なので、アンカーが左半分にあると左端に寄っていた)。幅は中身に合わせる (上限は M3 の 280dp。
    変える API は無い) ので、細いメニューほど `@` の近くに出る。高さはその空きに収める (収まらないと M3 の位置決めがメニューをアンカーに重ね、打っている本文が隠れる。
    位置決めの「ウィンドウ」は見えている範囲 = ステータスバー・キーボード抜きで、端から 48dp 空ける)。フォーカスを取らない
    (`PopupProperties(focusable = false)`) のでキーボードは閉じない。外側のタップで閉じたら `@…` を打ち直すまで出さない。
    小さい画面 (720×1280) でキーボードが出ているとバーの上には 2 項目ほどしか入らない。
  * 項目は `@acct` の 1 行 (表示名は出さない) + 左にアイコン (24dp)。アイコンは設定 (アカウントごと、Posting →「メンションの候補に
    アイコンを表示」`AccountSettings.mentionSuggestionAvatars`、既定オン) で消せる (`ComposerSession` が `ComposerScreenState` に流す)。
    縦の一覧・`SuggestionChip` の帯・表示名 + @acct の 2 行も試したが、この形にした。
  * 検出・挿入は純粋関数 `findMentionQuery` / `insertMention` (`Autocomplete.kt`、`AutocompleteTest`)。前後の条件は Mastodon 4.x の
    `Account::MENTION_RE` (`@` の直前が文字・数字・`_`・`=`・`/` でない)。全角の `＠` も拾い、挿入で半角にする。
  * 候補はサーバだけ (`ComposerSession.searchMentions` → `/api/v1/accounts/search`。手元のキャッシュ・返信の参加者は混ぜない)。
    `rememberMentionSuggestions` が打ち終えて 250ms 待ってから引き、新しい入力が来たら前の問い合わせは捨てる。引く間は前の候補を
    出したまま。結果は session が問い合わせごとに 32 件まで覚える (失敗は覚えず、空で返す)。
  * 部品は Repository を知らず、引く口 (`MentionSearch`) を受ける (`Composer(mentionSearch)` / `QuickPostBar` / `ComposerScreen` /
    `QuickComposerHost`。既定は session。ギャラリーが差し替える)。
* **ハッシュタグの強調**: 本文の中でサーバがハッシュタグにする `#名前` も、絵文字と同じ primary 色 + SemiBold にする
  (`ComposerHighlight`。本文用は `rememberPostTextHighlight`、CW・プロフィールは絵文字だけの `rememberEmojiShortcodeHighlight`。
  サーバは CW からタグを拾わない)。判定は純粋関数 `findHashtags` (`domain/model/Hashtag.kt`、`FindHashtagsTest`) で、Mastodon 4.x の
  `Tag::HASHTAG_RE` + `Extractor` に合わせる: `#` / `＃` は先頭か空白の直後のみ、名前は文字を 1 つ以上含む単語の文字の並び
  (`·` `・` ZWNJ を挟める、末尾の区切りは含めない)、直後が `://` なら末尾の `http(s)` を除く。Ruby の `[[:word:]]` 等は JVM / Android の
  正規表現と意味が違うのでコードポイントごとに判定している。テストの期待値は Mastodon のイメージの Ruby で正規表現を走らせて出したもの。
  3.5 は `(` 等の後もタグにする (4.x に揃えているので 3.5 では強調されないタグがありうる)。
* **メンションの強調**: 本文の `@user` / `@user@domain` もハッシュタグと同じ色で強調する (`ComposerHighlight` の本文用。アカウントが
  実在するかは見ない)。判定は純粋関数 `findMentions` (`domain/model/Mention.kt`、`FindMentionsTest`) で、Mastodon 4.x の
  `Account::MENTION_RE` + `Extractor.extract_mentions_or_lists_with_indices` に合わせる: `@` は半角のみ (全角 `＠` はメンションに
  ならない)・直前が単語の文字・`=`・`/` でない、ユーザー名 `[a-z0-9_]+([.-]+[a-z0-9_]+)*`、`@` + ドメイン `[[:word:]]+([.-]+[[:word:]]+)*`。
  直後が `@` / `＠`・アクセント付きのラテン文字 (twitter-text の `LATIN_ACCENTS`)・`://` なら弾く (打ちかけの `@user@` は強調されない)。
  `[[:word:]]` はハッシュタグと同じ `isRubyWordChar`。期待値は stable のコンテナで `Extractor` を `rails runner` で走らせて出したもの。
* **絵文字ピッカー** (`EmojiPicker.kt`): ツールバーの絵文字ボタンで `ModalBottomSheet` を開く (開くときにキーボードは閉じる)。
  `EmojiPicker` (検索欄 + `LazyVerticalGrid`) は入れ物に依存しない部品で、`EmojiPickerSheet` がシートに載せる。
  * 並びは `groupEmojisByCategory` (分類なし「Custom」が先頭、残りはカテゴリ名順、カテゴリ内はサーバの順)。検索中は
    カテゴリを外して `rankEmojis` の順。グリッド・補完候補の帯のアニメーションは「それ以外の絵文字」の設定
    (`ImageKind.OtherEmoji`) に従い、止めるときは `static_url`。
  * 選ぶと直前にフォーカスのあった欄 (本文 / CW) のカーソル位置へ `insertEmojiAtCursor` で挿入し (直前が英数字・かななら
    空白を前に足す)。シートは開いたままで続けて選べ、閉じたらその欄にフォーカスとキーボードを戻す。
  * 検索欄にフォーカスが来たらシートを全体に広げ、`imePadding` でキーボードの上に収める (半分の高さでは隠れる)。
  * 検索欄は `KeyboardType.Ascii` (`IME_FLAG_FORCE_ASCII`) で英字入力を求めるが、Mozc 系 IME (実機の Arte) は無視して
    かなのまま (`KeyboardType.Uri` でも同じ)。その場合はユーザーが英字に切り替える必要がある。
  * 未実装: 最近使った絵文字、長押しでのショートコード表示。
  * 検索語を変えても先頭へは戻らない (戻すのは検索中かどうかが変わったときだけ。`cat` → `ca` と消すと、より短い候補が今の先頭の
    上に入って画面の外になる)。補完の帯と同じく検索語をキーにすれば直るが、語を変えるたびに先頭へ戻る挙動になるので見送った。
* **メディアの添付**:
  * 選ぶのは Photo Picker。**権限は宣言しない** (`READ_MEDIA_*` は使わない)。返る `content://` は一時的な許可なので、選んだらすぐ送る。
    ピッカーの種類は実験的機能 (設定の「実験的機能」→「メディアピッカーの種類」、`DeviceSettings.mediaPickerType`: `MediaPickerType.Legacy` /
    `InApp` (既定) / `Embedded`。`QuasarAppContent` が `LocalMediaPickerType` で渡す)。以前の「埋め込みピッカーを利用する」(boolean の
    `embedded_media_picker`) をオフにしていたら Legacy として読む (`SettingsPreferences.kt`、書き戻さない)。端末が対応しているかは保存せず
    使うとき (と設定画面) に調べ (`MediaPickerAvailability.kt`: In-app は SDK 拡張 15 以上 = `isEmbeddedPhotoPickerAvailable()`、Embedded は
    23 以上 = `isCollapsedScrollingPhotoPickerAvailable()`。`@ChecksSdkIntAtLeast(extension = ...)` で lint に伝え、呼ぶ所は `SDK_INT >= 34` も
    書く)、使えない種類は近い方に落とす (`MediaPickerType.effective()`: Embedded → In-app → Legacy)。設定のダイアログでは使えない種類を
    グレーアウト (`SettingsChoiceItem(optionEnabled)` / `ChoiceDialog(enabled)`)。入口は `rememberMediaPicker(session, snackbarHostState)`
    (`MediaPickerHost.kt`) が返す `MediaPicker` (interface。種類ごとに実装があり、**投稿欄は種類を知らない・種類で分岐しない**):
    投稿欄は `Content()` を投稿欄より後に画面いっぱいに置き、下端を避けるとき `WindowInsets.ime` と `bottomInsets` を `union` する。
    `replacesKeyboard` (キーボードの代わりに出ているか) の間はメディアのボタン (`AttachMediaButton`) が、入力していた欄 (本文 / CW) に
    戻ってキーボードを出すボタンになる (上限まで選んでいても押せる)。
    * 埋め込みの 2 種類 (In-app / Embedded) 共通: `androidx.photopicker:photopicker-embedded-compose` (**alpha**。alpha02 までは
      `photopicker-compose` という名前だった)。選択はその場で反映 (選ぶ → `addMedia`、外す → `removeMedia`。URI は
      `DraftAttachment.previewUri` で対応付け)。添付済みのものは `initialMediaSelection` で選択済みとして出す。
      セッションのエラー (`onError`) は閉じてスナックバー「Failed to open media picker. Try using default picker」で知らせ、
      「設定を開く」で `Route.SettingsExperimental` へ (`LocalOpenMediaPickerSettings`。`QuasarNavHost` が提供。共有・ギャラリーでは無いので
      ボタンを出さない)。代わりに OS 標準版を開くことはしない。ピッカー自体は `EmbeddedMediaPicker` (alpha の API を触るのはこのファイルだけ) で、
      `MediaPickerSheet` / `MediaPickerPanel` は中身を引数で受ける入れ物。
      見た目はピッカー側 (別プロセス) が描く。
      * ピッカーに渡せるもの (`EmbeddedPhotoPickerFeatureInfo`、API 37.2 の SDK と AOSP `android17-qpr2-release` で確認): 種類・枚数・
        選択済み・選んだ順・ダーク / ライト・アクセントカラー (拡張 15)、全体表示で開く (21)、サイズ・解像度・動画の長さの絞り込み (22)、
        **簡易表示のままスクロール `setCollapsedModeScrollingEnabled` / 全体表示で Done の行を出さない
        `EmbeddedPhotoPickerUiCustomizationParams.setSelectionBarVisibleInExpandedMode(false)` / 開くタブ `setLaunchTab` (23)**。開いた後は
        `isExpanded`・大きさ・表示中か・選択の取り消しだけ。**タブ (Photos / Collections) を出さない設定は無い** (全体表示 = `isExpanded` で
        必ず出る)。簡易表示では Done の行もタブも出ない。
      * ピッカー (MediaProvider の photopicker、`PhotoGrid.kt` / `MediaGrid.kt` / `extensions/Modifier.kt`) は、既定では**簡易表示のグリッドの
        スクロールを切り**、縦に touch slop を超えたスワイプを `SurfaceControlViewHost.transferTouchGestureToHost()` でホストのウィンドウに
        渡す (下からのシートを引き上げる前提。渡されたスワイプはホストのその位置に `Press` から届く)。全体表示でもグリッドが先頭のときの
        下向き・タブの行の縦のスワイプは渡してくる。`setCollapsedModeScrollingEnabled(true)` (拡張 23、ピッカー側の
        `EMBEDDED_PICKER_V2_ENABLED` も要る) なら簡易表示でもピッカーの中でスクロールし、渡してこない。
      * **アクセントカラーは渡さない**。渡さなければピッカーは OS の dynamic color で描き、Quasar と同じ配色になる (エミュレーターの
        既定のテーマのライト / ダークで、選択中のタブ・Done・チェックが primary と同じ色であることを確認。面の色味も Quasar に近い)。
        渡すと: ピッカーはアクセントの上の文字色を輝度で決める (0.6 以上で黒、未満で白。AOSP の `AccentColorHelper`) ので、ダークの
        primary (トーン 80) に白文字が載って読みにくい。受け付けるのは輝度 0.05 以上 0.9 未満で、**範囲外を渡すとピッカーのプロセスで
        `IllegalArgumentException` になってセッションが開かず、`onError` も呼ばれない** (空の面が残る。`setAccentColor` 自身は
        検査しない)。dynamic color のモノクロのテーマでは primary が白・黒に寄るので起きる (エミュレーターのモノクロ・ダークで `#F9F9F9`)。
        API は 1 色 (ライト / ダーク共通のブランドカラー) を想定しており、テーマごとに変わる primary を渡すのは合っていない。
      * `setThemeNightMode` は明示する (アプリのテーマの設定に合わせる。渡さないとダークの面にライトのピッカーが出た)。
      * タブ (Photos / Collections) が右に寄るのはピッカー側のレイアウト。シートを外して置いても同じだった (シートや絵文字
        ピッカーとは無関係)。AOSP main の `NavigationBar.kt` は左右対称なので、端末に入っている Photo Picker の版の問題と
        思われる。アプリからは直せない。
    * In-app (`MediaPickerSheet`): `ModalBottomSheet` (別ウィンドウ) に載せ、最初は半分の高さ (ピッカーは簡易表示)、
      引き上げると全体表示 (タブ・Done バー付き) に切り替える (`isExpanded` をシートの状態に合わせる)。簡易表示でのグリッドの縦のスワイプは
      ピッカーがシートに渡し、シートが広がる (グリッドのスクロールは全体表示になってから)。Done (`onSelectionComplete`) で閉じる。
      半分の高さでは Done バーが画面外なので、閉じるのは下へのスワイプか外側のタップ (選択は反映済みなので問題ない)。
    * Embedded (`MediaPickerPanel`): **キーボードの代わりに画面の下端に出るパネル**で、投稿欄 (バー・フル画面のツールバー) はキーボードと同じく
      その上に乗り、選びながら見える。`setCollapsedModeScrollingEnabled(true)` で簡易表示のままスクロールさせる (なので拡張 23 以上)。
      `Content()` を置くのは、クイック投稿バーは `QuickComposerHost`、フル画面は `ComposerScreen`。インセットは画面の下端からの高さなので、
      親が下端を避けている所 (詳細のパネルのカード) では、その消費済みの分をパネルの高さから引き、`bottomInsets` には足す。
      * 高さは最後に出たキーボードの高さ (`LocalKeyboardHeight`、`QuasarAppContent` が覚える。まだ分からなければ画面の 40%、240dp〜60%)。
        キーボードと入れ替わる: 開くとキーボードを閉じ、パネルはその裏にすぐ出る (キーボードが出ていなければ下から伸ばす)。開いている間に
        キーボードが出たら (本文欄のタップ・メディアのボタンをもう一度押す)、出し終えたところで (`imeAnimationTarget` と今の値が揃ったら) 閉じる。
        出し始めに閉じると投稿欄が一度下がる。本文欄のフォーカスは開いている間も残す (バーの「キーボードが閉じたら縮める」もパネルの間は効かせない)。
      * 上端の持ち手 (`BottomSheetDefaults.DragHandle`) を引き上げる (またはタップ) と全体表示 (タブ・Done バー付き。`isExpanded`) で画面を覆い、後ろに覆い
        (押すと戻す)。持ち手を引き下げると簡易表示 → 閉じる。「戻る」・Done (`onSelectionComplete`) でも閉じる。位置は `MediaPickerPanelState`
        の `AnchoredDraggableState` (M3 のシートと同じ仕組み。ばねは弾まないもの)、見た目は `BottomSheetDefaults`。ピッカーが渡してくるスワイプ (全体表示でグリッドが先頭のときの下向き) は受けない。
      * 開いている間に投稿欄の ✕ で外したものはピッカーでも `deselectUris` で外す (前に添付にあって今は無いものだけ。選んでから添付に入るまでは
        裏の読み込みで少しかかるので)。
      * **ピッカーは SurfaceView** (`setZOrderOnTop(true)`。中身は別プロセスが `SurfaceControlViewHost` で描く): ウィンドウより上に描かれ、
        Compose の部品は上に重ねられない・`clip` (角丸・`AnimatedVisibility` の縮み) も透明度も効かない。位置 (`graphicsLayer` の
        translation) には付いてくる。なので**大きさは毎フレーム変えず位置だけを動かす** (大きさが変わるたびに `notifyResized` でピッカーの
        プロセスが描き直す。全体表示へは引き上げ始めに 1 回だけ大きさを変える)。同じウィンドウの中で上に何か重なるときは、その場でピッカーを
        外して閉じる。重なっているかは `LocalInForeground` (`ui/component/layout/Foreground.kt`) で、**重なりを作る側が `ForegroundScope` で
        伝える**: 画面を積む (`trackingForeground`。メディアビューア・詳細のパネルも)・編集の投稿欄 (`QuasarNavHost`)・ドロワー
        (`TimelineScreen`)・バーの上のフル画面と、出入りのアニメーションで閉じていく投稿欄 (`QuickComposerHost` / `PostEditorHost`)。
        同じウィンドウで投稿欄を覆うものを足すときは、これで包む (包まないと、覆ったものの上にピッカーが残る)。
      * **ピッカーに触ると入力のフォーカスがピッカー側に移る** (`dumpsys input` の FocusedWindows・`dumpsys window` の
        `mImeInputTarget` が `Embedded{...}`)。Compose の本文欄のフォーカスは外れず、アプリの側に触れば戻る (本文欄のタップでキーボードも
        出る)。フォーカスがピッカーにある間の「戻る」もパネルが受けて閉じ、外したらフォーカスはアプリに戻る (API 37 のエミュレーターで確認)。
        ハードウェアキーボードの入力はその間ピッカーへ行く。**フォーカスがピッカーにある間の本文欄の 1 回目のタップではキーボードが出ない**
        (タップの時点ではまだこちらのウィンドウにフォーカスが無く、キーボードの要求が無視される。2 回目で出る) ので、`ComposerTextField` に
        付けた `showKeyboardAfterWindowRefocus` (`KeyboardOnTap.kt`) が、ウィンドウにフォーカスが無いときのタップならフォーカスが戻るのを
        待って出し直す。
      * 確認: AVD `android17_1` (`system-images;android-37.1;google_apis_ps16k;x86_64`、SDK 拡張 23) で、簡易表示のまま慣性スクロール
        (200px のフリック 3 回で 47 枚の末尾まで) し、パネルは広がらないこと・選択・キーボードとの入れ替わり・全体表示・「戻る」・フル画面を確認。
        ギャラリーの quick-post-bar に `--es media_picker_type Embedded` で種類を上書きできる (ログインしていない AVD でも試せる)。
        In-app のシートの簡易表示での縦のスワイプは、端末のピッカーの版で動きが違う (どちらもアプリのコードは同じ):
        * `android17_1` (拡張 23): ピッカーがスワイプをシートに渡し、シートが全体表示まで広がる (200px を 100〜1500ms で確認)。グリッドの
          スクロールは全体表示になってから (慣性あり)。adb の 40〜60ms のごく速いはじきだけは、シートが広がらずグリッドが指の分だけ動いた。
        * `pixel_11` (拡張 22): シートは広がらず、シートの中でグリッドがスクロールする (40ms のはじきで慣性あり)。同じ端末の Embedded の
          パネル (当時は `setCollapsedModeScrollingEnabled` 無し) ではスワイプがホストに渡されてスクロールしなかったのに対し、理由は分かっていない。
    * Legacy = OS 標準版 (`PickMultipleVisualMedia` / 残り 1 枚なら `PickVisualMedia`): 選んだとき・埋め込みが使えない端末。開き方 (高さ) は
      OS が決めるので調整できない。既に画像があれば画像だけを選ばせる。
  * 段取りは `AttachmentUploads` (`ui/composer/`、テストは `AttachmentUploadsTest`): 追加 → 送る前の検査 (`checkUpload`:
    `supported_mime_types`・`image_size_limit` / `video_size_limit`) → 送信中 (進み具合) → 変換待ち (`Processing`) → 完了 / 失敗。
    ✕ で送信を止める (サーバに残った分は投稿されなければサーバが消すので削除 API は呼ばない)。通信エラー (`UploadFailure.Failed`)
    だけタップで再送でき、権限なし (401/403 → `NotAllowed`)・拒否 (422 → `Rejected`)・上限超えは再送しない。
  * 代替テキスト (ALT): ダイアログ (`AttachmentDescriptionDialog`、上限は `description_limit`)。送る前に入れた分はアップロードに含め、
    送った後に変えたら `PUT` で反映 (送信中に変えた分は完了後に反映)。
  * 動画・GIF は他のメディアと一緒に付けられない (`DraftAttachment.isVideoLike`、`DraftProblem.VideoWithOtherMedia`)。
    動画があれば追加ボタンを無効にする。動画のサムネイルは `coil-video` (`VideoFrameDecoder`)。
  * **画像の作り直し** (`data/media/ImageReencoder` + 判断は純粋関数 `ImageReencode.kt`、`ImageReencodeTest`): 上限のサイズに
    収まらない (サーバは上限「未満」を受け付ける) か受け付けない形式 (HEIC 等) の画像を、送る前に端末で作り直す。**大きさ
    (縦横) は変えず**、画質だけを 90 → 80 → 70 → 60 と下げて収まった最初のもの。形式はサーバが WebP を受け付けるなら WebP
    (透過も残る)、そうでなければ JPEG (3.5 は WebP 不可。WebP が使えず透過がある画像は作り直さない)。標準の `ImageDecoder` +
    `Bitmap.compress` のみ (ライブラリなし)。EXIF (位置情報等) は作り直すと消える。結果はメモリに持つ (一時ファイルなし)。
    * 作り直さないもの: 上限に合っている・アニメーション (GIF / WebP は `ImageInfo.isAnimated`、APNG は `acTL` の有無。作り直すと
      止まる)・読めない / メモリ不足・どの画質でも収まらない。いずれも元のまま返し、これまでどおり検査かサーバで断られる。
    * 投稿の添付は設定 (Posting →「大きな画像を圧縮」`compressOversizedImages`、既定オフ) でオンのとき。`AttachmentUploads(prepare)`
      が検査の前に 1 回だけ通す (その間は送信中 (進み具合なし)。送り直しでは作り直さない)。上限は `image_size_limit` と
      `supported_mime_types`。
    * プロフィールの画像は常に。上限は API で返らないので Mastodon のソースから 2MB (3.x が 2MB、4.x が 8MB の小さい方)、形式は
      JPEG / PNG / GIF + 添付で WebP を受け付けるサーバなら WebP (`profileImageLimits`)。
    * エミュレーターで確認済み (stable 4.7): 6.7MB の PNG のアイコン → 1.06MB の WebP、19.5MB の PNG の添付 → 3.7MB の WebP。
  * **メタデータの除去** (設定 Posting →「画像のメタデータを削除」`stripImageMetadata`、既定オフ。投稿の添付のみ): 上限に収まる画像は
    作り直さず、入れ物からメタデータだけを除く (`stripImageMetadata`、`ImageMetadata.kt`、`ImageMetadataTest`。画素には触れない
    ので画質は変わらず、APNG・アニメーション WebP も動いたまま)。
    * JPEG: APP1 (EXIF / XMP)・APP13 (IPTC)・COM を除き、向き (Orientation) が 1 以外なら向きだけの最小の EXIF を入れ直す
      (除くと横倒しで表示される)。向きの読み取りだけ Jetpack の `ExifInterface` (`androidx.exifinterface`)。ICC プロファイル (APP2) は残す。
    * PNG: `eXIf` / `tEXt` / `zTXt` / `iTXt`。WebP: `EXIF` / `XMP ` のチャンク + `VP8X` の印と RIFF の大きさ。GIF はそのまま。
    * HEIC 等、入れ物を直せない形式は作り直す (上の作り直しと同じ。アニメーションは除く)。上限を超える画像は「圧縮」がオンなら
      作り直し (メタデータも消える)、オフならメタデータだけ除く。
    * `ExifInterface` の書き込み (`saveAttributes`) は「全部消す」API が無く (タグの一覧が非公開)、ファイルも要るので使っていない。
    * 動画のメタデータ (MP4 の位置情報等) は対象外。プロフィールの画像にも効かせていない (作り直したときだけ消える)。
    * 確認: PIL で作った位置情報・機種・向き 6 付きの JPEG → 位置情報・機種・コメントが消え向き 6 だけ残り、画素は同一
      (エミュレーターで添付し、11977 → 11801 バイト)。
  * `UploadSource` でデータ層を `ContentResolver` から切り離している (`AppContainer.uploadSource(uri)` が作る。IO スレッドで呼ぶ)。
  * アクセストークンに `write:media` が無いとアップロードは 403 になる (以前の手入力のトークンで起きうる。OAuth では `write` に含まれる)。
  * 未実装: 画像の縮小 (圧縮は上記)、焦点 (focus) の指定、カメラ撮影、プロセス再生成後の添付の復元。
* **言語** (`PostDraft.language` / `ComposerState.language`): フルの投稿画面のトップバーの Post / Save の左の `LanguageButton`
  (言語のアイコン + `JA` 等のコード、未指定なら「Auto」。色はツールバーと同じ `ComposerIconColors` で、選んでいれば on、Auto は off。
  クイック投稿バーには出さない)。押すと翻訳先の設定と同じラジオボタンの
  ダイアログ (`ChoiceDialog`) で一覧: Auto / アカウントの投稿の言語の設定 (`verify_credentials` の `source.language`、
  `CurrentAccount.defaultLanguage`)・端末の言語・選んでいる言語 (`preferredPostLanguages`) / 区切り / 残りの ISO 639-1
  (`postLanguageCodes`、表示名の順) (`PostLanguageTest`)。
  * Auto (`null`) は `language` を送らない。サーバは 4.x ならアカウントの投稿の言語の設定 → 無ければ UI の言語 (`valid_locale_cascade`)、
    3.5 は本文から推定する。空文字も同じ扱いだが送らない。
  * 編集はポストの言語 (`Post.language`) で始まり、変えれば `PUT` で送る。`null` のままなら送らず、サーバはポストの言語を保つ。
  * 新しい下書きの最初の値は設定 (アカウントごと、Posting →「既定の言語」`AccountSettings.defaultLanguage`。`null` = Auto) で、設定の
    画面も同じダイアログ (`LanguageDialog`)。`ComposerSession` が公開範囲と同じく、最後に自動で入れた値 (`appliedLanguage`) から
    ユーザーが選び直していなければ入れる (設定を変えたときも追従)。編集では入れない。保存は `default_language` (Auto は `"auto"`、
    `postLanguageCodes` に無い値は読めない扱い)。
* 二重投稿の防止: 同じ内容の再送は同じ `Idempotency-Key` を使う (内容を変えたら新しいキー)。
* フォームの組み立ては `PostDraft.toFormParams()` (`data/mapper/DraftMappers.kt`)。テストは `PostLengthTest` / `PostDraftTest` /
  `DraftMappersTest`。
* **返信**:
  * 返信先は下書きの一部 (`ComposerState.inReplyTo`)。**返信と通常の投稿で下書きを分けない** (アカウントごとに 1 つ。パネルは別)。
    **返信先が付くのは返信ボタンを押したときだけ** (ポスト画面を開いただけでは付けない。以前の X 風の「自動の返信」は外した)。
    返信ボタン (`onReply`) は `session.startReply(post)` + `QuickPostBarState.requestInput()` (バーにフォーカス)。
    返信中に別のポストの返信ボタンを押すと返信先を上書きし、本文は残す。プロフィール (バーが無い) は `startReply` → `Navigator.openComposer()`。
  * `startReply` は宛先 (`@作者 @メンション先 `、自分は除く) を本文に入れ、公開範囲を返信前の値と返信先の狭い方にし、返信先の CW を
    引き継ぐ。ユーザーが書いた本文・選び直した値は変えない。`cancelReply` (✕) は自動で変えたもののうち変えられていないものを
    返信前に戻す。計算は純粋関数 (`domain/model/Reply.kt`: `replyMentions` / `replyVisibility` / `startReply` / `cancelReply` /
    `isUntouched`、`ReplyDraftTest`)。`ReplyMemory` が「返信前の値」と「自動で入れた値」を持つ。
  * 表示: バーは返信中なら本文の上に `ReplyTargetPreview` (縮小・本文 2 行・メディア 48dp・✕)。フル画面は `Composer(header = ...)`
    に `ReplyContext` (X の返信画面の形: `PostCard(ReplyContext)` + 縦線 + 「Replying to @acct」 + 投稿者行の右端に ✕)。
    どちらも入口に関係なく `inReplyTo` だけで決まる。本文欄の文言は「Post your reply」。
  * ポスト画面はストリーミングを受けないので、自分の返信は `published` から `insertReply` (`ReplyList.kt`、深さ優先の順で
    返信先の子孫の末尾へ) で足し、返信先のリプライ数を +1 する。
* **引用**: アクション行のブーストの長押し (`PostCallbacks.onQuote` → `PostActionRow(onQuote)`) で、下書きの引用先 (`ComposerState.quote`、`ComposerSession.startQuote`) にする。返信と同じく
  下書きの一部で、返信先とは独立 (両方付けられる)。バーのある画面 (タイムライン・ポスト) はバーにフォーカス、無い画面は
  投稿画面を開く (`quoteInComposer`)。表示は返信と逆に本文欄の下 (`QuoteTargetPreview`、✕ で外す。フル画面は
  `Composer(belowText = ...)`)。送信は `PostDraft.quotedStatusId` → `quoted_status_id`。編集では変えられない。
  * 引用できるかは Status の `quote_approval.current_user` (`Post.quotePermission` / `Post.quotable`、`MappersTest`)。
    automatic / manual (承認待ちになる) だけ引用でき、denied / unknown / 項目が無い (4.5 未満のサーバ。3.5 で確認) は不可。
    不可のポストでも長押しは受けて何もしない (`longClickEnabled = false`。振動も無し)。受けないと離したときにブーストになる。
  * 未実装: 引用の承認方針 (`quote_approval_policy`) の指定、manual (承認待ちになる) の事前の表示。
* **他アプリからの共有** (`ui/share/`): `ACTION_SEND` (`text/plain` / `image/*` / `video/*`) と `ACTION_SEND_MULTIPLE`
  (`image/*` / `video/*`) を `ShareActivity` で受け、`ComposerScreen` を出す。
  * **MainActivity とは別の Activity**: 標準の launchMode なので共有元のタスクに積まれ、投稿・破棄で `finish()` すると共有元に
    戻る (MainActivity は singleTask で、受けると Quasar のタスクに移ってしまう)。`taskAffinity=""` は共有元が `NEW_TASK` を
    付けてきたときに MainActivity のタスクに積まれないため。投稿できたら Toast「Posted」。
  * **下書きは `DraftStore` と別** (`ShareViewModel` が開いたときのアカウントの `AccountUiContext.composerSession` で作る。開いている間に
    MainActivity で切り替えても追わず、そのアカウントがログアウト・ログインし直されたら閉じる。この画面でのアカウントの選択は未実装)。書きかけの投稿・返信先と混ざらない。
    閉じるときは変更があれば破棄の確認 (`keepDraftOnClose = false`)。プロセスの再生成では intent から入れ直す。
  * 中身の解釈は純粋関数 (`SharedContent.kt`、`SharedContentTest`): 本文は `EXTRA_SUBJECT` (ページのタイトル) + 改行 +
    `EXTRA_TEXT` (含まれていれば本文だけ)。メディアは `EXTRA_STREAM` (無ければ ClipData)、重複を除いて順を保つ。
    `text/` の共有では URI を使わない (共有シートのサムネイル用に ClipData に画像が入っていることがある)。
  * **URI は `content://` で自分の provider でないものだけ** (`isSafeSharedUri`)。`file://` や自分の provider の URI を受けると、
    共有元が読めないこのアプリのデータ (トークン等) をこちらの権限で読んでサーバに送ってしまう。捨てた分と上限の枚数を
    超えた分は「N 件のファイルを添付できませんでした」(`ComposerScreen(notice = ...)`)。extra が壊れていても落とさない。
  * 添付の枚数・サイズの検査は追加した時点の上限で行うので、`ComposerSession.awaitLimits()` (サーバ情報の取得を待つ) の後に添付する。
  * URI を読める (一時的な許可) のは `ShareActivity` が生きている間なので、開いたらすぐアップロードする (Photo Picker と同じ)。
  * 未ログインはログインを促し、MainActivity を開く (共有の中身は引き継がない)。
  * 確認: `adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "hello" -n <pkg>/es.aria_on_the_planet.quasar.ui.share.ShareActivity`。
    adb から渡した `content://` は shell の権限なので読めない (メディアの経路は実際のアプリから共有して確かめる)。
  * 未実装: Direct Share (共有シートのおすすめ)、音声の共有、共有した下書きを `DraftStore` に移して後で続ける、この画面で投稿するアカウントを選ぶ。
* **共有された URL を開く** (`ui/openlink/`): 共有シートに「Quasar で開く」(manifest の `<activity-alias android:name=".OpenLink">`、
  MainActivity の別名) を「Quasar で投稿」(`ShareActivity`) と別の項目として出す (Instagram の「ストーリーズ / フィード」と同じ仕組み)。
  * 受けるのは MainActivity (singleTask) なので Quasar のタスクで開き、「戻る」は元の画面 (タイムライン等) に戻る。別名で
    来たかは `intent.component` のクラス名 (`isOpenLinkShare`)。`text/plain` は URL かどうかで絞れないので、URL の無い共有でも
    項目は出る (開くものが無ければ Toast)。
  * 開く対象は純粋関数 `linkQueryOf` (`OpenLinkTest`): `EXTRA_TEXT` → `EXTRA_SUBJECT` の順で最初の http(s) の URL、無ければ
    `@user@domain`。タグのページ (`/tags/名前`・`/tag/名前`) は検索で引けないので `hashtagOfUrl` で直接 `Route.Hashtag`。
  * それ以外は `Route.OpenLink(query)` を積み、`/api/v2/search` (`resolve=true`) で引けたら自分を `Route.Post` / `Route.Profile` /
    `Route.Hashtag` に置き換える (すぐ下が同じ画面なら外すだけ)。見つからない・失敗はその画面で理由 + ブラウザで開く (+ 再試行。401 / 403 なら「ログインし直す」も)。
  * MainActivity → `QuasarNavHost(externalLinks)` は Channel (画面ができる前に受けた分も溜まる)。未ログインなら Toast。
  * 確認: `adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'https://...' -n <pkg>/es.aria_on_the_planet.quasar.OpenLink"`。
* **ホームの画面のショートカット** (`ui/shortcut/`): アプリのアイコンの長押しに、ログインしているアカウントごとに「そのアカウントで
  ホームを開く」を出す (動的ショートカット。`ShortcutManagerCompat`、依存は core-ktx のみ)。
  * 出すのは `StoredAccounts.shortcutAccounts()`: 最後に使った順 (`recentKeys`) の最大 4 つ (足りなければ使っているアカウント → 一覧の順)。
    名前は短い方が表示名 (`:shortcode:` を除く。`shortcutName`、`AccountShortcutsTest`)、長い方が `@user@host` (同じ人の複数の
    アカウントは表示名が同じことが多い)。ID は `account-home:<AccountKey>`。
  * アイコンはアカウントのアイコン (`avatar_static`) を adaptive icon の見える範囲 (108dp の中央 72dp) いっぱいに、端末の dynamic color
    (`dynamicLightColorScheme`) の primaryContainer の面に載せたもの。読めなければ `Symbols.Filled.Person` を onPrimaryContainer で描く
    (`ImageVector` を `toPath()` で `android.graphics.Canvas` に描く `drawImageVector`。Compose の外で動く)。画像は `loadImageBitmap`
    (`ui/component/image/`。Coil はここだけ)。システムは渡した Bitmap を持ち続けるので、壁紙の色の変化に追従するよう**前面に来るたび**
    (`ProcessLifecycleOwner` の onStart) と一覧・表示用の情報が変わったときに `setDynamicShortcuts` で出し直す (前面ではレート制限に掛からない)。
  * `setActivity(MainActivity)` を明示する (debug ではギャラリーもランチャーに出るので、付けないとギャラリーのアイコンに付く)。
  * ホームの画面に置いた (pin した) もの: ログインしたままなら名前・アイコンを `updateShortcuts` で合わせ、ログアウトしたら
    `disableShortcuts` (押すと「このアカウントはログアウトしています。」)。キーは使い回さないので戻すことは無い。
  * 押すと MainActivity (singleTask) の `onNewIntent` に `ActionOpenAccountHome` + キーが届く: `AccountManager.switchTo` で切り替え
    (画面はタイムラインのホームから作り直される)、使っているアカウントなら `QuasarNavHost(homeRequests)` がバックスタックを `[Timeline]`
    に戻し、`TimelineScreen(showHomeRequests)` がドロワーを閉じてホームのカラムへ (一覧の位置はそのまま)。無いキーなら Toast。
    MainActivity は exported なので他のアプリも同じ intent を投げられるが、できるのは切り替えとホームを開くことだけ (キーは端末内の UUID)。
  * 確認: `adb shell cmd shortcut get-shortcuts --flags 15 <pkg>` (出ている内容・pin・無効化)、押したときの動きは
    `adb shell am start -f 0x10000000 -a es.aria_on_the_planet.quasar.action.OPEN_ACCOUNT_HOME -n <pkg>/es.aria_on_the_planet.quasar.MainActivity --es es.aria_on_the_planet.quasar.extra.ACCOUNT_KEY <キー>`。
  * 未実装: 投稿・検索等の操作のショートカット、ランチャーのテーマのアイコン (モノクロ) への対応の確認。
* **未実装**: 下書き保存 (TODO: 永続化して、ログインし直し・プロセスの終了をまたいで残す。今はどちらでも消える)、
  ハッシュタグの補完、
  最後に選んだ言語を覚えること (今は下書きごとに設定の既定の言語から)、予約投稿。

## 通知の確認 (Android の通知。`ui/pullnotification/`)

Web Push は無く、WorkManager の定期実行 (アプリ全体で 1 つ、`PullNotificationWorker`) で通知を取りに行き、未読のものを Android の通知に出す。
設定はアカウントの設定の「通知」(`Route.SettingsNotifications`): オン / オフはアカウントごと (`AccountSettings.pullNotifications`、既定オフ。
オンにするときに `POST_NOTIFICATIONS` を求め、断られたらオンにしない)、間隔は端末共通 (`DeviceSettings.notificationCheckInterval`: 15 / 30 / 60 / 120 分)。

* **未読 = Mastodon Web と共有の読んだ位置 (`/api/v1/markers` の `notifications`) より新しいもの**。Web が読んだ位置を書くのは、タブが見えていて
  通知の欄の先頭を表示しているとき (5 分おき + 閉じるとき。`main` の `actions/markers.ts`・`reducers/notification_groups.ts` で確認)。
  Web で読んでから消えるまで最大 5 分 + 確認の間隔だけ遅れる。
* 状態はアカウントごとの `NotificationReadStore` (`notification_read_<AccountKey>`。`AppContainer` がキーごとに 1 つ持ち、画面と Worker が共有。
  ログアウト・起動時に一覧に無いものは消す): Quasar の中で読んだ位置 (`localReadId`)・サーバの位置として最後に知った値 (`serverReadId`)・
  Android の通知に出した一番新しい通知 (`notifiedId`)・最後に位置を送った時刻。読んだ位置は `localReadId` と `serverReadId` の新しい方。
* **確認 1 回分** (`PullNotificationChecker`。アプリが前面 = `ProcessLifecycleOwner` が STARTED なら何もしない): marker を読む → 読んだ位置までの
  Android の通知を消す → 読んだ位置と `notifiedId` より新しい通知を v1 の `since_id` で 40 件まで取り、10 個まで出す。使っていないアカウントの
  依存 (`AccountContext` = キャッシュの DB) は作らない。オンにした時点の一番新しい通知を `notifiedId` の基準にし (前からある未読はまとめて出さない)、
  オフにしたら基準を消す (`PullNotificationScheduler`)。失敗はログだけで次の回に任せる。
* **通知のカラムで読んだ位置** (`NotificationReadTracker`、`TimelineViewModel.trackNotificationsRead`。カラムが見えていて画面が前面の間だけ):
  Web と同じく一覧の先頭を表示しているときの一番新しい通知までを読んだことにし、手元の値を進めてその位置までの Android の通知を消す。サーバに送るのは、
  カラムを開いたとき (開いている間に先頭に来たときも) に 1 回だけ、まず marker を読んでそれより進んでいて、前に送ってから 5 分以上のとき
  (`shouldSendMarker`)。Worker は手元の値も見るので、送る前に裏に回っても Quasar で見た通知は出ない。
* **見た目** (`PullNotificationPoster`。X のアプリの記憶から。細部は今後詰める): 大きいアイコンはした人のアイコン (丸く切る)、補足 (subText) は自分の
  `@user@host`。メンションは題名が名前・本文がポスト、それ以外は題名が通知のカラムと同じ文 (`notification_*`)・本文が対象のポストの抜粋 (CW があれば
  警告文)。同じポストへのお気に入り・ブーストとフォローは 1 つにまとめ (`groupForSystem`)、後の確認で来た分も同じ通知に足す (した人の ID を通知の
  extras に持つ)。アカウントごとに通知のグループ + まとめの通知 (InboxStyle)。小さいアイコンは `ic_notification` (ランチャーの単色アイコンの余白を除いたもの)。
  * まとめの通知の中身は手元で求める (`notify` / `cancel` の直後は `activeNotifications` にまだ反映されていないことがある)。
* **チャンネル**: アカウントごとの `NotificationChannelGroup` (ID `pull:<AccountKey>`、名前 `@user@host`) に種類ごと (`PullNotificationKind`: メンション /
  引用 / ブースト / お気に入り / フォロー / フォローリクエスト / 投稿 / アンケート / 編集 / その他) のチャンネル。確認をオンにしているアカウントの分だけ作り、
  オフ・ログアウトしたら消す (中の通知も消える。同じ ID で作り直すとユーザーが変えた設定は戻る)。重要度はメンションだけ高 (画面の上に出す)、編集・その他は低。
* **タップ**: `ActionOpenNotification` の intent で MainActivity へ。そのアカウントに切り替え、`[Timeline, Post / Profile]` にする (複数人のフォロー・まとめの通知は
  通知のカラム)。要求は MainActivity の `MutableStateFlow` に置き、そのアカウントの `QuasarNavHost` が受け取ったら `null` にする (切り替えで作り直される前の
  画面は受け取らない)。
* 確かめ方 (エミュレーター): WorkManager は定期の作業を予定より前には動かさないので、`adb root` → `settings put global auto_time 0` → `date @<31 分後>` →
  `adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler <pkg> <job id>` (job id は `dumpsys jobscheduler` の `#PullNotificationWorker` の行)。
  出た通知は `dumpsys notification --noredact` の `tag=pull:...`。終わったら `auto_time 1` に戻す。
* 未実装: 通知のアクション (返信・お気に入り等のボタン)、X の見た目の細部の確認、Web Push。

## オンデバイス翻訳 (実験的機能。`:llama` + `data/translation/`)

PLaMo 3 Translate 0.8B (GGUF Q4_0) を llama.cpp で端末内で動かす。フレーバー `full` だけ (v1.4 から配布)
(`lite` は `createTranslationEngine` が null で、翻訳の表示・設定が出ない)。ポストの本文の上に X の形の「PLaMoで〇〇語から翻訳 (規約の第 5 条で、モデルの出力だと示す。省略させず折り返す) ·
原文を表示 / 翻訳を表示」(`PostTranslationBar`。順番待ち・訳している間は「翻訳中…」を薄くし、その上を濃い帯が流れる = `Modifier.shimmer`)、言語ごとの扱い (自動で翻訳 / ボタンを表示 / 表示しない。「その他の言語」+ 違う扱いの言語の一覧)・翻訳先は設定の「実験的機能」→「翻訳」。状態はアプリ全体で
1 つの `PostTranslationStore` (`LocalPostTranslations`。アカウントを切り替えたら訳・言語の推定の結果を捨てる = `clearResults`)。モデルは最初に訳すときに読み、2 分使われなければ解放する。
**裏に回ったら (`ProcessLifecycleOwner` の onStop) すぐ解放して前面に戻るまで訳さず、`onTrimMemory` (RUNNING_LOW 以上、
UI_HIDDEN を除く)・`onLowMemory` でも解放する** (約 600MB を持ったまま裏にいるとアプリごと終わらされやすい)。訳しかけは順番待ちに戻す。
**設計・実験の結果・確かめ方は [docs/translation-ondevice.md](docs/translation-ondevice.md)**。以前の ML Kit + サーバー側翻訳の
設計は `origin/translation` ブランチの `docs/translation.md`。

* 流れ: `toTranslatableHtml` (本文の HTML を簡略化) → `plamoTranslationPrompt` (PFML3) → `LlamaModel.generate` (`:llama`) →
  `restoreTranslatedHtml` (検査して戻す。崩れていたら null) → `EmojiText(isHtml = true)`。長い本文 (HTML で 800 文字超) は
  `TranslatableHtml.split` で段落・`<br>` の切れ目で分けて 1 つずつ訳し、それでも上限で切れたら「一部を翻訳」と出す。変換は純粋関数で、
  `PlamoPromptTest` / `TranslatableHtmlTest`。**挙動を変えたらテストとドキュメントの実験結果の節も直す**。
* 言語の無いポスト (Misskey は送ってこない) は本文から端末の TextClassifier (`detectLanguage`) で推定する
  (`detectPostLanguage`、`LanguageDetectionTest`)。`PostTranslationStore` が裏で推定してから翻訳の表示を出す。
* **ポストの本文は他人が書いたものなので、本文の `<|plamo:…|>` でプロンプトの構造を変えさせない**。llama.cpp の PLaMo 3 の
  トークナイザは `parse_special = false` でも制御トークンにするため、ユーザーの文字列は `neutralizeSpecialTokens` で崩し、
  JNI は特殊でない断片から制御トークンが出たら生成しない。llama.cpp を上げたら `llama-tokenize --no-parse-special` で挙動を確かめる。
* 本文は平文ではなく簡略化した HTML で渡す (平文だとハッシュタグが訳され、絵文字が動く)。カスタム絵文字は `<img alt=":x:">`。
  メンション・ハッシュタグ・URL のリンクは訳されていても元の `<a>` に戻す。
* モデルは APK に入れず、設定の「翻訳」をオンにしたときに Hugging Face からダウンロードする (`TranslationModelFiles`。
  リビジョンを固定し、sha256 を確かめてから使う。OS の DownloadManager で、アプリが終わっても続き通知に進み具合が出る)。
  置き場所は `Android/data/<pkg>/files/models/` (バックアップ・端末間の移行から除外)。オフにするときにモデルも消せる。
  adb で置いても大きさが合えば使う (ディレクトリはアプリに作らせる。adb shell で作ると読めない)。
* `:llama` は llama.cpp の CPU の版を実行時に選ぶので、full は `useLegacyPackaging`。OpenMP は使わない (ggml のスレッドプール)。
* Snapdragon の NPU (Hexagon) は `local.properties` の `quasar.hexagonSdk` (Hexagon SDK のパス) を書いたときだけビルドに入る
  (SDK は snapdragon-toolchain の Docker イメージから取り出し、`StudioProjects` の下 (例 `~/StudioProjects/hexagon-sdk`) に置く。手順はドキュメント)。OnePlus 13 でアプリの中から動くことを確認済み。訳文は CPU と
  同じで、プロンプトは約 4 倍速く、生成は約 25% 遅い。CPU の使用時間は約 70% 減る。`LlamaParams.cpuOnly` / ギャラリーの
  `--es device cpu` で CPU だけ。
* **Hexagon v73 の一部 (8s Gen 3/4・7 Gen 4 等。FP16 の HMX が無い) は HMX を使うと訳文が壊れる** (Nothing の 8s Gen 4 で確認。
  llama.cpp #29473 / #31645、修正の PR #29740 は未マージ) ので、JNI が版を調べて v73 では HMX を切る (HVX のみ)。v73 未満・不明なら
  Hexagon のバックエンドを外して CPU で動かす。llama.cpp を上げたら #29740 が入ったかを見て、v73 の実機で確かめる。

## キャッシュ (`data/cache/`)

* Room の 1 テーブル (`cache_entries`: 種類 + ID → API の JSON (DTO そのまま)・版・取得時刻)。種類 (`CacheKind`) は
  Status (ブーストは中身だけ) / Account / Relationship (ID は相手) / Context (スレッドの ID の並び) /
  AccountPosts・PinnedPosts (プロフィールの投稿一覧の最初のページ・ピン留めの並び。ID はアカウント。`PostListEntry` =
  外側の ID・中身の ID・ブーストした人で、`EntityCache.postList` がブーストの外側を組み立て直す)。
  スキーマが変わったら移行せず作り直す (`fallbackToDestructiveMigration`)。スキーマの JSON は `app/schemas/`。
  * **アカウントごとに別の DB**: `cacheDir/api-cache/<AccountKey>/api-cache.db` (`CacheDatabase.create(context, key)`)。`AccountContext`
    が持ち、開いたら `trim()`、`close()` で閉じる。ログアウトでディレクトリごと消す (`CacheDatabase.delete`)。起動時に一覧に無い
    アカウントのものと、分ける前の `api-cache/api-cache.db` を消す (`deleteOthers`。キャッシュなので移さない)。
    設定画面では「キャッシュ」に数えられ、「キャッシュを削除」・
    容量不足のときの OS の削除の対象 (バックアップ・端末間の移行の対象外)。本体・`-wal`・`-shm` がばらけて消されないよう、
    アカウントのディレクトリに `StorageManager.setCacheBehaviorGroup` を付けている。起動中に消されても落ちず (開いたままのファイルを使い続ける)、
    次の起動で作り直すことをエミュレーターで確認済み (`adb shell pm trim-caches 999G`)。
  * 耐久性は要らないので WAL + `synchronous = OFF` (コールバック `onOpen` で設定。fsync しない)。`synchronous` は接続ごとの設定で、
    書き込みに使う主接続だけが OFF になる (WAL の読み取り用の接続は端末の既定のまま。書かないので関係ない)。確かめるときは
    トランザクションの中で `PRAGMA synchronous` を読む (外で読むと読み取り用の接続の値が返る)。
* **書き込み**: Repository が取得・操作の結果を `EntityCache` に書く。タイムライン・ハッシュタグ・通知 (一覧はキャッシュ
  しないが中のポスト・アカウントは書く)・プロフィールの投稿 / ピン留め・フォロー一覧・スレッド・関係・投稿 / 編集の応答。
  引用先の Status は持つが、引用先がさらに引用しているものは持たない (`collectEntities`。その引用は ID だけの浅い形で、
  ポスト画面が期限内のキャッシュを使うと引用の中身が出ず、完全な形も上書きしてしまうため)。
  ストリーミングは `StreamingClient` が DTO のうちに書く (`decodeStreamMessage`。update / status.update / notification の中身。
  版は受け取った時点、delete はキャッシュから消す)。
  * **版 (CAS)**: リクエストを出す直前に `cache.issue()` (`VersionClock`: 実時刻ミリ秒、プロセス内で必ず増える) で版を取り、
    結果を書くときは保存済みより版が新しいときだけ書く (`selectNewer` / `CacheDao.putNewer`)。先に出した取得の応答が後から
    届いても、その後の操作の結果を巻き戻さない。Mastodon の応答には「いつの状態か」が無いので、出した順で決める。
    **書く経路は必ず版を通す** (どれか 1 つでも素通しで書くと古い値が入る)。
  * 操作 (ブースト・お気に入り・ブックマーク・投票) は**成功した応答だけ**を書く。見込みの反映は今までどおり各 ViewModel の
    一覧 (`PostActionController`) で、Room には書かない。
  * 関係が変わった (フォロー・フォローリクエストへの返事) ら相手のアカウントを無効化 (`fetchedAt = 0`、中身は残す)。
  * 失敗 (DB・JSON) は `EntityCache` の中でログに出して握りつぶす (API の結果は使える)。読めない値は無かったことにする。
* **読み**: ポスト画面・プロフィール・通知のまとめの中身。初めて開いたときにキャッシュを先に出し、期限
  (`CachePolicy`: ポスト 1 分・アカウント 5 分・関係 2 分) 内なら取りに行かない。引っ張って更新は期限に関わらず取り直す。
  * ポスト画面: 本体が期限内ならスレッド (`/context`) だけを取る (スレッドは開くたびに取る)。取得中は返信欄にインジケータ。
    404 / 410 ならキャッシュからも消して「読み込めない」表示に戻す。裏の取得では引っ張って更新のインジケータは出さない
    (`isRefreshing` と `isLoading` を分けている。プロフィールも同じ)。
  * プロフィール: アカウントはポストの投稿者・通知等で入っていることが多い。投稿一覧・ピン留め・familiar followers は毎回取る。
    投稿一覧 (Posts タブ) の最初のページとピン留めは、前に開いたときの並びを取得が終わるまで先に出す (`PagedFeed.showCached`。
    ピン留めは一覧の上に入るので両方読んでから一緒に出す)。取得の結果は `mergeRefreshedPosts` (`TimelineItemTest`) で当てる:
    ページの範囲は取得の中身にし、それより古いキャッシュの分は残す。キーが保たれるので読み進めていた位置はずれず、先頭に
    いれば `StickToTopEffect` で新着を見せる。ページが `limit` 件に満たない (それで全部) か、キャッシュの最新まで届かない
    (間に区間がありうる) ときは置き換える。Media・お気に入り・ブックマークのタブはキャッシュしない。
    * キャッシュの読み出し (`AccountRepository.cachedPostList`) は全体を `Dispatchers.Default` で行い、Main に戻るのは最後の 1 回だけ。
      Room と JSON の変換を行き来するたびに Main に戻ると、画面の組み立て中の Main を毎回待って 500ms 以上かかり、testbed の
      API に負けて出なかった (debug ビルド・エミュレーター)。今の形での計測 (エミュレーター、15 件・34KB): 読み出し自体は
      debug で約 12ms (うち JSON のデコード 7ms)、benchmark で約 3ms。Main に戻るまでは debug で 60〜150ms (ほぼ画面の最初の
      フレームの組み立て待ち)、benchmark では温まった後 約 10ms で、遷移の最初のフレームから一覧が出ている。
    * familiar followers は後から届いて見出しが伸びる。`CollapsingHeaderState` は畳み切っている間に見出しの高さが変わったら
      畳んだままにする (一覧ごと下へずれないように)。
  * まとめの中身: 通知を取ったときにポストが入っているので、期限切れ・無いものだけを取る。
* 上限: DB を開いたとき (`AccountContext` を作ったとき) に種類ごとに古い分を消す (`CachePolicy.MaxEntries`)。中身はログイン中の
  ユーザーから見た状態なので、アカウントをまたいで使わない (DB がアカウントごと)。
* テスト: 純粋関数は `CacheMergeTest` / `VersionClockTest`、SQL は計装テストの `CacheDaoTest` (下記「開発メモ」)。
* 未対応: 一覧 (タイムライン・通知。プロフィールの投稿一覧は最初のページだけ) は Room を見ない (画面をまたいだ操作の反映は揃わない)、起動時に前回の一覧を出すこと。
  削除は消すだけで印を残さないので、削除の前に出した取得の応答が後から届くと書き戻されうる (次に開いたときの 404 で消える)。

## 自動更新 (Streaming API)

* `StreamingClient` (`data/streaming/`) が OkHttp の WebSocket で `wss://<configuration.urls.streaming>/api/v1/streaming`
  に 1 本接続し、設定 (`StreamingSettings`、カラムごとのオン / オフ) でオンのカラムの分を購読する: `user` (ホーム + 通知。
  どちらかがオンなら)・`public:local`・`public`。グローバルは流量が多いので既定はオフ。オフのカラムは新着・再接続時の補完を
  受けない (同じ `user` で Home 宛ての新着が届いても足さない。削除・編集はどのカラムにも当てる)。対応は `streamChannelsFor` /
  `streamedTimelinesFor`。`stream()` は設定が変わると接続し直す (全部オフなら接続しない)。
  認証は `Authorization: Bearer`。
* 切断されたら 1 秒から倍々 (最大 60 秒) で再接続し続け、接続のたびに `StreamEvent.Connected` を流す。
  メッセージの解釈は純粋関数 `parseStreamMessage` (payload は JSON 文字列なので二重デコード)。
* 前面のみ: `TimelineScreen` が `repeatOnLifecycle(STARTED)` で `TimelineViewModel.stream()` を collect する。
  gap の読み込みボタンは下方向に読むので下向き矢印。
  背面に回る・別画面を開くと切断し、戻ると再接続して補完する。
* 構成 (変更時はこの分担を保つ):
  * 一覧の書き換えは純粋関数: `applyStreamEvent` (タイムライン / 通知)、`applyNewerPage` (補完、gap を挟むかの判断)、
    `applyNotificationBackfill` (通知の補完、1 ページ埋まったら `null` = 読み直し)、`fillGap`。
    `ui/feed/TimelineItem.kt` / `ui/notification/NotificationGrouping.kt`。
  * 段取りは `TimelineSync` (`ui/timeline/TimelineSync.kt`): どのカラムに当てるか、`since_id` に何を使うか、読み込み前・
    読み込み中のカラムを飛ばす、取得失敗は `onError` に報告して一覧はそのまま。取得は関数で受け取るので、偽物の取得関数で
    テストする (`TimelineSyncTest`)。ストリームとカラムの対応は `streamChannelsFor` / `StreamChannel.timelineType`。
  * `TimelineViewModel` は `TimelineSync` を組み立てて `stream()` / `fillGap()` から呼ぶだけ。
* ポスト一覧の要素は `TimelineItem` (`PostItem` / `Gap`)。各イベントの反映 (gap は位置を保って素通し):
  * `update` → `mergeNewerPosts` (ID 順の位置へ挿入、既知 ID は無視)、`delete` → `removePost` (ブーストも)、
    `status.update` → `replaceEditedPost` (ブーストの外側は保つ)。
  * `notification` → `prependNotification(isSingleNotification = true)`。ストリームの通知は v2 の `group_key` で既存グループへ
    合流 (件数 +1、移動して先頭へ)。グループの最新通知 ID 以下なら取り込み済みとして無視。ユーザー単位の行への吸収・作り直し、
    メンバーが複数人グループになったら行から外す (閾値未満なら単体に戻す) も行う。
* 抜けの補完: `Connected` のたびに、各カラムの最新 ID 以降を `since_id` で取得して加える。
  * ポスト (Home / Local): 1 ページ (40 件) 埋まったら間に未取得区間がありうるので、`mergeNewerPostsWithGap` で
    「取得分 → gap (読み込みボタン) → 補完前の一覧」と並べる。gap の下端は補完に使った `since_id` (補完中にストリームの新着が
    先頭に入っても位置がずれない)。ボタンで `max_id = gap.maxId`・`since_id = gap.sinceId` を取得し `fillGap` で上側から
    40 件ずつ埋める (40 件未満なら gap を消す)。
  * 通知: `prependNotificationGroups` (件数は総数で置き換え)。1 ページ埋まったら gap は作らず丸ごと読み直す。
* 最大件数: ストリームの新着・再接続時の補完で一覧が伸びたとき (`PagedFeed.updateList(addsNewer = true)` の `trim`) に、
  **一覧の先頭を表示していれば** 古い側を捨てる。ポストは `MaxTimelinePosts` = 400 件 (`trimTimeline`、gap は数えず末尾に
  残った gap も捨てる)、通知は 400 行。捨てたら次ページの `max_id` を残った末尾から求め直すので、下へスクロールすれば読み直せる。
  * 先頭にいるかは `TimelineScreen` が各カラムの `LazyListState` から `TimelineViewModel.setAtTop` → `PagedFeed.setAtTop` で伝える。
    先頭にいない間は切り詰めず (上限なしで伸びる)、先頭に戻った後の新着でまとめて捨てる。下を読んでいる最中に捨てると、見ている
    位置が残った末尾まで引き戻される (400 件を超えて読み進めた状態でブックマークすると戻る不具合があった)。
  * 読み進めて伸ばした分 (loadMore)・削除・差し替え (ブースト等の反映 `updatePosts` は `updateItems`、ブロック・編集・
    ストリームの削除・編集)・gap の読み込みでは捨てない。
* 表示: 先頭にいるときに先頭へ新着が入ったら `StickToTopEffect` で先頭に留まって見せる (新着は `animateItem` で現れ、
  下の項目が押し下げられる)。読み進めている途中は LazyColumn がキーで位置を保つ。項目の出入りは `Modifier.animateItem()`。
  * 再接続時の補完で入った分は、先頭にいても先頭に留まらず、読んでいたポストの位置を保って上に入れる (1 ページ埋まれば
    「取得分 → gap → 読んでいたポスト」で、上へスクロールすると gap と新着が出る)。`TimelineSync.backfill` が
    `updateList(stickToTop = false)` で書き、`FeedState.stickToTop` → `PostList(stickToTop)` → `StickToTopEffect(enabled)`。
    フラグは一覧と同じ状態に持つ (別の状態にすると、どの先頭の変化に当てるかがずれる)。ストリームの 1 件ずつの新着は今までどおり。
    通知の補完 (1 ページ埋まったら読み直し) と引っ張って更新 (一覧を置き換え) は対象外。
* 未対応: グローバルの自動更新、背面での受信 (Web Push)、通知の gap、通知の削除イベント。

## 設定

* 設定は**端末共通** (`DeviceSettings`) と**アカウントごと** (`AccountSettings`) に分かれる (`domain/model/settings/`。分け方は
  [docs/multi-account.md](docs/multi-account.md) の「設定の分け方」)。新しく足したアカウントは既定値から始まる (コピーしない)。
  * 端末共通: ポストのメニューに出さない項目 (`hiddenPostMenuItems`)・翻訳 (`TranslationSettings`: オン / オフ・言語ごとの扱い (`defaultMode` + `languageModes`)・訳す先。翻訳のあるビルドだけ
    設定画面に出る)・表示 (`DisplaySettings`)・確認する操作 (`Set<ConfirmTarget>`、既定は自分のポストの編集の保存・削除して再編集・削除・フォローリクエストの拒否 = `DefaultConfirmations`)・
    予測型「戻る」の動き (`PredictiveBackSettings`: 引いたときの最大のずれ・
    log の曲がり具合・遷移の長さ。保存・読み込みはできるが設定画面には出しておらず、今は既定値のみ。上級者向けの設定で出す想定)・
    種類の分からないメディア (`UnknownMediaSettings`: 投稿元のサーバーから直接読むか・大きさの上限 (従量制でない / 従量制 / データセーバー中)。実験的機能)・
    メディアのピッカーの種類 (`mediaPickerType`: Legacy / In-app (既定) / Embedded。使えない種類は近い方に落とす。実験的機能)・
    通知を確認する間隔 (`notificationCheckInterval`)。
  * アカウントごと: 通知の取得 API・カラムごとの自動更新 (`StreamingSettings`)・通知の確認 (`pullNotifications`。下記「通知の確認」)・新しい投稿の公開範囲 (`defaultVisibility`、`null` =
    アカウントの既定 `source.privacy`。ダイレクトは選べない)・新しい投稿の言語 (`defaultLanguage`、`null` = Auto)・大きな画像の圧縮・
    画像のメタデータの削除・メンションの候補のアイコン (`mentionSuggestionAvatars`)。
* 保存は `SettingsStore<S>` (`data/settings/`、Preferences DataStore)。端末共通は `AppContainer.deviceSettings` (`settings` のファイル)、
  アカウントごとは `AccountContext.settings` (`settings_<AccountKey>` のファイル。DataStore は 1 つのファイルにプロセスで 1 つしか
  作れないので、`AppContainer` がキーごとに 1 つ持つ。ログアウトで止めてファイルを消す)。項目ごとに 1 キーで、
  対応表は `SettingsPreferences.kt` の `DeviceSettingsSchema` / `AccountSettingsSchema` (純粋関数、`SettingsPreferencesTest`)。**項目を足すときはどちらかに 1 行足す**。
  キーの名前は分ける前 (1 つのファイル) のまま。
  * 移行: 分ける前の `settings` のファイルはそのまま端末共通のファイルとして読む。アカウントごとの項目は、保存しているアカウントのうち
    最初に設定を開いたアカウント (ふつうは起動時に使っているアカウント。ログアウト中だったなら次にログインしたアカウント) のファイルへ
    DataStore の移行 (`LegacyAccountSettingsMigration`) で写し、写せたら端末共通のファイルから消す。写した項目は上書きしないので、
    途中で終わってもやり直せる。移し終えた後に開いたアカウントは既定値から始まる。
  * 確認する操作は 1 つのキー (`confirm_targets`) にまとめるが、既定でオンのもの (`DefaultConfirmations`) だけは個別の
    boolean のキー (`confirm_edit_post` / `confirm_redraft_post` / `confirm_delete_post` / `confirm_reject_follow_request`)。まとめたキーに足すと、追加前に保存したユーザーにはオフで読めてしまうため。
  * キーが無ければ既定値。書き込みは変わった項目だけ (`SettingsSchema.writeChanges`)。`null` を値に持つ項目は番兵値
    (折りたたみ・fps は 0、公開範囲は `"account"`、言語は `"auto"`) で保存し、読めない値 (知らない列挙値・範囲外) はその項目だけ既定値。
    `null` 自体が値なので、decode は「読めない」と区別するため `Decoded` で包んで返す。
  * 読み込みは非同期: `settings: StateFlow<S?>` は読み込み前 `null` (作ったときから読み始める)。`QuasarAppContent` は
    端末共通の設定の読み込みまで中身を描かない (既定値で描いてから切り替わらない。アカウントごとの設定は待たないので、ログアウト中も
    同じに動く)。UI 以外は `loaded` (Flow) / `current()` で待つ (アカウントの設定: `TimelineViewModel` の自動更新・通知 API、
    `ComposerSession` の公開範囲、`AppContainer` の投稿欄の画像の扱い。端末共通: `PostTranslationStore`)。
* `QuasarAppContent` が `LocalDisplaySettings` (`ui/settings/`)・`LocalUriHandler` (外部リンク、`NewTaskUriHandler`) と
  `ActionConfirmationHost` を提供する。Activity の setContent は `QuasarAppContent(container)` で包む (MainActivity とデバッグ用ギャラリー)。
  表示設定の項目: `themeMode` (ライト / ダーク。下記「テーマ / 色」)、`longPostMaxLines` (長文の折りたたみ行数、null で無効)、
  `animateImages` (画像のアニメーション全体。オフなら他の 3 つに関わらず止める) / `animatePostEmojis` (ポストの中身の絵文字) /
  `animateOtherEmojis` (それ以外の絵文字) / `animateAvatars` (アイコン)。判定は `DisplaySettings.animates(ImageKind)`、
  `surfaceBlur` (一覧の上に浮かぶ UI の背景をぼかすか。既定オン) / `surfaceBlurRadiusDp` (ui では `surfaceBlurRadius: Dp`) /
  `surfaceBlurTintAlpha` (同じぼかしの半径と色味の濃さ。既定 6dp / 0.9)、`menuBlur` (︙のメニューのシートの背景をぼかすか。既定オン。
  半径・濃さは上と共通で、設定画面のスライダーはどちらかがオンなら動かせる)、`emojiAvatarAnimationMaxFps`、
  `columnLayout` (タイムラインのカラムの並べ方: `Auto` (既定。幅 840dp 以上で 2 カラム) / `Single` / `Double`)、
  `timelineNavigation` (タイムラインのタブの位置: `Top` (既定) / `Bottom`。上記「Timeline」。値は表示設定に持つが、設定画面は「実験的機能」のページ)、
  `hideTimelineTabsOnScroll` (スクロールでタイムラインのタブ (上のヘッダ / 下のナビゲーションバー) を隠す。設定画面は Display の「レイアウト」)、
  `composerEntry` (投稿の入口: クイック投稿バー / 投稿ボタン。下記「投稿」。設定画面は「実験的機能」のページ)、
  `avatarShape` (ユーザーのアイコンの切り取り: `AvatarShape.Circle` (既定) / `RoundedSquare` (角の半径は一辺の 20%))。
  アイコンの形は**必ず `avatarShape()` (`ui/component/user/AvatarShape.kt`) から取る** (`UserIcon` / `ComposerAccountIcon` の既定の
  `shape`)。例外としてクイック投稿バーのアイコンは設定に関わらず円 (`shape = CircleShape`)。背景色で縁取る枠は `avatarShape(ring = 縁の幅)` で角をアイコンと同心にする。
  `uiScale` (UI 全体の倍率) / `fontScale` (文字だけの倍率、`uiScale` と端末の文字サイズに重ねて掛かる)。どちらも 0.75〜1.25 を
  0.025 刻み (`DisplaySettings.ScaleRange` / `ScaleStep`、表記は「x1.0」「x1.025」)。`QuasarAppContent` が `LocalDensity` を `Density(density * uiScale, fontScale * fontScale)` に
  差し替えて効かせるので、Activity の作り直しは要らない。Compose の外で描くもの (埋め込みの Photo Picker) には効かない。
  倍率ごとのレイアウトの崩れはまだ直していない (タブ・アクション行等)。
  `actionRowScale` (ポストのアクション行 = リプライ・ブースト・お気に入り・ブックマークの行全体の倍率。1.0〜2.0 を 0.1 刻み、
  `PostRowScaleRange` / `PostRowScaleStep`。設定画面は Display の「ポスト」。`PostActionRow` が行の中だけ `LocalDensity` を差し替えるので、
  アイコン・件数の文字・余白・粒がまとめて大きくなる (アイコンと文字の比は変わらない)。`uiScale` に重ねて掛かる。公開範囲・︙のアイコン、ポスト詳細の行 (`reactionDetail`。「N boosts」等の文字で x2.0 では幅に収まらない) には掛けない)。
  `authorLineScale` (`PostCard` の投稿者の行 = 表示名・@acct・時刻・公開範囲・︙の倍率。範囲・刻みは同じ。アイコン・本文・上のラベル・ポスト詳細の本体・引用には掛けない)。
  どちらも `ScaledContent` (`ui/component/layout/`) で行の中だけ大きくする。**中から別のウィンドウ (シート・ダイアログ) を開くときは
  `UnscaledContent` で包む** (CompositionLocal はウィンドウに引き継がれ、︙のメニューのシートまで大きくなる。`PostMenu` が包んでいる)。
* **操作前の確認**: `LocalActionConfirmer.current.confirm(target)` (suspend) が、設定で確認する操作ならダイアログ
  (`ActionConfirmationHost` が描く `ConfirmDialog`) を出して答えを待ち、そうでなければすぐ `true`。新しい確認が来たら前のは
  取りやめ、呼び出し側のコルーチンがキャンセルされたらダイアログも消える。ブースト等は `rememberPostActionConfirmation`、
  投稿は `rememberConfirmedSubmit(session)` (クイック投稿バー・投稿画面の送信ボタン。編集なら `EditPost`、削除して再編集なら `RedraftPost`)、削除はポスト画面から使う。
  設定画面の Confirmations の「Posting」で投稿、「My posts」で編集・削除して再編集・削除、「Follow requests」で拒否の確認を切り替える。
* **ライセンス** (`Route.SettingsLicenses` / `SettingsLicense(id)`、`LicensesPage.kt`): 設定のトップから。翻訳のモデル (PLaMo。
  規約の第 4 条で規約の写しと「Built with PLaMo」が要る) / 同梱のソフトウェア / 依存のライブラリ。依存の一覧は
  `com.mikepenz.aboutlibraries.plugin.android` がビルド時に POM から `res/raw/aboutlibraries.json` を作る (ランタイムのライブラリは
  入れていない)。本文は SPDX の雛形なので MIT 等の著作権者は入らない。**Maven 以外のもの (ネイティブ・アイコン・モデル) を
  足したら `BundledComponent` と assets の本文も足す** (llama.cpp のタグを上げたら版と本文も)。
* **新しい投稿の公開範囲**: `ComposerSession` が「設定 → アカウントの既定」の順で入れる。最後に自動で入れた値
  (`appliedVisibility`) から変わっていたら (ユーザーが選び直した・返信で狭めた) 触らない。設定を変えたときも同様に追従する。
* **設定画面** (`Route.Settings` ほか、`Navigator.openSettings()`。入口はタイムラインのドロワー): AOSP
  (Android 17) の設定画面の形。ページ (`Route.Settings` / `SettingsDisplay` / `SettingsAnimation` / `SettingsTimelines` / `SettingsPostMenu` /
  `SettingsPosting` / `SettingsConfirmations` / `SettingsExperimental` (実験的機能。翻訳の入口 (翻訳のあるビルド)、種類の分からないメディア (`SettingsUnknownMedia`。投稿元のサーバーから直接読むか + 大きさの上限のスライダー (従量制でない / 従量制 / データセーバー中) + 警告)、メディアピッカーの種類 (Legacy / In-app / Embedded のダイアログ。使えない種類はグレーアウト)、タイムラインのタブの位置 (`timelineNavigation`)・投稿ボタンとバー (`composerEntry`)、ローカルネットワークへのアクセス (Android 17 以上。下記「targetSdk 37 (Android 17)」))) は他の画面と同じバックスタックに積む。
  トップは「アカウントの設定 (@acct@host)」(Timelines = 自動更新・通知 API / Notifications = 通知の確認 (間隔は端末共通だがここで変える) / Posting = 公開範囲・言語・画像の扱い・メンションの候補のアイコン。使っているアカウントの設定を
  読み書きする。末尾にログインし直す・ログアウト。ログアウト中は出さない) と「アプリの設定」(Display / Post menu / Confirmations / 実験的機能。端末共通) に分け、
  その下にライセンス。ページの中身はエントリの中で読む (`WithDeviceSettings` / `WithAccountSettings`)。
  変更は `SettingsStore.launchUpdate` (ストアのスコープで書くので画面を閉じても止まらない)。
  * 部品 (`ui/component/settings/`): `SettingsScaffold` (縮まない 56dp の `TopAppBar` に丸い戻るボタンと題名を並べる。Android 17 の
    設定も大きいタイトルは畳んだまま出さない)、`SettingsGroup`
    (見出し + `SegmentedListItem` を 2dp の隙間で並べ、まとまり全体を 20dp の角丸で切る。項目は 4dp の角丸)、
    `SettingsLazyScaffold` + `settingsGroupItems` (中身が LazyColumn の版。項目の多いページ = ライセンスの一覧。見た目は `SettingsGroup` と同じ)、
    `SettingsSwitchItem` / `SettingsSplitSwitchItem` (左は詳細ページ、縦線の右はスイッチ) / `SettingsNavigationItem` /
    `SettingsChoiceItem` (ラジオのダイアログ、`ChoiceDialog`) / `SettingsSliderItem` (スライダーのダイアログ、OK で決定)。 `SettingsFooter` はページ末尾の注意書き (AOSP の FooterPreference: 丸い面の情報アイコン + 控えめな文)。
  * 面の色は surfaceBright (背景は surfaceContainer)。`SegmentedListItem` の checked 版は選択中の色・形に変わるので、
    selected 系の色と `selectedShape` を通常と同じにしている (AOSP は面の色でオン / オフを示さない)。
  * 寸法・文字は Android 17 の SettingsLib (`android17-release` の `-v36` の expressive) と Pixel 11 (API 37) のエミュレーターの設定アプリを
    画素で測った値に合わせている: 戻るボタンの丸の左端 24dp (丸は surfaceContainerHighest・矢印は onSurfaceVariant)・題名 84dp (22sp)、見出しは Regular の 14sp で面より 8dp 内側・上 24dp /
    下 10dp、項目は最小 72dp (1 行も)・上下左右 16dp、アイコンは 40dp の枠の中央 + 12dp、遷移する項目に › を出さない、分割スイッチは
    18dp の › (`ArrowForwardIos`) + 8dp + 1dp × 40dp の `outline` の線 + 12dp、スイッチのオンの ✓ は primary。無効の項目は面の色を変えず、文字・アイコンを有効のときの色 (題名 onSurface・補足 onSurfaceVariant)
    の `disabledAlpha` (ライト 0.26 / ダーク 0.30。M3 の 0.38 ではない) で薄め、無効のスイッチは `settingslib_expressive_color_switch_*`
    の色 (`settingsSwitchColors()`)。色はライト・ダーク・無効 (オフ) とも測って一致を確認済み (無効でオンのスイッチは Android に例が無くソースの値のみ)。文字は字間 0・行の高さは書体のまま + font padding
    (`settingsText()`。M3 の lineHeight・tracking を使うと字間が広く、行送りが Android より空く)。Android を上げたら同じように測り直す。
* **ぼかし (Haze) のスタイルは必ず `rememberSurfaceBlurStyle(tintColor)` (`ui/component/blur/`) から取り、`Modifier.surfaceBlur` で
  描く。元の一覧には `Modifier.surfaceBlurSource(state, LocalSurfaceBlurEnabled.current)`**。`hazeBlur` / `hazeSource` を直接
  使わない。半径・濃さを個別に書かない (タイムラインのヘッダ・クイック投稿バー・プロフィールのタブで共通)。部品ごとに変えてよいのは色味の色だけ
  (クイック投稿バーは surfaceContainer、他は既定の surfaceContainerHigh)。下地の surface もここで敷く。
  * ぼかすかは `LocalSurfaceBlurEnabled` (`QuasarAppContent` が提供): 設定 `surfaceBlur` がオンで、バッテリーセーバー中でない
    とき (`ACTION_POWER_SAVE_MODE_CHANGED` で追従)。ぼかさないときは色味を下地に重ねた不透明な色で塗り、元の一覧のレイヤも作らない。
  * 負荷 (エミュレータ、タイムラインのスクロール中): ぼかし 2 枚 (ヘッダ・バー) で RenderThread が 1 フレームあたり約 4〜5ms 増える。
    ノイズ 0・`HazePerformanceMode.Performance` (入力の縮小) ではほぼ変わらなかった (エミュレータでは)。
  * **︙のメニューのシート** (`ActionMenu`) は別のウィンドウ (`ModalBottomSheet` のダイアログ) なので、元は画面全体:
    `QuasarAppContent` が中身全体を `BackdropBlurHost` で包み (元 = `surfaceBlurSource`)、シートは `LocalBackdropBlur` の
    `HazeState` で `surfaceBlur` を描く (`rememberSurfaceBlurStyle(enabled = ...)`)。Haze は元と効果が別のウィンドウなら画面の座標で
    合わせる (`HazePositionStrategy.Auto`)。ぼかすかは設定 `menuBlur` かつバッテリーセーバー中でないとき (`null` なら不透明な面)。
    * **元は常に付けておく**。Haze 2.0.1 の `hazeSource` は、効果より後から付くと使われていることに気づかず、中身をレイヤに
      描かない (何も映らず透明になる)。メニューを開いている間だけ付ける形にしたらこれで映らなかった。使う効果が無い間の元は
      レイヤを作らずそのまま描く (`hasCaptureDemand`) ので、常に付けていても負荷はほぼ無い。
    * 元の中に別の元 (タイムラインのページャ・プロフィールのタブ) があっても、そのまま映る (ギャラリーで確認)。
    * ギャラリーでは `--ez menu_blur false` / `--ez surface_blur false` で切り替えられる。
  ぼかした面に縁を付けるときは `surfaceBlurBorder()` (outlineVariant 0.5 の 1dp) を使う。
  閲覧注意メディアの `Modifier.blur` は隠すためのものなので対象外。

## テーマ / 色

* `QuasarTheme` は dynamic color + `MaterialExpressiveTheme`。
* **色はできる限り Material 3 に合わせる**。M3 の部品は既定の色のまま使い、`colors = ...` を渡さない (既定と同じ値を書き直すだけでも
  渡さない)。見た目が浮いて見えるときは、まず M3 の仕様 (material3 の `tokens/*Tokens`) を確かめる。仕様どおりならそのままにする
  (例: メニューの選択中の項目 `SelectableDropdownMenuItem` は tertiaryContainer で、アプリの他の選択の表示 (primary) と色味が違うが仕様どおり)。
  色を指定するのは、M3 の部品に無い意味 (下記の extendedColors・投稿欄のオン / オフ `ComposerIconColors`) や M3 に部品が無い所だけ。
* ライト / ダークは設定 (Display →「テーマ」、`DisplaySettings.themeMode`: `System` (既定) / `Light` / `Dark`)。`QuasarTheme` の引数ではなく、
  `syncThemeMode` (`data/settings/ThemeModeSync.kt`、`AppContainer` が起動時から設定を見る) が `UiModeManager.setApplicationNightMode` で
  アプリの night mode として OS に渡す。Configuration の uiMode ごと変わるので、`isSystemInDarkTheme`・`values-night` のテーマ
  (Compose が描く前のウィンドウの背景)・システムバーのアイコンの色 (`enableEdgeToEdge`)・埋め込みの Photo Picker が揃う。変えると Activity は
  作り直される (状態は残る)。OS が値を覚えているので、次の起動は設定の読み込みを待たずに最初から正しいテーマ (起動時に同じ値を設定し直しても
  作り直されないことをエミュレーターで確認済み)。今の値を読む API は無い。**`isSystemInDarkTheme()` 以外でライト / ダークを決めない**。
* **ウィンドウの背景は最上位で決める (各画面・部品で後ろに背景を敷かない)**: Compose が描いていない所 (画面・ページの
  切り替えで半透明になった間、最初のフレームの前) に見えるのはウィンドウの背景。
  * Compose が描き始める前: テーマ (`res/values[-night]/themes.xml` の `Theme.Quasar`) の `windowBackground`。端末の
    dynamic color のニュートラル (ライト `system_neutral1_10` / ダーク `system_neutral1_900`) で、Material 3 の background に近い。
  * 描き始めたら: `QuasarAppContent` の `SyncWindowBackground()` (`ui/theme/WindowBackground.kt`) がテーマの `background` に合わせる。
  * 以前はテーマが Light 固定でウィンドウが白く、ダークテーマで設定画面のページ切り替えの間に光っていた。
* アプリ独自の意味を持つ色は Material 3 の Custom colors として `MaterialTheme.extendedColors` (`ui/theme/ExtendedColors.kt`)
  で参照する。元の色 (お気に入り=黄 #FFC107、ブースト=緑 #4CAF50、フォロー=青 #2196F3、編集履歴の差分の追加=緑 #2E7D32 / 削除=赤 #E53935) を dynamic color の primary に harmonize し、
  ライト/ダークに応じた役割色 (color / onColor / container / onContainer) を MDC の `MaterialColors` で作る。
  色を直接ハードコードせず、新しい意味の色が要るときはここに追加する。
* メディアの上・メディアビューアの黒背景の上に重ねる白文字・半透明の黒は `MediaOverlayColors` (`ui/component/player/`) に
  集める (テーマに依らず固定してよいのはこの用途だけ)。インラインのメディア (再生ボタン・GIF ラベル・目アイコン) や
  投稿欄の添付 (アップロード中の表示・ALT) もこれを使い、`Color.Black.copy(...)` 等を個別に書かない。
* 自前で色を決める無効状態のアイコン・文字は `onSurface.copy(alpha = DisabledContentAlpha)` (`ui/theme/ContentAlpha.kt`、0.38)。

## 開発メモ

* ビルド: `./gradlew :app:assembleFullDebug` (翻訳なしなら `assembleLiteDebug`。タスク名はフレーバー込み: `installFullDebug`・
  `testFullDebugUnitTest`・`assembleFullBenchmark` 等)
  (システムに Java が無いので Android Studio 同梱の JBR を使う)
* `:llama` (full) のビルドには llama.cpp の submodule (`git submodule update --init`)、NDK 29.0.14206865・CMake 4.1.2 (SDK の
  パッケージ。`android sdk install ndk/29.0.14206865 cmake/4.1.2`) が要る。最初のビルドは llama.cpp を 2 ABI 分作るので数分かかる。
* **インターネットから取ってきたバイナリはまず Docker の中で動かす** (ホストで直に実行しない)。Gradle と連携する等で Docker に
  閉じ込められないもの (Hexagon SDK) だけはホストに置くが、`StudioProjects` の下に置き、ホームの他の場所や PATH には入れない。
* テスト: `./gradlew :app:testFullDebugUnitTest` (JVM のユニットテスト)。計装テストは Room の SQL (`CacheDaoTest`) だけで、
  エミュレーターで `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedFullDebugAndroidTest` (終わるとアプリが消えるので、
  ログインしている実機では走らせない。`ANDROID_SERIAL` で端末を絞る)。UI テストは無い。
  ギャラリーの固定データの検査 (`GalleryFixturesTest`) は `src/testDebug` にあり、これも同じコマンドで走る。
* CI (`.github/workflows/`): ビルドの本体は再利用ワークフロー `build.yml`。`check.yml` (手動実行。ユニットテスト + lite・full
  (NPU 込み) の debug ビルドが通るかだけ) と `release.yml` (`v*` のタグ。署名付きの lite・full (arm64)・full (x86_64) を作って確かめ、
  attestation 付きで GitHub Release に出す) が呼ぶ。詳しくは [docs/translation-ondevice.md](docs/translation-ondevice.md) の「ビルド」。
* 性能の測定用ビルド: `./gradlew :app:assembleFullBenchmark` (下記「デバッグ用ギャラリー」「実機での確認」)。
* Compose コンパイラのレポート (skippable / 引数の安定性): `./gradlew :app:compileFullBenchmarkKotlin -PcomposeReports --rerun`
  → `app/build/compose_compiler/`。
* **動作確認用の連合環境** (`testbed/`。使い方・設定・セットアップは [docs/testbed.md](docs/testbed.md)、環境の構成は
  [testbed/README.md](testbed/README.md)): Docker の中に Mastodon 4 台 (nightly / 5.0 / 4.7 / 3.5.19) と Misskey 1 台を立てて連合させ、bots が
  投稿・リアクションし合う。`testbed/testbed.sh up`。エミュレーターは `-dns-server 127.0.0.1` で起動して CA を入れれば
  debug ビルドからログインできる (debug ビルドはユーザーが入れた CA も信頼する。`network_security_config` の `debug-overrides`)。
  版ごとの API の違い (3.5 には v2 通知が無い等) はここで確かめる。
* **debug / benchmark は release と別のアプリ** (`applicationIdSuffix = ".debug"` → `es.aria_on_the_planet.quasar.debug`、
  ランチャーでは「Quasar Debug」)。release を普段使いしている端末にも横に並べて入れられる (ログインは別)。
  * OAuth の戻り先のスキームも分けている (debug は `es.aria-on-the-planet.quasar.debug://oauth`)。同じスキームを 2 つのアプリが
    登録すると戻りを取り合う。スキームは `build.gradle.kts` の `oauthRedirectScheme` が manifest の placeholder と
    `BuildConfig.OAUTH_REDIRECT_SCHEME` (→ `OAuthConfig.RedirectUri`) の両方に入れる。
  * adb で `-n <pkg>/.Foo` と書くと `.Foo` は applicationId からの相対になるので、debug ではクラス名を省略せずに書く
    (`es.aria_on_the_planet.quasar.debug/es.aria_on_the_planet.quasar.MainActivity`)。
  * アプリの言語は adb で切り替えられる: `adb shell cmd locale set-app-locales es.aria_on_the_planet.quasar.debug --locales ja-JP`
    (`--locales` を空にすると端末の言語に戻る)。
* Expressive API は `@OptIn(ExperimentalMaterial3ExpressiveApi::class)` が必要。material3 は BOM ではなく 1.5.x を個別指定。
* **できる限り pure Jetpack Compose で、モダンな書き方にする**。XML は Android の仕組み上 Compose で代わりがきかないもの
  (manifest、Activity のテーマ = ウィンドウ属性、文字列リソース等) に限る。
  * アニメーションは Compose (`animate*` / `Animatable` / `AnimatedVisibility` 等) で書く。`res/anim` の XML や
    `overridePendingTransition` / `overrideActivityTransition` での Activity 遷移アニメーションは使わない
    (画面遷移は Navigation 3 の `NavDisplay` の transitionSpec、メディアビューアの出入りは `DismissibleViewer` で描く)。
  * 「戻る」の横取りは `androidx.navigationevent` の `NavigationBackHandler` (予測型「戻る」の進み具合も取れる) を使い、
    `BackHandler` / `OnBackPressedCallback` は使わない。manifest で `enableOnBackInvokedCallback="true"`。
* 文字列リソースは `res/values/strings.xml` (英語、既定) と `res/values-ja/strings.xml` (日本語) に置く。**文字列を足すときは両方に足す**。
  言語に依らないもの (アプリ名・`%1$s / %2$s` 等) は values/ で `translatable="false"` にして ja には書かない (訳漏れは release の
  lintVital で MissingTranslation のエラーになる)。**機能の名前は Mastodon、UI の言い回しは X に揃える** (英語・日本語とも):
  * 機能の名前 (ブースト・お気に入り・ブックマーク・公開範囲・閲覧注意・承認制・代替テキスト等) は Mastodon 公式 Web の訳
    (`app/javascript/mastodon/locales/{en,ja}.json`。安定版 4.7 の用語。5.0 の いいね / 保存した投稿 / メッセージ には移らない) に合わせる。
    英語は Mastodon と違い英綴りの Favourite のまま。タイムラインのタブの英語は Global (日本語は「連合」)。
  * プレースホルダ・確認ダイアログ・空の表示・ボタン等の言い回しは、X に同じ場面の文言があれば X に倣う (Mastodon にあっても X を優先。
    例: 「いまどうしてる？」・「この操作は取り消せません。下書きは失われます。」・「やりなおす」)。ただしブロック・ミュートの説明など
    挙動が X と違うものは中身を Mastodon に合わせる。どちらにも無いものは自分で書く。
  * 日本語の「post」の名詞は X の「ポスト」(投稿一覧 = ポスト、自分のポスト等)。「投稿する」「投稿しました」等の動詞・送信のボタンは「投稿」のまま。
  * 投票 = アンケート、編集の保存 = 更新、サーバー・ヘッダーは長音付き、疑問符は全角、表示名・acct には「さん」(前に空白を入れない)。
  * per-app language (Android 13+ の「アプリの言語」) に対応: `androidResources.generateLocaleConfig = true` が values-xx から
    `locales_config.xml` を作って manifest に入れる。values/ の言語は `res/resources.properties` の `unqualifiedResLocale=en-US`。
    言語を足すときは `values-xx/strings.xml` を置くだけでよい。
* コミットはユーザーが行う。エージェントはコミットしない (頼まれた場合を除く)。

### デバッグ用ギャラリー (`app/src/debug/`)
固定データで本物の部品 (`PostList` / `PostCard` / `ProfileHeader` / `EmojiPicker`) を組み立てて表示する、debug / benchmark
ビルドだけの画面。条件に合う投稿をサーバで探さずに、見た目・動作・負荷を確かめるためのもの。ランチャーにも「Quasar Gallery」で出る。

* adb から開く (`--activity-clear-task` を付ける。付けないと開いている間に別のシナリオを指定しても切り替わらない。
  Android 16 の実機では、同じ Activity への intent が「届けた」扱いのまま `onNewIntent` が呼ばれなかった):
  ```
  adb shell am start --activity-clear-task -n es.aria_on_the_planet.quasar.debug/es.aria_on_the_planet.quasar.debug.DebugGalleryActivity \
      --es scenario animated-emoji [--ez animate_images false] [--ez animate_avatars false] [--ei max_fps 60] [--ef ui_scale 1.2] [--ez menu_blur false]
  ```
  `scenario` 無しなら一覧。シナリオ: animated-emoji / animated-avatars / emoji-stress / emoji-picker /
  picker-sheets (投稿欄の絵文字ピッカーのシート・埋め込みの Photo Picker の In-app のシート / Embedded のパネルをボタンで開く。選んだ数を出すだけ。投稿欄の中での動きは quick-post-bar) / profile / post-variety (︙でポストのメニューも開ける。長文 + 添付・CW + 閲覧注意の添付も入っている) /
  reply (返信先の 2 つの表示。データは post-variety を使い回す) / quick-post-bar (クイック投稿バーを一覧の上に浮かべる。本物と同じ `QuickComposerHost` で組む。ピルを引き上げるとフルの投稿画面。返信ボタンで返信を書き始められる (投稿の入口の設定ごとの行き先の確認用)。`@al` 等でメンションの補完が一覧のポストの投稿者から出る (0.3 秒待たせる)。下書きは本物の `ComposerSession` (ギャラリーのアカウント `rememberGalleryAccount`) だがサーバは `.invalid` で、アイコンは取得前のプレースホルダ・送信は失敗する) / follow-request (フォローリクエストのカード。押すと 2 秒送信中になって消える) / account-reactions (通知のまとめの中身。データは profile を
  使い回し、`AccountReactionsContent` を骨組みごと出す) / my-profile・other-profile (タブ付きのプロフィールを `ProfileContent` で骨組みごと出す。自分なら Favourites・Bookmarks のタブが出る。そのデータは post-variety。my-profile は Edit profile で編集もでき、原文の読み込みは 0.6 秒・保存は 2 秒待ってから表示に当てるだけ)。 / timeline-settings (設定のトップと、そこから開く Timelines / Posting / Post menu のページ。Post menu は本物の端末共通の設定に書くので、ポストのメニューの項目を変えて post-variety の︙で確かめられる。Timelines・Posting はギャラリーのアカウント (`rememberGalleryAccount`、`AccountKey("gallery")`・`.invalid`。ファイルは次の起動で消える) の設定。Posting の既定の言語は同じプロセスの quick-post-bar の投稿画面に効く) /
  post-detail (ポスト詳細の本体を
  `reactionDetail` で並べる。アイコンでの操作は手元だけで反映、件数のタップで `PostReactionsContent` に切り替わる。データは post-variety。
  編集済みのポストの「Edited」で編集履歴のシート → 版の画面 (`PostHistoryContent`)。履歴は `post-history.json` で、どのポストでも同じ)。 /
  translation (オンデバイス翻訳。固定データは Mastodon の形の HTML (`translation.json`)。下記「オンデバイス翻訳」) /
  translation-languages (翻訳の設定の言語ごとの扱い。設定は手元だけ) /
  account-switcher (ドロワーのアカウントの切り替え。`account-switcher.json` の保存しているアカウントで本物の `TimelineDrawerSheet`。
  チップで 1 / 2 / 全部のアカウント、切り替えは手元だけ。長い名前・絵文字・表示用の情報の無いアカウントを含む)。
  表示設定の extra (`GalleryExtras`、`QuasarAppContent(display = ...)` に渡す) は指定した項目だけを上書きし (`--ei max_fps 0` で上限なし、`--ef ui_scale 1.2` / `--ef font_scale 1.1` で倍率、`--ef action_row_scale 1.5` / `--ef author_line_scale 1.2` でアクション行・投稿者の行の倍率、`--ei long_post_max_lines 3` で長文の折りたたみの行数、`--es avatar_shape RoundedSquare` でアイコンの形、`--es timeline_navigation Bottom` で quick-post-bar の下にタイムラインのナビゲーションバー、`--es composer_entry ButtonOpensBar` で投稿ボタン、`--es media_picker_type Embedded` でメディアのピッカーの種類 (`LocalMediaPickerType` を上書き))、ビルドし直さずに比べられる。
* 固定データ: `assets/gallery/*.json` は API と同じ形 (Status / Account / CustomEmoji) で、本番と同じ DTO と mapper で読む
  (`GalleryFixtures`)。画像の URL は `file:///android_asset/gallery/images/...` (Coil が assets から読む。`RemoteImage` と
  APNG のデコーダもそのまま通る)。手で編集せず `python3 scripts/gallery/generate.py` で作り直す (中身は毎回同じ)。
  * テスト画像もスクリプトで描く: APNG (20ms / 70ms / 0ms のコマ、3 回で止まる、横長)、GIF、アニメーション WebP、静止画、
    アニメーションするアイコン (GIF / APNG / WebP)・ヘッダ。それぞれ静止版 (`*_static.png`) も作る。
  * **実在の投稿・名前・アイコン・サーバを入れない**。ドメインは予約済みの `.invalid`、画像は自作。
* シナリオを足す: `generate.py` に JSON を足す → `GalleryScenario` に 1 行 → `GalleryScreen` の `when` に表示を足す。
  `GalleryFixturesTest` (`src/testDebug`) が、全 JSON が読めること・画像の実在・`:shortcode:` に絵文字があること・ID の一意を検査する。
* ボタンの操作 (ブースト等)・プロフィールへの遷移は無効 (データ層を通らない)。メディアのタップはビューアが開く。

### ロジックの置き場所とテスト
* 一覧の組み立て・書き換えは純粋関数にし、ユニットテストを付ける。壊れやすい所は特に厚めに:
  `NotificationGroupingTest` (通知のグルーピング・合流)、`TimelineItemTest` (gap・新着・上限)、
  `TimelineSyncTest` (ストリーム・補完の段取り)、`PostFeedTest` (ページング)。
* `android.util.Log` は JVM テストでは動かない (`isReturnDefaultValues` 未設定)。テスト対象のクラスではログを
  直接呼ばず、`TimelineSync(onError = ...)` のように外から受け取る。
* 実データの JSON の形が怪しいときは、公開 API (`/api/v1/timelines/public` 等) から取ってきて、一時的なテストで
  DTO が読めるか確かめるとよい (ドキュメントと実装が違うことがある。下記)。

## 引き継ぎ: 注意点・落とし穴

### API / サーバの癖
* ドキュメントと型が違うことがある: Mastodon 4.8.0-alpha は `NotificationGroup.most_recent_notification_id` を数値で
  返す → `StringOrNumberSerializer` で受けている。他の ID フィールドでも起きうる。
* Mastodon の ID は文字列だが大小比較は数値として行う (`MastodonIdComparator`: 桁数 → 辞書順)。文字列のまま
  比較しない (`"100" < "99"` になる)。
* 次ページの `max_id` は「表示上の末尾」ではなく「取得した生ページの最古 ID」から決める (`FeedState.nextMaxId`)。
  並び替え (ユーザー単位のグルーピング) や v2 の `page_min_id` で、末尾が最古とは限らないため。
* v2 通知の `notifications_count` はグループ全体の総数。ページ境界で同じグループが分かれても足さない。
* 引用のフォールバック「RE: <リンク>」は Mastodon が `<p class="quote-inline">`、Misskey 由来が
  `<br><br><span class="quote-inline">` で来る (`simplifyMastodonHtml`)。
* 動画の `meta.original` には `aspect` が無い (width / height から計算)。未設定のヘッダ画像は `.../missing.png`。
* `Status.application` (User Agent) は他サーバのポストでは返らない。
* 認証済みの Local / Global はミュート・ブロック・フィルタが効く (公開 API の結果と差が出ても正常)。
* グローバルは「サーバに届いた順」で並び、表示時刻 (投稿日時) は前後する。

### targetSdk 37 (Android 17)
Android 17 の端末で targetSdk 37 のアプリにだけ効く変更のうち、Quasar に関わるもの (API 37 のエミュレーター + testbed で確認)。
* **ローカルネットワークの権限 (`ACCESS_LOCAL_NETWORK`)**: **端末と同じサブネット**のサーバ (testbed の `10.0.2.2`・家の LAN に
  立てたサーバ) へ Quasar 自身が繋ぐ (OkHttp・WebSocket・Coil) には、実行時の権限 `ACCESS_LOCAL_NETWORK` (NEARBY_DEVICES のグループ。
  manifest に宣言済み) が要る。無いと TCP の接続が返らず (黙って捨てられる)、OkHttp の接続のタイムアウト (10 秒) で
  `SocketTimeoutException` になる (ログインは「サーバーに接続できませんでした」、タイムラインは「Failed to load: failed to connect to …」。
  権限が原因とは出ない)。Chrome の Custom Tab (OAuth の認可) は Chrome 自身の権限で、Quasar の権限には関係しない。targetSdk 36 以下・
  Android 16 以下の端末では INTERNET だけで繋がる。
  * **「ローカル」はプライベートアドレスではなく、端末と同じサブネット**。エミュレーター (10.0.2.16/24) で、権限が無いときの UDP の
    送信が EPERM になるか (止められる相手だと即座に EPERM、そうでなければ送れる) で確かめた: 10.0.2.2・10.0.2.3・10.0.2.200 は止められ、
    10.0.3.1・192.168.1.1・100.64.0.1・169.254.1.1・127.0.0.1・8.8.8.8 は止められなかった (ポートに依らない。UDP の `connect` だけでは
    EPERM にならない)。判定は `data/network/LocalNetwork.kt` (`Subnet.contains` は純粋関数で `LocalNetworkTest`、端末のアドレスは
    既定のネットワークの `LinkProperties.linkAddresses`。読むのに `ACCESS_NETWORK_STATE` が要る (インストール時に付く))。
  * 求めるのは**ログインの始め**だけ (`LoginScreen` → `ui/component/permission/LocalNetworkPermission.kt`): クライアントの登録 (ブラウザを
    開く前) より先に、サーバの名前を引いて (`resolvesToLocalNetwork`。2 秒で引けなければ求めない) 端末と同じサブネットなら、説明を
    挟まずシステムのダイアログを出す。拒否されてもそのまま進めて、繋がらずに失敗する。
  * ログインした後に許可する (アップデート前からのアカウント・拒否した・取り消した) のは、設定の「実験的機能」→「ローカルネットワークへの
    アクセス」(Android 17 以上だけ出す。翻訳の無いビルドでも出る) から Android の設定のこのアプリのページ (アプリ情報) を開いてもらう。
    権限のページを直に開く intent はアプリからは使えないので、そこから「権限」→「付近のデバイス」。許可されているかは戻ったとき
    (ON_RESUME) に読み直して出す。許可しても失敗した読み込みはそのままなので、引っ張って更新する。
  * アカウントを開いたとき (起動時) には求めない。以前は答えが出るまで画面を作らない形 (ゲート) にしていたが、起動時の
    `fetchMe` (`AppContainer` がアカウントを開いた時点で走る) はゲートの外で止められず、作りが込み入るので外した。権限が無い間に始めた
    接続は、後から許可しても繋がらずにタイムアウトする (エミュレーターで確認)。
  * ダイアログの文言は NEARBY_DEVICES のグループのもの (「付近のデバイスの検出、接続、相対位置の特定」) で、アプリからは変えられない。
  * 確かめるときの権限の付け外し: `adb shell pm grant|revoke <pkg> android.permission.ACCESS_LOCAL_NETWORK` (revoke はアプリを終わらせる。
    もう一度ダイアログを出すには `pm clear-permission-flags <pkg> android.permission.ACCESS_LOCAL_NETWORK user-set user-fixed` も)。
* **Certificate Transparency が既定でオン**: testbed の自前の CA (ユーザーが入れた CA、debug の `debug-overrides`) でも TLS は通った。
* **ネイティブのライブラリの読み込みの制限 (Safer Native DCL。`System.load()` は読み取り専用のファイルだけ)**: `System.loadLibrary`・
  ggml の `nativeLibraryDir` からの dlopen はそのまま動き、端末内の翻訳 (x86_64・CPU) で訳せた。
* 影響しないことを確かめたもの: 大きな画面の向き・サイズの制限の opt-out の廃止 (manifest で向きを指定していない)、裏での音声の制限
  (ビューアは `ON_STOP` で一時停止、インラインは `ON_STOP` で Player を解放)。

### 機密情報とログ
* **アクセストークン・client_secret・認可コード・code_verifier をログ・例外のメッセージ・クラッシュレポートに出さない。**
  ログに出すのは接続・失敗の種類、件数、文字数まで (`StreamingClient` と同じ)。URL を出すときはクエリ (認可の戻りの `code` /
  `state` 等) を落とす。
* OkHttp の `HttpLoggingInterceptor` 等で通信をログに出すときは、`redactHeader("Authorization")` を必ず付け、レベルは
  `HEADERS` まで (`BODY` はフォームの secret・トークン応答を出すので使わない)。debug ビルドだけに入れる。
* 機密情報は `SecureStorage` 以外 (SharedPreferences・DataStore・`Route`・`rememberSaveable`・Intent の extra) に置かない。
  これらはディスク・プロセスの外に出る。ソースにも埋め込まない (client_id / secret はサーバごとに動的に登録する)。

### Compose / UI
* LazyColumn のキーは一意に保つ。同じポストが別の行にも出うる場所 (ピン留めと投稿一覧など) は 1 アイテムに
  まとめるかキーに接頭辞を付ける。重複キーはクラッシュする。
* テキスト内リンクのタッチ判定は最低 48dp に広がるため、本文先頭のリンクの直上 (投稿者行・時刻) のタップで
  リンクが開くことがある (既知の挙動)。
* `StickToTopEffect` は先頭キーが変わったコンポジションの `SideEffect` (反映直後・レイアウト前) で「直前に先頭にいたか」を
  読み、`requestScrollToItem(0)` で次のレイアウトから先頭を指定する。レイアウト後に `animateScrollToItem` で戻す方式は、
  LazyColumn がキーで元の先頭を保つため「1 件分上へずれる → スクロールで戻る」の 2 段の動きになっていた (実機の録画で確認)。
  一覧の先頭キーの決め方を変えるときは挙動を確認する。
* **MainActivity は manifest で `android:windowSoftInputMode="adjustResize"` にしておく** (入力欄のある画面がすべてここに載る)。未指定だと OS が `adjustPan` を選ぶことがあり、ウィンドウごと押し上げられた上に Compose の
  `WindowInsets.ime` の分も持ち上がって、クイック投稿バーがキーボードの高さ 1 つ分上 (画面の上端付近) に飛ぶ。
* **凹みのある形 (`MaterialShapes.Cookie9Sided` 等) に `Modifier.shadow` を付けない**。影の計算が RenderThread で非常に重く、
  ヘッダのアイコンに 12dp の影を付けたら 1 フレームに約 10 秒かかり、起動直後に固まって ANR になった。影は円などの凸形で付ける
  (見た目の形と影の形は別でよい)。
* **一覧の中で繰り返す部品 (アイコン等) を凹みのある形で `clip` しない**。アイコンは以前 Cookie9Sided で切っていたが、パスの
  切り抜きが毎フレーム描かれ、タイムラインのスクロールで RenderThread が 1 フレームあたり約 5ms 増えていた (エミュレータで測定)。
  今は円か角丸四角形 (設定の `avatarShape`)。
* **Navigation 3 のエントリに変わる値を外から渡さない**。`NavDisplay` は積まれたエントリを中身のラムダごと使い回すので、
  `entryProvider { entry<...> { Page(settings) } }` のように外で読んだ値は開いたときのまま変わらない (設定画面のスイッチが
  その場で切り替わらなくなった)。変わる値はエントリの中で Flow から読む (`WithSettings`)。
* カスタム絵文字の縦横比はメモリ上のキャッシュのみ。初回は正方形で表示され、読み込み後に幅が変わる。
* **毎フレーム変わる値をコンポジションで読まない** (2026-12 の見直しで直した。負荷は測っていない)。アニメーション中の大きさ・スクロール
  位置・ページ位置・パネルの幅・カーソルの位置は、読む所をレイアウト / 描画の段階 (`Modifier.layout { }`・`offset { }`・
  `graphicsLayer { }`・`drawWithContent { }`、または `() -> Dp` で渡す) にする。組み立てで読むと、読んだ関数全体 (`Column` 等の
  インラインの入れ物の中ならその外側の関数ごと) が毎フレーム組み立て直しになる。例: クイック投稿バーの高さ (`DeferredPaddingValues`)、
  詳細のパネルの幅 (`LocalFloatingPanelInset` は関数、`floatingPanelInsetPadding`)、ヘッダのタブの幅 (`ColumnTabs` の `Layout`)、
  投稿欄の `@` のアンカー (`Composer` の `Modifier.layout`)、引用の高さで決めるフェード (`bottomFadingEdge(strength = { ... })`)。
  位置から離散的な結果 (メニューを開く向き等) を求めるだけなら `derivedStateOf` に入れる (`MentionSuggestionMenu`)。
  タップのときにしか使わない座標は State にせず `onPlaced` の座標系を持っておく (`MediaAttachments`)。
* 一覧の項目ごとに置く部品は、閉じている・使っていない間は軽くしておく (`PostMenu`。上記「ポストのメニュー」)。
* ドラッグを離した後に元へ戻すアニメーションは、`draggableState.drag(MutatePriority.Default) { animate(...) }` の中で動かす
  (`DismissibleViewer`・クイック投稿バーのピル)。外の `scope.launch` で動かすと、戻る途中で掴み直したときに指とばねが同じ値を
  書き合う。ビューアのダブルタップの拡大も同じく `transformableState.transform(MutatePriority.Default)` の中。
* 同じ状態を 2 か所に持って effect で写さない (クイック投稿バーのフォーカスは `QuickPostBarState.focused` だけ)。
* `rememberLauncherForActivityResult` の contract は `remember` する (contract をキーに登録し直し、contract には `equals` が無い)。
  `dynamicXxxColorScheme` の結果も `remember` する (`QuasarTheme`。毎回新しい `ColorScheme` で木全体が組み立て直しになる)。
* 押せるアイコンは `UserIcon(onClick = ...)` (`modifier` に `clickable` を付けると波紋が四角くなる)。閉じるアニメーションの間も
  最後の中身を出しておくのは `rememberLastNonNull` (組み立ての中で `MutableState` に書かない)。
* 作法からは外れて見えるが直さないもの (見直しで確かめた):
  * `PostActionRow` の入れ子の `Row`: 外側は倍率を掛ける前の密度で呼び出し側の modifier を受けている (内側に移すと dp の丸めが変わる)。
  * `CollapsibleContent` の `animateContentSize` は、あふれない本文にも付けておく。訳を出す・原文に戻すと本文が差し替わって高さが
    変わるので、外すと短いポストで高さが跳ぶ。
  * `PostTranslationStore.entryFor` は組み立ての中で map を書き換え、言語の推定を起動している。`remember(store.version, ...)` に
    すると、推定の結果 (`detectedLanguages`) とモデルの準備 (`modelState`。変わっても `version` は増えない) を拾わず訳が出なくなる。
    推定の重複は `detecting` で防いでいる。
  * プロフィールのヘッダの `onGloballyPositioned` (アイコン・ヘッダ画像の位置): 毎フレーム書くが、読むのはタップのときだけなので
    組み立て直しは起きない (`onPlaced` にするなら、ついでのときに)。
  * `AudioArtwork` の `BoxWithConstraints` (音声の添付だけ。「短辺の半分、最大 240dp」は modifier だけでは素直に書けない)。

### ビルド
* Gradle のインクリメンタルコンパイルが古い結果を返して、正しいコードでも型エラーになることがあった。
  不可解なエラーは `./gradlew :app:compileFullDebugKotlin --rerun` で確かめる。
* release / benchmark ビルドは R8 (`optimization { enable = true }`、リソースの削減込み) 有効。APK は約 68MB → 8MB、main スレッドの
  CPU は約半分。独自の keep ルールは無い (各ライブラリの consumer rules で足りている)。リフレクションや JNI を足したら
  benchmark ビルドで動作 (起動・画面遷移・プロセス再生成後の復元・APNG) を確かめる。

### 実機での確認 (adb)
* **開発環境のメモリに余裕があるとき (`free -g` の available が 8GB 以上が目安) は、エミュレーターで動作確認する**。
  つながっている端末が無い・寝ているときに確認を諦めたりユーザーに頼んだりせず、自分で立ち上げる:
  SDK は `~/Library/Android/sdk`。AVD は `~/.android/bin/android-cli emulator list` で確かめ (今は `medium_phone`。無ければ
  `android-cli emulator create` で作る。avdmanager は入っていない)、`android-cli emulator start medium_phone` をバックグラウンドで
  起動 (起動し終わるまで待って返る) → `installFullDebug` (`ANDROID_SERIAL=emulator-5554` で端末を絞る)。
  エミュレーターは未ログインのことが多い (ログイン画面以外は開けない)。まずギャラリーにシナリオを足して確かめ、それでも足りない
  (実際の API・遷移を通したい) ときはその旨をユーザーに伝える。メモリに余裕が無いときは下記の実機を使う。
* **見た目・動作を確かめるだけの簡単な UI の確認は、エミュレーターが既に立ち上がっていればそちらを使う** (実機がつながっていても)。
  実機はユーザーが手元で使っていることがあり、座標のタップ・キー入力が別のアプリに入ってしまう (Claude のアプリにタップと「戻る」が
  入ったことがある)。実機で操作するときは、送る前に `dumpsys activity activities | grep ResumedActivity` で Quasar が前面かを確かめる。
* **2 本指 (ピンチ) は `adb shell input` では出せない**。userdebug のエミュレーター (google_apis) なら `adb root` して、タッチの装置
  (`getevent -pl` で `virtio_input_multi_touch_1` の `/dev/input/eventN`) に `sendevent` で MT のイベント (`ABS_MT_SLOT`・
  `ABS_MT_TRACKING_ID`・`ABS_MT_POSITION_X/Y` は 0〜32767、`ABS_MT_PRESSURE` を 0 より大きく。`BTN_TOUCH` は無い) を送る。
  root でないと SELinux で拒否される。終わったら `adb unroot`。
* 実機はワイヤレス adb で、シリアルが `adb-...-w20nYF (2)._adb-tls-connect._tcp` のように変わることがある。
  `adb devices` の先頭の device を使う。切断・ロック・スリープは頻繁に起きる → 実機が寝ていて (`dumpsys power` の
  `mWakefulness=Asleep`) エミュレータが起きているなら、エミュレータで動作確認する。どちらも使えなければユーザーに解除を頼む。
* 座標決め打ちのタップは許可されているが、アプリの外 (ブラウザ等) に出たら即中断する。リンクを避けるため、
  ポストを開くときはアクション行の空き部分をタップする。
* 先頭へ戻るために下方向スワイプを繰り返すと pull-to-refresh が発動し一覧が読み直される (gap も消える)。
  ボタン等を探すときは fling しないよう長めの duration (1500ms 程度) でゆっくりスクロールする。
* **`./gradlew connectedFullDebugAndroidTest` は終了時にアプリをアンインストールする** (ログイン情報も消える)。端末上で一時的な
  計測をするなら `installFullDebug` / `installFullDebugAndroidTest` + `adb shell am instrument` を使う。
* 性能の測定は debug ビルドでは行わない (Compose が最適化されず数倍遅い)。**benchmark ビルド** (`assembleFullBenchmark`。
  release と同じ設定 + debug 鍵の署名 + ギャラリー入り。applicationId が debug と同じなので入れ替えてもデータは残る) を入れ、
  `scripts/perf/measure.sh <label> <秒> [swipe]` で測る (端末が複数なら `ADB="adb -t 3"`)。終わったら debug を入れ直す。
  benchmark は debuggable ではないので `run-as` は使えない (`profileable` なので Perfetto の CPU プロファイルは取れる)。
  benchmark には composition tracing (`runtime-tracing` + `tracing-perfetto-binary`) が入っている。Composable 単位の区間を
  Perfetto に出すには、起動後に `adb shell am broadcast -a androidx.tracing.perfetto.action.ENABLE_TRACING -n <pkg>/androidx.tracing.perfetto.TracingReceiver`
  を送り、トレースの設定に `track_event` (`enabled_categories: "*"`) のデータソースを足す。フレーム数・ジャンクは `dumpsys gfxinfo <pkg>` (`reset` してから)、
  CPU は `/proc/<pid>/task/*/stat`。**RenderThread は 2 本ある**ので合計する (スクリプトは対応済み)。
  **gfxinfo の「Total frames rendered」はプロセス内の全ウィンドウの合計**。ボトムシート (絵文字ピッカー等) は別ウィンドウなので、
  後ろの画面の描き直しも足される (`framestats` は `ViewRootImpl@...` ごとに分かれている)。後ろのタイムラインの中身は時間で
  変わるので、実データで版どうしを比べるときは同じ状態のうちに交互に測る。条件を揃えたいならギャラリーを使う。
* 特定の条件の投稿・ユーザー (アニメ絵文字・アイコン等) をタイムラインで探し回らない。まずギャラリーにシナリオを足す。
* 起動直後の `uiautomator dump` はまだ描画前のことがある。目的のノードが出るまで数回リトライする。
* gap の動作確認は流量のあるグローバルで行う: 設定 (Timelines → Auto-update) でグローバルをオンにして、別画面を
  開いて (= 切断) 8 分ほど待ってから戻る。確認後はオフに戻す。
* 設定を既定に戻すには (debug): `adb shell am force-stop <pkg>` → `adb shell run-as <pkg> rm files/datastore/settings.preferences_pb`
  (端末共通。アカウントごとのものは `settings_<AccountKey>.preferences_pb`)。
* ストリームの接続状況は logcat の `StreamingClient` (接続・切断・受信イベントの種類と文字数のみ。トークンや本文は出さない)。

## 未対応・今後の課題

* **認証**: 複数アカウントの切り替え・追加はある (ドロワー)。アカウントをまたいだ操作は無い。OAuth のクライアントはログインのたびに登録し直している (サーバごとの再利用は無い)。
  OAuth のログインの往復 (ブラウザでの認可 → 戻り) はエミュレータ + testbed (3.5.19 / 4.x) で確認済み (実機は未確認)。
  * **将来: 戻り先を App Links (検証済みの https URL) にする**。今のカスタムスキーム (`es.aria-on-the-planet.quasar://oauth`) は
    他のアプリが同じスキームを登録すると戻りを横取りされうる (PKCE があるので盗まれたコードはトークンにできないが、
    横取り自体は防げない。RFC 8252 7.2)。管理するドメインに `/.well-known/assetlinks.json` (パッケージ名 + 署名の
    SHA-256) を置き、`OAuthConfig.RedirectUri` と manifest の intent-filter (`android:autoVerify="true"`) を変える。
    App Links の検証が通らない端末ではブラウザでそのページが開いてしまうので、そのページから戻れるようにしておく。
* **操作**: 投稿はテキスト・CW・投票・公開範囲・メディア添付・リプライ (リプライは実機で未確認)。投票・お気に入り・ブースト・ブックマークは送信できる (実機では未確認)。
  操作失敗時の UI 通知、ブーストの公開範囲の選択、自分のフォロワー限定ポストのブーストは未対応。
* **メディアビューア**: PiP、代替テキストの表示は未実装
  ([docs/media-viewer.md](docs/media-viewer.md) の「未実装」)。audio はまだ実機で確認していない。
* **設定**: サーバ側の既定の公開範囲 (`update_credentials`) との同期は無い。
  v2 通知は Mastodon 4.3+ 前提で、互換サーバ (Pleroma / GoToSocial 等) やバージョン判定はまだ無い。
* **自動更新**: 通知の gap は無い (1 ページ埋まったら読み直し)、背面での受信 (Web Push) 無し (代わりに定期的な確認。上記「通知の確認」)、
  通知の削除イベント未対応。
* **プロフィール**: 返信のタブ、プロフィール編集のスイッチ類 (鍵・bot 等)・画像の削除と切り抜き、一覧の行ごとのフォローボタン、フォロー失敗時の UI 通知。
* **通知**: ユーザー単位のまとめに時間の窓が無い (同じユーザーなら古いリアクションも同じ行に入る)。
* **画像のアニメーション**: GIF / APNG / Motion WebP の再生・設定のオン / オフ・メモリ不足時の挙動は確認済み。負荷は
  Snapdragon 8 Elite (OnePlus 13) でしか測っていない (release 相当、何もしない状態、CPU は 1 コア比): ピッカー (APNG 3 つ) は
  上限なし 82〜88fps・16%、上限 30fps で 41fps (ピッカー 30 + 後ろの画面の GIF 約 10)・11%。アイコンが動くタイムラインの
  1 画面 1.4fps・0.9%、スクロール中のジャンク 0。GIF / WebP のフレームレート上限は実装しない方針 (Coil = ImageDecoder に任せる。
  上限を掛けるには再生の置き換えが要る: GIF は android-gif-drawable、WebP は Fresco の animated-webp 等が候補だった)。
  切り替えは設定画面 (Display → Animation) で確かめる。
* **ローカライズ**: 英語・日本語。相対時刻 (`relativeTime` の 3m 等) は言語に依らず英語の略記のまま (1 週間以上の日付は英語 / 日本語で書式を分けている)。
* **テスト**: Composable の UI テスト・スクリーンショットテストは無い。
