package es.aria_on_the_planet.quasar.ui.shortcut

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import es.aria_on_the_planet.quasar.MainActivity
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.data.account.AccountKey
import es.aria_on_the_planet.quasar.data.account.StoredAccount
import es.aria_on_the_planet.quasar.data.account.StoredAccounts
import es.aria_on_the_planet.quasar.data.account.StoredProfile
import es.aria_on_the_planet.quasar.ui.component.icon.Symbols
import es.aria_on_the_planet.quasar.ui.component.image.loadImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/** アカウントのホームを開くショートカットの intent の action (MainActivity が受ける)。 */
const val ActionOpenAccountHome = "es.aria_on_the_planet.quasar.action.OPEN_ACCOUNT_HOME"

/** [ActionOpenAccountHome] の開くアカウントのキー ([AccountKey.value])。 */
private const val ExtraAccountKey = "es.aria_on_the_planet.quasar.extra.ACCOUNT_KEY"

/** アカウントのショートカットの ID の頭 (後ろにアカウントのキー)。 */
private const val IdPrefix = "account-home:"

internal fun accountShortcutId(key: AccountKey): String = IdPrefix + key.value

internal fun accountKeyOfShortcutId(id: String): AccountKey? =
    id.takeIf { it.startsWith(IdPrefix) }?.removePrefix(IdPrefix)?.takeIf { it.isNotEmpty() }?.let(::AccountKey)

/** アカウントのホームを開くショートカットからの intent なら、そのアカウントのキー。 */
fun Intent.accountHomeShortcutKey(): AccountKey? =
    if (action == ActionOpenAccountHome) getStringExtra(ExtraAccountKey)?.takeIf { it.isNotEmpty() }?.let(::AccountKey) else null

/** アカウント [key] のホームを開く intent (MainActivity は singleTask なので、開いていれば `onNewIntent` に届く)。 */
private fun accountHomeIntent(context: Context, key: AccountKey): Intent =
    Intent(ActionOpenAccountHome)
        .setClass(context, MainActivity::class.java)
        .putExtra(ExtraAccountKey, key.value)

/** ショートカットを使ったことをランチャーに伝える (よく使うものを上に出す等の手がかり)。 */
fun reportAccountShortcutUsed(context: Context, key: AccountKey) {
    try {
        ShortcutManagerCompat.reportShortcutUsed(context, accountShortcutId(key))
    } catch (e: Exception) {
        Log.w(TAG, "reportShortcutUsed failed: ${e.javaClass.simpleName}")
    }
}

/**
 * ショートカットの名前に出す表示名: カスタム絵文字の `:shortcode:` を除いて空白を詰める (ランチャーは画像を出せない)。
 * 残りが空なら `@acct`。
 */
internal fun shortcutName(profile: StoredProfile): String {
    val shortcodes = profile.emojis.mapTo(HashSet()) { it.shortcode }
    val name = ShortcodePattern.replace(profile.displayName) { if (it.groupValues[1] in shortcodes) " " else it.value }
        .replace(Whitespace, " ")
        .trim()
    return name.ifEmpty { "@${profile.acct}" }
}

private val ShortcodePattern = Regex(":([a-zA-Z0-9_]+):")
private val Whitespace = Regex("\\s+")

/**
 * ログインしているアカウントごとに、そのアカウントでホーム (タイムライン) を開くショートカット (動的ショートカット) を出す。
 * 出すのは最後に使った順の最大 4 つ ([StoredAccounts.shortcutAccounts])。
 *
 * * アイコンはアカウントのアイコンの画像 (読めなければ人のグリフ) を端末の dynamic color の面に載せた adaptive icon。
 *   システムは渡した Bitmap を持ち続けるので、壁紙を変えて色が変わったときのために、前面に来るたび出し直す
 *   (前面にいる間はレート制限に掛からない)。一覧・表示用の情報が変わったときも出し直す。
 * * 名前は表示名 (短い方) と `@user@host` (長い方。同じ人の複数のアカウントは表示名が同じことが多いので)。
 * * ホームの画面に置いた (pin した) もの: ログインしたままなら名前・アイコンを合わせ、ログアウトしたら押せなくする
 *   (押すと理由が出る)。
 *
 * Application を作った直後、メインスレッドで作る (ProcessLifecycleOwner に登録するため)。
 */
class AccountShortcuts(
    private val context: Context,
    accounts: StateFlow<StoredAccounts>,
    scope: CoroutineScope,
) {
    /** 前面に来た回数 (来るたびに出し直す)。0 の間 (まだ前面に来ていない) は出さない。 */
    private val foregrounds = MutableStateFlow(0)

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = foregrounds.update { it + 1 }
        })
        scope.launch {
            combine(accounts, foregrounds) { state, count -> state.takeIf { count > 0 } }
                .filterNotNull()
                .collectLatest { state ->
                    try {
                        publish(state)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 端末のロック中 (ショートカットは資格情報で暗号化された領域にある) 等。次に前面に来たときにまた出す
                        Log.w(TAG, "Publishing shortcuts failed: ${e.javaClass.simpleName}")
                    }
                }
        }
    }

    private suspend fun publish(state: StoredAccounts) {
        val colors = dynamicLightColorScheme(context)
        val iconSizePx = (AdaptiveIconDp * context.resources.displayMetrics.density).roundToInt()

        val shown = state.shortcutAccounts()
        val dynamic = shown.mapIndexed { rank, account -> shortcutOf(account, rank, colors, iconSizePx) }
        val pinned = withContext(Dispatchers.IO) {
            ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
        }.filter { accountKeyOfShortcutId(it.id) != null }
        withContext(Dispatchers.IO) {
            if (!ShortcutManagerCompat.setDynamicShortcuts(context, dynamic)) Log.w(TAG, "Shortcuts are rate-limited")
        }

        // ホームの画面に置いたもの: 動的なものは上で更新済み。それ以外で、まだログインしているものは合わせる
        val shownKeys = shown.mapTo(HashSet()) { it.key }
        val pinnedAccounts = pinned.mapNotNull { info -> accountKeyOfShortcutId(info.id)?.let(state::find) }
            .filter { it.key !in shownKeys }
        if (pinnedAccounts.isNotEmpty()) {
            val updates = pinnedAccounts.map { shortcutOf(it, rank = 0, colors, iconSizePx) }
            withContext(Dispatchers.IO) { ShortcutManagerCompat.updateShortcuts(context, updates) }
        }
        // ログアウトしたアカウントのものは押せなくする (キーは使い回さないので、戻すことは無い)
        val loggedOut = pinned.filter { info -> info.isEnabled && accountKeyOfShortcutId(info.id)?.let(state::find) == null }
            .map { it.id }
        if (loggedOut.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                ShortcutManagerCompat.disableShortcuts(context, loggedOut, context.getString(R.string.shortcut_account_logged_out))
            }
        }
    }

    private suspend fun shortcutOf(account: StoredAccount, rank: Int, colors: ColorScheme, iconSizePx: Int): ShortcutInfoCompat {
        val profile = account.profile
        val avatar = profile?.avatarStaticUrl?.let { url ->
            try {
                loadImageBitmap(context, url, avatarSizePx(iconSizePx))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading the avatar failed: ${e.javaClass.simpleName}")
                null
            }
        }
        val icon = withContext(Dispatchers.Default) {
            accountShortcutIcon(iconSizePx, colors, avatar, Symbols.Filled.Person)
        }
        return ShortcutInfoCompat.Builder(context, accountShortcutId(account.key))
            .setShortLabel(profile?.let(::shortcutName) ?: account.host)
            .setLongLabel(account.label)
            .setIcon(icon)
            .setIntent(accountHomeIntent(context, account.key))
            // ランチャーに出る Activity のどれのアイコンに付けるか。debug ではギャラリーもランチャーに出るので明示する
            .setActivity(ComponentName(context, MainActivity::class.java))
            .setRank(rank)
            .build()
    }
}

private const val TAG = "AccountShortcuts"
