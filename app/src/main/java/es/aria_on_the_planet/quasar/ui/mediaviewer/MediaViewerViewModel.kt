package es.aria_on_the_planet.quasar.ui.mediaviewer

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.ExoPlayer
import es.aria_on_the_planet.quasar.data.media.UnknownMediaResult
import es.aria_on_the_planet.quasar.domain.model.MediaAttachment
import es.aria_on_the_planet.quasar.domain.model.MediaType
import es.aria_on_the_planet.quasar.ui.component.player.PlaybackController
import es.aria_on_the_planet.quasar.ui.component.player.isPlayable
import kotlinx.coroutines.launch

/** 種類の分からないメディアのページの状態 ([MediaViewerViewModel.unknownStates])。分かったらページごと差し替わる。 */
sealed interface UnknownMediaState {
    /** 調べている。 */
    data object Resolving : UnknownMediaState

    /** 分からなかった・投稿元のファイルが上限より大きかった (ブラウザで開くしかない)。 */
    data object Unresolved : UnknownMediaState
}

/**
 * メディアビューアの状態。Player ([PlaybackController]) を 1 つだけ持ち、回転しても再生を続ける。
 * ページが切り替わったら ([showPage]) そのページのメディアに差し替える。各ページの持ち主は [items] の要素自身。
 *
 * 種類の分からない (unknown) メディアは、そのページを表示したときに [resolveUnknown] で調べ、分かったら [items] の
 * その要素を差し替える (画像・再生のページになる)。調べている間・分からなかったときは [unknownStates]。
 *
 * @param resolveUnknown unknown のメディアの種類を調べる。`null` なら調べない (ブラウザで開くだけ)。
 */
class MediaViewerViewModel(
    val args: MediaViewerArgs,
    createPlayer: () -> ExoPlayer,
    private val resolveUnknown: (suspend (MediaAttachment) -> UnknownMediaResult)? = null,
) : ViewModel() {
    val items: SnapshotStateList<MediaAttachment> = args.items.map { it.toAttachment() }.toMutableStateList()

    /** unknown のメディアの状態 (メディア ID ごと)。無ければまだ調べ始めていない。 */
    val unknownStates: SnapshotStateMap<String, UnknownMediaState> = mutableStateMapOf()

    /** 表示中のページ。調べ終えたメディアがこのページなら再生を始める。 */
    private var currentIndex = -1

    val playback = PlaybackController(createPlayer)

    /** video / gifv のミュート状態。ページをまたいで引き継ぐ (audio は常に音ありで始める)。 */
    private var videoMuted = args.muted

    /** 最初のページだけ、インライン再生の続きから始める。 */
    private var pendingStart: Pair<Int, Long>? = args.initialIndex to args.startPositionMs

    /** ビューアで読み込んだ画像の実際の縦横比 (メディア ID ごと)。`meta` が無いメディアの戻り先に使う。 */
    private val loadedAspectRatios = mutableMapOf<String, Float>()

    fun onImageLoaded(media: MediaAttachment, aspectRatio: Float) {
        loadedAspectRatios[media.id] = aspectRatio
    }

    fun showPage(index: Int) {
        currentIndex = index
        val media = items.getOrNull(index) ?: return
        if (media.type == MediaType.Unknown) resolve(index, media)
        // 離れるページが video / gifv なら、そのミュート状態を次へ引き継ぐ
        val active = playback.activeOwner as? MediaAttachment
        if (active != null && active.type != MediaType.Audio) videoMuted = playback.muted
        if (active === media) return
        if (!media.type.isPlayable) {
            playback.stopActive()
            return
        }
        val start = pendingStart?.takeIf { it.first == index }?.second ?: 0
        pendingStart = null
        playback.play(
            owner = media,
            media = media,
            startPositionMs = start,
            muted = if (media.type == MediaType.Audio) false else videoMuted,
        )
    }

    /** [index] の unknown のメディアを調べる (1 回だけ)。分かったら差し替え、表示中のページなら再生を始める。 */
    private fun resolve(index: Int, media: MediaAttachment) {
        if (media.id in unknownStates) return
        val resolver = resolveUnknown ?: run {
            unknownStates[media.id] = UnknownMediaState.Unresolved
            return
        }
        unknownStates[media.id] = UnknownMediaState.Resolving
        viewModelScope.launch {
            when (val result = resolver(media)) {
                is UnknownMediaResult.Resolved -> {
                    items[index] = result.media
                    unknownStates.remove(media.id)
                    if (currentIndex == index) showPage(index)
                }
                is UnknownMediaResult.TooLarge, UnknownMediaResult.Unresolved ->
                    unknownStates[media.id] = UnknownMediaState.Unresolved
            }
        }
    }

    /**
     * 上下スワイプで閉じるときに縮んで戻る先 ([index] ページのメディアの一覧での位置)。
     * 回転等でウィンドウの大きさが開いたときと変わっていたら位置は当てにならないので `null`。
     */
    fun dismissTarget(index: Int, windowSize: IntSize): DismissTarget? {
        if (windowSize.width != args.sourceWindowWidth || windowSize.height != args.sourceWindowHeight) return null
        val media = items.getOrNull(index) ?: return null
        val bounds = args.sourceBounds[media.id]?.toRect() ?: return null
        // meta が無いもの (プロフィールのアイコン等) は、ビューアで読み込んだ画像の縦横比を使う
        val aspectRatio = media.meta?.aspectRatio ?: loadedAspectRatios[media.id] ?: return null
        return DismissTarget(bounds, aspectRatio)
    }

    /** 背面に回ったら止める。PiP 対応時は PiP 中に呼ばれないようにする (ON_PAUSE ではなく ON_STOP で呼んでいるのはそのため)。 */
    fun pause() = playback.pause()

    override fun onCleared() {
        playback.release()
    }
}
