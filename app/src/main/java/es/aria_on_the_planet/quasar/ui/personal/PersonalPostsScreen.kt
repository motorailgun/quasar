package es.aria_on_the_planet.quasar.ui.personal

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.media.MediaClick
import es.aria_on_the_planet.quasar.ui.feed.PostFeedScreen

/** お気に入り / ブックマーク / 非公開の返信の一覧。トップバー + ポストの一覧 ([PostFeedScreen])。 */
@Composable
fun PersonalPostsScreen(
    viewModel: PersonalPostsViewModel,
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
        title = stringResource(viewModel.list.title()),
        empty = stringResource(viewModel.list.empty()),
        errorFormat = R.string.personal_posts_error,
        onBack = onBack,
        onUserClick = onUserClick,
        onPostClick = onPostClick,
        onMediaClick = onMediaClick,
        onHashtagClick = onHashtagClick,
        onReply = onReply,
        onQuote = onQuote,
    )
}

fun PersonalPostList.title(): Int = when (this) {
    PersonalPostList.Favourites -> R.string.profile_tab_favourites
    PersonalPostList.Bookmarks -> R.string.profile_tab_bookmarks
    PersonalPostList.PrivateMentions -> R.string.private_mentions
}

private fun PersonalPostList.empty(): Int = when (this) {
    PersonalPostList.Favourites -> R.string.profile_no_favourites
    PersonalPostList.Bookmarks -> R.string.profile_no_bookmarks
    PersonalPostList.PrivateMentions -> R.string.private_mentions_empty
}
