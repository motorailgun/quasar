package es.aria_on_the_planet.quasar.ui.component.permission

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import es.aria_on_the_planet.quasar.data.network.resolvesToLocalNetwork
import kotlinx.coroutines.CompletableDeferred

/** ローカルネットワークの権限 (`ACCESS_LOCAL_NETWORK`) がある端末か (Android 17 から)。無い端末では要らない。 */
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.CINNAMON_BUN)
fun localNetworkPermissionExists(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN

/** ローカルネットワークへのアクセスが許されているか (権限がある、または要らない端末)。 */
fun hasLocalNetworkAccess(context: Context): Boolean =
    !localNetworkPermissionExists() ||
        context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

/**
 * Android の設定のこのアプリのページ (アプリ情報) を開く。権限のページを直に開く intent はアプリからは使えないので、
 * そこから「権限」→「付近のデバイス」と辿ってもらう。
 */
fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // 設定アプリの無い端末は想定しない (何もしない)
    }
}

/**
 * 端末と同じサブネットのサーバに繋ぐための権限 `ACCESS_LOCAL_NETWORK` を求める口。Android 17 (targetSdk 37) から要る。
 * 無いと TCP の接続が返らず、OkHttp の接続のタイムアウト (10 秒) で失敗する。求めるのはログインの始め
 * ([es.aria_on_the_planet.quasar.ui.login.LoginScreen]) だけで、後から許可するのは設定の「実験的機能」から
 * Android の設定を開いてもらう。
 */
class LocalNetworkPermission internal constructor(
    private val context: Context,
    private val launch: () -> Unit,
) {
    internal var pending: CompletableDeferred<Unit>? = null

    /**
     * [serverUrl] が端末と同じサブネットにあり、権限が無ければ求めて、答えが出るまで待つ。許可されたかは返さない
     * (拒否されても呼び出し側はそのまま進め、繋がらなければいつもどおり失敗にする)。
     */
    suspend fun requestIfNeeded(serverUrl: String) {
        if (hasLocalNetworkAccess(context)) return
        if (!resolvesToLocalNetwork(context, serverUrl)) return
        if (hasLocalNetworkAccess(context)) return
        val result = CompletableDeferred<Unit>()
        pending?.complete(Unit)
        pending = result
        launch()
        result.await()
    }
}

@Composable
fun rememberLocalNetworkPermission(): LocalNetworkPermission {
    val context = LocalContext.current
    val holder = remember { arrayOfNulls<LocalNetworkPermission>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        holder[0]?.let { permission ->
            permission.pending?.complete(Unit)
            permission.pending = null
        }
    }
    return remember(context, launcher) {
        LocalNetworkPermission(context) {
            if (localNetworkPermissionExists()) launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }.also { holder[0] = it }
    }
}
