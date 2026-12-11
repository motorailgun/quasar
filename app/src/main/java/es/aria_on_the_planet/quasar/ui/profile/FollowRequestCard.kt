package es.aria_on_the_planet.quasar.ui.profile

import android.text.TextUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.text.EmojiText
import es.aria_on_the_planet.quasar.ui.component.text.bidiIsolated

/**
 * 相手から自分へのフォローリクエスト (Discord のプロフィールの「〇〇 sent you a friend request」と同じ形)。
 * 「**名前** has requested to follow you」と、承認 (塗り) / 拒否 (枠線) のボタン ([FollowRequestButtons])。
 *
 * @param answering 返事の送信中 (`true` = 承認、`false` = 拒否、`null` = 送信していない)。
 * @param onAnswer 承認 (`true`) / 拒否 (`false`)。拒否の確認は呼び出し側で行う。
 */
@Composable
fun FollowRequestCard(
    user: User,
    answering: Boolean?,
    onAnswer: (accept: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val name = "<b>${TextUtils.htmlEncode(user.nameOrAcct).bidiIsolated()}</b>"
            EmojiText(
                text = stringResource(R.string.profile_follow_request_message, name),
                emojis = user.emojis,
                isHtml = true,
                style = MaterialTheme.typography.bodyMedium,
                contentDirection = false,
            )
            FollowRequestButtons(answering = answering, onAnswer = onAnswer)
        }
    }
}
