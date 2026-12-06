package es.aria_on_the_planet.quasar.domain.model.settings

/**
 * 表示に関するユーザー設定 (端末共通の [DeviceSettings] の一部)。設定画面で変え、`DeviceSettingsStore` が保存する。画面からは `LocalDisplaySettings` で読む。
 */
data class DisplaySettings(
    /** ライト / ダークのテーマ。効かせるのは `data/settings/ThemeModeSync` (アプリの night mode を OS に設定する)。 */
    val themeMode: ThemeMode = ThemeMode.System,
    /** タイムライン等でポスト本文を折りたたむ行数。これを超える分はフェードして「Show more」。`null` なら折りたたまない。 */
    val longPostMaxLines: Int? = DefaultLongPostMaxLines,
    /**
     * 一覧の上に浮かぶ UI (タイムラインのヘッダ・クイック投稿バー・プロフィールのタブ) の背景をぼかすか。オフなら不透明な面。
     * バッテリーセーバー中は設定に関わらずぼかさない (`rememberPowerSaveMode`)。ぼかしは描画の負荷が大きい。
     */
    val surfaceBlur: Boolean = true,
    /**
     * ポスト・プロフィールの︙のメニュー (下からのシート) の背景をぼかすか。半径・色味は [surfaceBlurRadiusDp] /
     * [surfaceBlurTintAlpha] と同じで、バッテリーセーバー中は設定に関わらずぼかさない。ぼかしの元は画面全体
     * (`BackdropBlurHost`)。
     */
    val menuBlur: Boolean = true,
    /**
     * 同じぼかし (メニューのぼかしも) の半径 (dp)。
     * `rememberSurfaceBlurStyle` が使う。閲覧注意メディアのぼかしは別 (隠すためのものなので対象外)。
     */
    val surfaceBlurRadiusDp: Float = DefaultSurfaceBlurRadiusDp,
    /** 同じぼかしに重ねる色味の不透明度 (0〜1)。大きいほど後ろが見えにくい。 */
    val surfaceBlurTintAlpha: Float = DefaultSurfaceBlurTintAlpha,
    /**
     * 画像のアニメーション (GIF / APNG / Motion WebP) を動かすか。オフなら他の項目に関わらずすべて止める。
     * 判定は `DisplaySettings.animates(ImageKind)` (`ui/component/image/ImageKind.kt`) にまとめている。
     */
    val animateImages: Boolean = true,
    /** ポストの中身 (本文・CW・投票・通知の抜粋) のカスタム絵文字。 */
    val animatePostEmojis: Boolean = true,
    /** それ以外 (表示名・bio・フィールド等) のカスタム絵文字。 */
    val animateOtherEmojis: Boolean = true,
    /** ユーザーのアイコン。 */
    val animateAvatars: Boolean = true,
    /**
     * 絵文字・アイコンのアニメーションの描き直しの上限 (fps)。`null` なら上限なし (画像の本来のコマ送り)。
     * 今は APNG のみに効く (GIF / Motion WebP は Android の再生が自分でコマを進めるため)。
     */
    val emojiAvatarAnimationMaxFps: Int? = DefaultEmojiAvatarAnimationMaxFps,
    /**
     * アプリ全体の UI の倍率 (dp と sp の両方に掛かる)。`QuasarAppContent` が `LocalDensity` を差し替えて効かせる。
     * Compose の外で描くもの (埋め込みの Photo Picker 等) には効かない。
     */
    val uiScale: Float = 1f,
    /** 文字だけの倍率 ([uiScale] と端末の文字サイズの設定に重ねて掛かる)。 */
    val fontScale: Float = 1f,
    /**
     * ポストのアクション行 (リプライ・ブースト・お気に入り・ブックマーク) 全体の倍率 (アイコン・件数の文字・余白)。
     * [uiScale] に重ねて掛かる。`PostActionRow` が行の中だけ `LocalDensity` を差し替えて効かせる。ポスト詳細の行には掛けない。
     */
    val actionRowScale: Float = 1f,
    /**
     * ポストの投稿者の行 (表示名・@acct・時刻・公開範囲・︙) の倍率。アイコン・本文・上のラベル (ブースト等) には掛けない。
     * [actionRowScale] と同じく行の中だけ `LocalDensity` を差し替える (`ScaledContent`)。ポスト詳細の本体・引用には掛けない。
     */
    val authorLineScale: Float = 1f,
    /** ユーザーのアイコンの切り取りの形。 */
    val avatarShape: AvatarShape = AvatarShape.Circle,
    /** タイムラインのカラムを何列並べるか。[ColumnLayout.Auto] は幅で決める (`docs/tablet-layout.md`)。 */
    val columnLayout: ColumnLayout = ColumnLayout.Auto,
    /**
     * タイムラインのカラムの切り替えをどこに置くか。[TimelineNavigation.Bottom] でも 2 カラムの間は上のヘッダ
     * (ナビゲーションバーでは見えている 2 つを示せず、詳細のパネルにも覆われるため)。
     */
    val timelineNavigation: TimelineNavigation = TimelineNavigation.Top,
    /**
     * タイムラインのタブ (上のヘッダ / 下のナビゲーションバー) を、一覧を下へスクロールしている間は引っ込める (実験的機能)。
     * 上へスクロールする (ヘッダの高さの半分以上) か、先頭付近に戻ると出る (Chrome のアプリのツールバーと同じ)。
     * タブを下に置いているときの ≡ には効かない。
     */
    val hideTimelineTabsOnScroll: Boolean = false,
    /** タイムライン・ポスト画面の下の投稿の入口 (実験的機能): クイック投稿バーか、右下の投稿ボタン (FAB) か。 */
    val composerEntry: ComposerEntry = ComposerEntry.Bar,
) {
    companion object {
        const val DefaultLongPostMaxLines = 8
        const val DefaultSurfaceBlurRadiusDp = 6f
        /** ぼかしの半径の上限 (dp)。設定画面のスライダーの範囲。 */
        const val MaxSurfaceBlurRadiusDp = 16f
        const val DefaultSurfaceBlurTintAlpha = 0.9f
        const val DefaultEmojiAvatarAnimationMaxFps = 30
        /** [uiScale] / [fontScale] の範囲。 */
        val ScaleRange = 0.75f..1.25f
        /** 設定画面のスライダーの [uiScale] / [fontScale] の刻み。 */
        const val ScaleStep = 0.025f
        /** [actionRowScale] / [authorLineScale] の範囲。 */
        val PostRowScaleRange = 1f..2f
        /** 設定画面のスライダーの [actionRowScale] / [authorLineScale] の刻み。 */
        const val PostRowScaleStep = 0.1f
    }
}

/** ライト / ダークのテーマ。 */
enum class ThemeMode {
    /** 端末の設定に従う (Android の設定の「ダークテーマ」がオンならダーク、オフならライト)。 */
    System,
    Light,
    Dark,
}

/** ユーザーのアイコンの切り取りの形。描くときの形は `ui/component/user/AvatarShape.kt`。 */
enum class AvatarShape { Circle, RoundedSquare }

/** タイムラインのカラムの並べ方。 */
enum class ColumnLayout {
    /** 幅 840dp 以上 (Window size class の Expanded) で 2 カラム、それ未満は 1 カラム。 */
    Auto,
    Single,
    Double,
}

/** タイムライン・ポスト画面の下の投稿の入口。 */
enum class ComposerEntry {
    /** クイック投稿バー (下に浮かぶ入力欄)。 */
    Bar,
    /** 右下の投稿ボタン。押すとクイック投稿バーが開き、下書きが空でフォーカスが外れたらボタンに戻る。 */
    ButtonOpensBar,
    /** 右下の投稿ボタン。押すとフル画面の投稿画面が開く。 */
    ButtonOpensFullScreen,
}

/** タイムラインのカラムの切り替えの置き場所。 */
enum class TimelineNavigation {
    /** 上端に浮かぶヘッダ (≡ + 連結ボタンのタブ)。 */
    Top,
    /** 画面下の Material 3 のナビゲーションバー。≡ だけが上に残る。 */
    Bottom,
}
