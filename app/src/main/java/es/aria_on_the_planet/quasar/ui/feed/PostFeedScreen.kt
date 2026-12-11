package es.aria_on_the_planet.quasar.ui.feed

import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.media.MediaClick
import es.aria_on_the_planet.quasar.ui.component.post.PostCallbacks
import es.aria_on_the_planet.quasar.ui.component.post.PostFeedList
import es.aria_on_the_planet.quasar.ui.component.post.rememberPostActionHandler
import es.aria_on_the_planet.quasar.ui.component.scaffold.DetailScaffold

/**
 * [PostFeedViewModel] の画面 (ハッシュタグ・お気に入り等)。トップバー ([title]) + [PostFeedList]。
 *
 * @param empty 一覧が空のときの文言。
 * @param errorFormat 読み込みの失敗の文言の書式。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PostFeedScreen(
    viewModel: PostFeedViewModel,
    title: String,
    empty: String,
    @StringRes errorFormat: Int,
    onBack: () -> Unit,
    onUserClick: (User) -> Unit,
    onPostClick: (statusId: String) -> Unit,
    onMediaClick: (MediaClick) -> Unit,
    onHashtagClick: (String) -> Unit,
    onReply: ((Post) -> Unit)?,
    onQuote: ((Post) -> Unit)?,
) {
    val feed by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val callbacks = PostCallbacks(
        onUserClick = onUserClick,
        onPostClick = onPostClick,
        onMediaClick = onMediaClick,
        onVote = viewModel::vote,
        onAction = rememberPostActionHandler(viewModel::performAction),
        onReply = onReply,
        onQuote = onQuote,
        onHashtagClick = onHashtagClick,
    )

    DetailScaffold(
        onBack = onBack,
        listState = listState,
        // 初回の読み込みは一覧側に出すので、引っ張って更新したときだけ出す
        isRefreshing = feed.isRefreshing && feed.loaded,
        onRefresh = viewModel::refresh,
        title = {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
    ) {
        PostFeedList(
            feed = feed,
            empty = empty,
            errorFormat = errorFormat,
            onLoadMore = viewModel::loadMore,
            callbacks = callbacks,
            state = listState,
        )
    }
}
