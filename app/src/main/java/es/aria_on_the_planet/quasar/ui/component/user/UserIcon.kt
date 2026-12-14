package es.aria_on_the_planet.quasar.ui.component.user

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.ui.component.image.ImageKind
import es.aria_on_the_planet.quasar.ui.component.image.RemoteImage

/**
 * ユーザーのアイコン。[shape] は既定で設定のアイコンの形 ([avatarShape])。
 * [onClick] を渡すと押せる (タップは [modifier] に clickable を付けずにこちらで受ける。波紋をアイコンの形に切るため)。
 */
@Composable
fun UserIcon(
    user: User,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    shape: Shape = avatarShape(),
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
) {
    // 押せる範囲は四角 (切り抜きの外) のまま、波紋だけを切り抜きの内側に描く
    val interactionSource = if (onClick != null) remember { MutableInteractionSource() } else null
    RemoteImage(
        url = user.iconUrl,
        staticUrl = user.iconStaticUrl,
        kind = ImageKind.Avatar,
        contentDescription = user.screenName,
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClickLabel = onClickLabel,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .size(size)
            .clip(shape)
            .then(if (interactionSource != null) Modifier.indication(interactionSource, LocalIndication.current) else Modifier),
        // 正方形でないアイコン (サーバによっては切り抜かない) も枠いっぱいに切り抜く
        contentScale = ContentScale.Crop,
    )
}
