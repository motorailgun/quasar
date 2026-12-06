package es.aria_on_the_planet.quasar.ui.composer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import es.aria_on_the_planet.quasar.domain.model.isEmpty
import es.aria_on_the_planet.quasar.domain.model.settings.ComposerEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 投稿の入口 (設定 `DisplaySettings.composerEntry`) の状態。[QuickComposerHost] の中で、クイック投稿バーを出すか・投稿ボタン
 * (FAB) を出すか・書き始め (返信・引用・投稿ボタン) をどこへ送るかを決める。レイアウトは host が行う。
 *
 * * [ComposerEntry.Bar]: 常にバー。書き始めはバーにフォーカス。
 * * [ComposerEntry.ButtonOpensBar]: ボタンを押すとバーが開いてフォーカス。下書きが空でフォーカスが外れたらボタンに戻る
 *   (開いた直後はフォーカスが来るのを [BarFocusWaitMillis] まで待つ)。下書きが残っている間はバーのまま。
 * * [ComposerEntry.ButtonOpensFullScreen]: ボタンを押すとフル画面。下書きが残っていればボタンに印。
 *
 * [rememberComposerEntryState] で作る。
 */
@Stable
internal class ComposerEntryState(
    private val barState: QuickPostBarState,
    entry: State<ComposerEntry>,
    session: State<ComposerSession?>,
    barOpen: MutableState<Boolean>,
    private val openFullScreen: State<() -> Unit>,
) {
    val entry: ComposerEntry by entry
    private val session: ComposerSession? by session

    /** 投稿ボタンからバーを開いているか ([ComposerEntry.ButtonOpensBar])。 */
    var barOpen: Boolean by barOpen
        private set

    /** 下書きが空か (自動で入れた宛先だけなら空と同じ。バーの「空」と同じ判定)。下書きが無ければ空。 */
    val draftEmpty: Boolean by derivedStateOf {
        val composer = this.session?.composer ?: return@derivedStateOf true
        composer.toDraft().isEmpty || composer.isUntouched()
    }

    /** クイック投稿バーを出すか。 */
    val showBar: Boolean
        get() = session != null && when (entry) {
            ComposerEntry.Bar -> true
            ComposerEntry.ButtonOpensBar -> barOpen || !draftEmpty
            ComposerEntry.ButtonOpensFullScreen -> false
        }

    /** 投稿ボタンを出すか (バーを出している間は引っ込める)。 */
    val showButton: Boolean get() = entry != ComposerEntry.Bar && !showBar

    /** 投稿ボタンに書きかけの印を付けるか (フル画面を開く方だけ)。 */
    val showDraftBadge: Boolean get() = entry == ComposerEntry.ButtonOpensFullScreen && !draftEmpty

    /** 書き始める (投稿ボタン・[QuickPostBarState.requestInput])。 */
    fun startInput() {
        when (entry) {
            ComposerEntry.Bar -> barState.focusText()
            ComposerEntry.ButtonOpensBar -> {
                barOpen = true
                // バーが出たら (まだなら出てから) フォーカスする
                barState.focusText()
            }
            ComposerEntry.ButtonOpensFullScreen -> openFullScreen.value()
        }
    }

    /** 投稿ボタンから開いたバーを閉じてボタンに戻す (下書きが残っていればバーのまま)。 */
    fun closeBar() {
        barOpen = false
    }

    /**
     * 投稿ボタンから開いたバーを、フォーカスが外れて下書きが空になったら閉じる。開いた直後はまだフォーカスが来ていないので、
     * 来るまで ([BarFocusWaitMillis] まで) は待つ。来なかった (一瞬で外れた等) ときに開いたまま残らないよう、待つのは
     * その時間まで。
     */
    suspend fun closeBarWhenIdle() {
        withTimeoutOrNull(BarFocusWaitMillis) { snapshotFlow { barState.focused }.first { it } }
        snapshotFlow { !barState.focused && draftEmpty }.first { it }
        closeBar()
    }
}

/**
 * [ComposerEntryState] を作り、入口のモードの段取り (書き始めの依頼の受け取り・開いたバーを閉じる・「戻る」) を動かす。
 * [fullScreenOpen] はフル画面を開いているか、[onOpenFullScreen] はフル画面を開く。
 */
@Composable
internal fun rememberComposerEntryState(
    entry: ComposerEntry,
    session: ComposerSession?,
    barState: QuickPostBarState,
    fullScreenOpen: Boolean,
    onOpenFullScreen: () -> Unit,
): ComposerEntryState {
    val currentEntry = rememberUpdatedState(entry)
    val currentSession = rememberUpdatedState(session)
    val currentOpenFullScreen = rememberUpdatedState(onOpenFullScreen)
    val barOpen = rememberSaveable { mutableStateOf(false) }
    val state = remember(barState) {
        ComposerEntryState(barState, currentEntry, currentSession, barOpen, currentOpenFullScreen)
    }

    // 返信・引用等の書き始めの依頼。モードに合わせてバー / フル画面へ送る
    LaunchedEffect(state) {
        for (request in barState.inputRequests) state.startInput()
    }
    LaunchedEffect(state, entry, state.barOpen) {
        if (entry == ComposerEntry.ButtonOpensBar && state.barOpen) state.closeBarWhenIdle()
    }
    // 投稿ボタンから開いた (空の) バーは「戻る」でボタンに戻す。フォーカスが来る前に押された「戻る」が画面を閉じないように
    // (フォーカスがあればバーが先に受けてフォーカスを外し、空ならそのままボタンに戻る)
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = entry == ComposerEntry.ButtonOpensBar && state.barOpen && state.draftEmpty && !fullScreenOpen,
        onBackCompleted = state::closeBar,
    )
    return state
}

/** 投稿ボタンから開いたバーにフォーカスが来るのを待つ上限 (ms)。 */
private const val BarFocusWaitMillis = 1_000L
