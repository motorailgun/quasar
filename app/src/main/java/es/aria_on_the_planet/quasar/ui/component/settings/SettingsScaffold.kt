package es.aria_on_the_planet.quasar.ui.component.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.aria_on_the_planet.quasar.R

/**
 * 設定のページの骨組み (Android 17 の設定画面の形)。縮まない小さいトップバーに丸い面付きの戻るボタンと題名を並べる。
 * [content] には [SettingsGroup] を並べる。
 */
@Composable
fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsScaffoldFrame(title, onBack, modifier) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding),
        ) {
            content()
            Spacer(Modifier.height(BottomSpace))
        }
    }
}

/**
 * [SettingsScaffold] の中身を [LazyColumn] にしたもの。項目の多いページ (ライセンスの一覧) で、見えている分だけ組み立てる。
 * まとまりは [settingsGroupItems] で並べる。
 */
@Composable
fun SettingsLazyScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    SettingsScaffoldFrame(title, onBack, modifier) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            content()
            item(key = "settings_bottom_space", contentType = "space") { Spacer(Modifier.height(BottomSpace)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScaffoldFrame(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier,
    body: @Composable (PaddingValues) -> Unit,
) {
    val background = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        modifier = modifier,
        containerColor = background,
        topBar = {
            // Android 17 の設定と同じく縮まない 56dp のバー。丸い戻るボタン (40dp) の左端は 24dp、題名は 84dp から
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 16.dp, end = 12.dp),
                        // AOSP の settingslib_expressive_icon_back と同じ色
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Icon(Symbols.Outlined.ArrowBack, stringResource(R.string.back))
                    }
                },
                expandedHeight = TopBarHeight,
                // スクロールしても色を変えない (AOSP と同じ)
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = background,
                    scrolledContainerColor = background,
                ),
            )
        },
        content = body,
    )
}

/** トップバーの高さ (ステータスバーを除く)。 */
private val TopBarHeight = 56.dp

/** ページの末尾の余白。 */
private val BottomSpace = 24.dp
