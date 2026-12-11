package es.aria_on_the_planet.quasar.ui.hashtag

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.media.MediaClick
import es.aria_on_the_planet.quasar.ui.feed.PostFeedScreen

/** ハッシュタグのタイムライン。トップバー (`#名前`) + ポストの一覧 ([PostFeedScreen])。 */
@Composable
fun HashtagScreen(
    viewModel: HashtagViewModel,
    onBack: () -> Unit,
    onUserClick: (User) -> Unit,
    onPostClick: (statusId: String) -> Unit,
    onMediaClick: (MediaClick) -> Unit,
    onHashtagClick: (String) -> Unit,
    onReply: ((Post) -> Unit)?,
    onQuote: ((Post) -> Unit)?,
) {
    PostFeedScreen(
        viewModel = viewModel,
        title = stringResource(R.string.hashtag_title, viewModel.hashtag),
        empty = stringResource(R.string.hashtag_empty),
        errorFormat = R.string.hashtag_error,
        onBack = onBack,
        onUserClick = onUserClick,
        onPostClick = onPostClick,
        onMediaClick = onMediaClick,
        onHashtagClick = onHashtagClick,
        onReply = onReply,
        onQuote = onQuote,
    )
}
