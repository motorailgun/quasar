package es.aria_on_the_planet.quasar.ui.composer

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.ui.component.layout.ForegroundScope
import es.aria_on_the_planet.quasar.ui.component.layout.rememberLastNonNull

/**
 * 自分のポストの編集・削除して再編集 ([PostEditStore.editor]) のフルの投稿画面を下から重ねて出し、編集・削除の失敗を Toast で知らせる。
 * `QuasarNavHost` が全画面の上に置く。
 */
@Composable
fun PostEditorHost(store: PostEditStore) {
    val context = LocalContext.current
    LaunchedEffect(store) {
        store.failures.collect { failure ->
            val text = when (failure) {
                // 「削除して再編集」も編集するポストを開く所は同じ
                is PostEditFailure.EditLoad -> R.string.post_edit_load_failed
                is PostEditFailure.Delete -> R.string.post_delete_failed
            }
            Toast.makeText(context, context.getString(text, failure.message), Toast.LENGTH_SHORT).show()
        }
    }

    val editor by store.editor.collectAsStateWithLifecycle()
    // 閉じるアニメーションの間も最後の投稿欄を出しておく
    val lastEditor = rememberLastNonNull(editor)
    AnimatedVisibility(
        visible = editor != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        lastEditor?.let { session ->
            ForegroundScope(transition.targetState == EnterExitState.Visible) {
                // 引き継げなかった返信先・引用先は、消えたまま気づかずに投稿しないよう知らせる
                var showContextLost by rememberSaveable(session) {
                    mutableStateOf(session.editing?.redraft?.contextLost == true)
                }
                ComposerScreen(
                    session = session,
                    onClose = store::close,
                    onFinish = store::close,
                    keepDraftOnClose = false,
                    notice = if (showContextLost) stringResource(R.string.composer_redraft_context_lost) else null,
                    onNoticeShown = { showContextLost = false },
                )
            }
        }
    }
}
