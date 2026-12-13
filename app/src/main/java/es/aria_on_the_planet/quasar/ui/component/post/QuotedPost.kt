package es.aria_on_the_planet.quasar.ui.component.post

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import es.aria_on_the_planet.quasar.ui.component.user.UserIcon
import es.aria_on_the_planet.quasar.ui.component.user.UserName
import es.aria_on_the_planet.quasar.ui.component.modifier.bottomFadingEdge
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.Quote
import es.aria_on_the_planet.quasar.domain.model.QuoteState
import es.aria_on_the_planet.quasar.ui.component.poll.PollView
import es.aria_on_the_planet.quasar.ui.component.text.EmojiText

private val QuoteFadeHeight = 32.dp

/**
 * 引用されたポストを、枠付きで縮小表示する。表示できない状態の場合はその旨のプレースホルダを出す。
 * 引用の引用はさらに入れ子にせず、引用元を開くリンク風の 1 行にとどめる ([NestedQuote])。
 *
 * @param callbacks ポストへの操作の口 ([PostCallbacks])。引用内の投票・アクションは使わない。
 * @param maxHeight 本文側 (ヘッダ・本文・投票) の高さ上限。超える分は下端をフェードさせて切る。
 *   メディアはこの上限とは独立して常に表示する。`null` なら制限なし。
 */
@Composable
fun QuotedPost(
    quote: Quote,
    modifier: Modifier = Modifier,
    callbacks: PostCallbacks = PostCallbacks.None,
    mediaHeight: Dp = PostCardDefaults.MediaHeight * 0.75f,
    maxHeight: Dp? = null,
) {
    val post = quote.post
    if (quote.state != QuoteState.Accepted || post == null) {
        QuotePlaceholder(text = stringResource(quote.state.messageRes()), modifier = modifier)
        return
    }
    OutlinedCard(
        onClick = { callbacks.onPostClick(post.statusId) },
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            // 本文側 (ヘッダ・本文・投票) は高さ上限を超える分を切り、下端をフェードさせる。
            // 全文は引用元の詳細画面で読む
            // 高さは最初のレイアウトの後に決まるので、組み立てでは読まず、フェードを描くときに読む
            // (組み立てで読むと、引用付きのポストが一覧に入るたびにもう 1 回組み立て直しになる)
            var bodyHeight by remember { mutableIntStateOf(0) }
            val maxPx = maxHeight?.let { with(LocalDensity.current) { it.roundToPx() } }
            Box(
                Modifier
                    .then(if (maxHeight != null) Modifier.heightIn(max = maxHeight) else Modifier)
                    .clipToBounds()
                    .bottomFadingEdge(
                        height = QuoteFadeHeight,
                        strength = { if (maxPx != null && bodyHeight > maxPx) 1f else 0f },
                    ),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(align = Alignment.Top, unbounded = true)
                        .onSizeChanged { bodyHeight = it.height },
                ) {
                    QuoteHeader(post)
                    var expanded by rememberContentWarningExpanded(post)
                    post.contentWarning?.let { cw ->
                        ContentWarning(
                            text = cw,
                            emojis = post.emojis,
                            expanded = expanded,
                            onToggle = { expanded = !expanded },
                            modifier = Modifier.padding(top = 6.dp),
                            language = post.language,
                        )
                    }
                    if (expanded) {
                        if (post.text.isNotBlank()) {
                            EmojiText(
                                text = post.text,
                                emojis = post.emojis,
                                isHtml = true,
                                postContent = true,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 6.dp),
                                onLinkClick = rememberPostLinkHandler(post, callbacks.onUserClick, callbacks.onHashtagClick),
                                language = post.language,
                            )
                        }
                        // 引用内の投票は閲覧のみ (結果表示)
                        post.poll?.let { PollView(poll = it, modifier = Modifier.padding(top = 8.dp), language = post.language) }
                    }
                }
            }
            // メディアは本文の高さ上限とは独立して常に表示する
            PostMedia(post, mediaHeight, callbacks.onMediaClick, Modifier.padding(top = 8.dp))
            post.quote?.let { inner ->
                NestedQuote(inner, onClick = callbacks.onPostClick, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** 小さいアイコン (20dp) + 表示名 + @acct · 時刻 の 1 行。返信先の縮小表示 (ReplyTargetPreview) でも使う。 */
@Composable
internal fun QuoteHeader(post: Post, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        UserIcon(user = post.author, size = 20.dp)
        Spacer(Modifier.width(6.dp))
        UserName(
            post.author,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "@${post.author.screenName}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        // 長い acct で時刻が隠れないよう別にする
        Text(
            text = " · ${postTimeText(post.createdAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun QuotePlaceholder(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

/**
 * 引用の引用。API は中身を返さない (ShallowQuote: state と ID だけ) ので入れ子にはせず、引用元を開くリンク風の
 * 1 行にする (開いた先ではトップレベルなので中身付きで返る)。表示できない状態 (deleted・blocked 等) は何も出さない。
 */
@Composable
private fun NestedQuote(quote: Quote, onClick: (statusId: String) -> Unit, modifier: Modifier = Modifier) {
    val postId = quote.postId
    if (quote.state != QuoteState.Accepted || postId == null) return
    val color = MaterialTheme.colorScheme.primary
    Row(
        modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button) { onClick(postId) }
            .padding(top = 2.dp, start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Symbols.Outlined.FormatQuote, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(text = stringResource(R.string.quote_nested), style = MaterialTheme.typography.labelLarge, color = color)
    }
}

private fun QuoteState.messageRes(): Int = when (this) {
    QuoteState.Pending -> R.string.quote_pending
    QuoteState.Deleted -> R.string.quote_deleted
    QuoteState.BlockedAccount, QuoteState.BlockedDomain -> R.string.quote_blocked
    QuoteState.MutedAccount -> R.string.quote_muted
    QuoteState.Accepted, QuoteState.Rejected, QuoteState.Revoked, QuoteState.Unauthorized -> R.string.quote_unavailable
}
