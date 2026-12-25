package es.aria_on_the_planet.quasar.ui.navigation

import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import es.aria_on_the_planet.quasar.ui.component.layout.ForegroundScope

/**
 * 各画面に、[backStack] の一番上 (= 手前) にあるかを伝える (`LocalInForeground`)。上に画面を積んだ時点で、遷移の
 * アニメーションを待たずに `false` になる。下の画面を出したまま重ねる画面 (メディアビューア・詳細のパネル) でも同じ。
 */
fun ((NavKey) -> NavEntry<NavKey>).trackingForeground(backStack: List<NavKey>): (NavKey) -> NavEntry<NavKey> = { key ->
    val entry = this(key)
    NavEntry(navEntry = entry) {
        // backStack は snapshot の状態なので、ここで読めば積み下ろしに追従する
        ForegroundScope(backStack.lastOrNull() == key) { entry.Content() }
    }
}
