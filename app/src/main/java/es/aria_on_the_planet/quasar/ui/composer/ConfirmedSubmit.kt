package es.aria_on_the_planet.quasar.ui.composer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import es.aria_on_the_planet.quasar.domain.model.settings.ConfirmTarget
import es.aria_on_the_planet.quasar.ui.component.dialog.LocalActionConfirmer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * 送信ボタンのハンドラ。設定で投稿前 (編集なら保存前、削除して再編集なら元のポストを消す前) の確認がオンなら、確認してから [ComposerSession.submit] する。
 */
@Composable
fun rememberConfirmedSubmit(session: ComposerSession): () -> Unit {
    val scope = rememberCoroutineScope()
    val confirmer = LocalActionConfirmer.current
    return remember(session, scope, confirmer) {
        {
            // 確認しないならその場で送る (UNDISPATCHED なので次のフレームを待たない)
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val target = when {
                    session.isEditing -> ConfirmTarget.EditPost
                    // 元のポストを消した後の送り直しは、ただの投稿と同じ
                    session.isRedrafting && !session.originalDeleted -> ConfirmTarget.RedraftPost
                    else -> ConfirmTarget.Post
                }
                if (confirmer.confirm(target)) session.submit()
            }
        }
    }
}
