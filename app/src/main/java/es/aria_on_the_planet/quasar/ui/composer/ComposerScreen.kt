package es.aria_on_the_planet.quasar.ui.composer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.ui.component.dialog.ConfirmDialog
import es.aria_on_the_planet.quasar.domain.model.problems
import es.aria_on_the_planet.quasar.ui.component.composer.Composer
import es.aria_on_the_planet.quasar.ui.component.composer.LanguageButton
import es.aria_on_the_planet.quasar.ui.component.composer.MentionSearch
import es.aria_on_the_planet.quasar.ui.component.composer.QuoteTargetPreview
import es.aria_on_the_planet.quasar.ui.component.composer.ReplyContext
import es.aria_on_the_planet.quasar.ui.navigation.LocalNavigator

/**
 * フルの投稿画面。トップバーの Post で送信する。返信中は上に返信先 ([ReplyContext]、✕ で返信をやめる) を出す。
 * 編集 ([ComposerSession.isEditing]) では Save で保存し、公開範囲は変えられない。「削除して再編集」([ComposerSession.isRedrafting]) は Post で、
 * 元のポストを消して投稿し直す。
 * Post / Save の左はポストの言語 ([LanguageButton]。クイック投稿バーには出さない)。
 *
 * 投稿できたときの後始末は [DraftStore] が行う (下書きが空のものに替わり、[DraftStore.published] で知らせる)。
 * 閉じるのは呼び出し側がそれを受けて行う。
 *
 * @param session 書きかけの投稿 ([DraftStore] から受け取る。クイック投稿バーと共有)。
 * @param onClose 下書きを残したまま閉じる。
 * @param onFinish 破棄した (下書きを終えて閉じる)。呼び出し側は [DraftStore.finish] する。
 * @param keepDraftOnClose `true` なら × / 戻るはそのまま [onClose] (クイック投稿バーに下書きが残るので確認は要らない)。
 *   `false` なら変更があるとき ([ComposerSession.hasChanges]) は破棄の確認を出す (下書きを残さない使い方。編集・共有)。
 * @param notice スナックバーで知らせること (共有で添付できなかったメディアの件数等)。出したら [onNoticeShown]。
 * @param mentionSearch `@user` の補完の候補を引く (既定はサーバ。ギャラリーが差し替える)。
 *
 * アニメーションで出入りさせるときは [es.aria_on_the_planet.quasar.ui.component.layout.ForegroundScope] で包み、閉じ始めたことを
 * 伝える (メディアのピッカーが閉じていく画面の上に残らないように)。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComposerScreen(
    session: ComposerSession,
    onClose: () -> Unit,
    onFinish: () -> Unit,
    keepDraftOnClose: Boolean,
    modifier: Modifier = Modifier,
    notice: String? = null,
    onNoticeShown: () -> Unit = {},
    mentionSearch: MentionSearch = session::searchMentions,
) {
    val state by session.state.collectAsStateWithLifecycle()
    val composer = session.composer
    val limits = state.limits
    val canSubmit by remember(composer, limits) {
        derivedStateOf { composer.toDraft().problems(limits).isEmpty() }
    }
    val hasChanges by remember(session) { derivedStateOf { session.hasChanges() } }
    val editing = session.isEditing
    var confirmingDiscard by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val errorText = state.error?.let {
        when (state.failedStage) {
            SendStage.Post -> stringResource(R.string.composer_post_failed, it)
            SendStage.Save -> stringResource(R.string.composer_save_failed, it)
            SendStage.DeleteOriginal -> stringResource(R.string.post_delete_failed, it)
            SendStage.PostAfterDelete -> stringResource(R.string.composer_redraft_post_failed, it)
            SendStage.AttachmentsHeld -> stringResource(R.string.composer_redraft_attachments_held)
        }
    }
    LaunchedEffect(errorText) {
        if (errorText != null) {
            snackbarHostState.showSnackbar(errorText)
            session.errorShown()
        }
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            snackbarHostState.showSnackbar(notice)
            onNoticeShown()
        }
    }

    val mediaPicker = rememberMediaPicker(session, snackbarHostState)
    val replyTarget = composer.inReplyTo
    val quoteTarget = composer.quote

    val requestClose = {
        if (keepDraftOnClose || !hasChanges) onClose() else confirmingDiscard = true
    }
    // 変更が無くても「戻る」はここで受ける (同じ画面に重ねて出しているとき、後ろの画面ごと戻らないように)
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = !state.sending,
        onBackCompleted = requestClose,
    )

    Box(modifier) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = requestClose, enabled = !state.sending) {
                            Icon(Symbols.Filled.Close, contentDescription = stringResource(R.string.composer_close))
                        }
                    },
                    actions = {
                        LanguageButton(
                            language = composer.language,
                            onChange = { composer.language = it },
                            accountDefault = state.defaultLanguage,
                            enabled = !state.sending,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        Button(
                            onClick = rememberConfirmedSubmit(session),
                            enabled = canSubmit && !state.sending,
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            if (state.sending) {
                                LoadingIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Text(stringResource(if (editing) R.string.composer_save else R.string.composer_post))
                            }
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            // キーボード (代わりに出るメディアのピッカー) を含めて避け、ツールバーをその直上に置く
            contentWindowInsets = WindowInsets.safeDrawing.union(mediaPicker.bottomInsets),
        ) { padding ->
            Composer(
                state = composer,
                account = state.account,
                limits = limits,
                emojis = state.emojis,
                mentionSearch = mentionSearch,
                mentionSuggestionAvatars = state.mentionSuggestionAvatars,
                enabled = !state.sending,
                visibilityEditable = !editing,
                autoFocus = true,
                onAttachMedia = mediaPicker::open,
                mediaPickerOpen = mediaPicker.replacesKeyboard,
                onRemoveAttachment = { session.removeAttachment(it.localId) },
                onRetryAttachment = { session.retryAttachment(it.localId) },
                onAttachmentDescriptionChange = { attachment, description ->
                    session.setAttachmentDescription(attachment.localId, description)
                },
                header = replyTarget?.let { target ->
                    {
                        ReplyContext(
                            post = target,
                            myAcct = state.account?.screenName,
                            onCancel = session::cancelReply,
                            onMediaClick = LocalNavigator.current::openMedia,
                        )
                    }
                },
                belowText = quoteTarget?.let { target ->
                    {
                        QuoteTargetPreview(
                            post = target,
                            onCancel = session::cancelQuote,
                            bodyMaxLines = FullQuoteBodyMaxLines,
                            mediaHeight = FullQuoteMediaHeight,
                            contentPadding = FullQuoteContentPadding,
                            onMediaClick = LocalNavigator.current::openMedia,
                        )
                    }
                },
                placeholder = stringResource(
                    if (replyTarget != null) R.string.composer_reply_placeholder else R.string.composer_placeholder,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding),
            )
        }
        mediaPicker.Content()
    }

    if (confirmingDiscard) {
        // 「削除して再編集」も元のポストが残っている間は変更を捨てるだけ。消した後は下書きごと失われる
        val changesOnly = editing || (session.isRedrafting && !session.originalDeleted)
        ConfirmDialog(
            title = stringResource(if (changesOnly) R.string.composer_discard_edit_title else R.string.composer_discard_title),
            message = stringResource(
                if (changesOnly) R.string.composer_discard_edit_message else R.string.composer_discard_message,
            ),
            confirmLabel = stringResource(R.string.composer_discard),
            dismissLabel = stringResource(R.string.composer_keep_editing),
            onConfirm = onFinish,
            onDismiss = { confirmingDiscard = false },
            destructive = true,
        )
    }
}

/** フルの投稿画面の引用先の本文の行数・メディアの高さ (バーより大きく出す)。 */
private const val FullQuoteBodyMaxLines = 4
private val FullQuoteMediaHeight = 72.dp

/** フルの投稿画面の引用先の枠の内側の余白 (バーより広く取る)。 */
private val FullQuoteContentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 8.dp, bottom = 16.dp)
