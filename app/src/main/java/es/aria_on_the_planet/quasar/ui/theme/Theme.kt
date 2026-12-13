package es.aria_on_the_planet.quasar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun QuasarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // dynamicXxxColorScheme は呼ぶたびに新しい ColorScheme (equals が無い) を返すので、覚えておく。毎回作ると
    // LocalColorScheme が変わって木全体が組み立て直しになり、ExtendedColors の harmonize も毎回走る。
    // 壁紙の色が変わったときは Configuration が変わる (作り直されなくても LocalConfiguration が変わる) ので、それもキーにする
    val configuration = LocalConfiguration.current
    // minSdk 33 なので dynamic color は常に利用可能
    val colorScheme = remember(context, darkTheme, configuration) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    val extendedColors = remember(colorScheme, darkTheme) { extendedColorsFor(colorScheme, isLight = !darkTheme) }
    CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
