package es.aria_on_the_planet.quasar.ui.component.composer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import es.aria_on_the_planet.quasar.domain.model.settings.MediaPickerType
import kotlinx.coroutines.launch

/**
 * メディアのピッカー ([EmbeddedMediaPicker]) を載せる下からのシート (種類 [MediaPickerType.InApp])。最初は半分の高さで開き、
 * 引き上げるとピッカーも全体表示に切り替わる。
 *
 * @param picker 中身。引数は、全体表示にするかと、シートを引っ込めて閉じる関数 (Done で呼ぶ)。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaPickerSheet(
    onDismiss: () -> Unit,
    picker: @Composable (expanded: Boolean, close: () -> Unit) -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Box(Modifier.fillMaxSize()) {
            picker(sheetState.currentValue == SheetValue.Expanded) {
                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
            }
        }
    }
}
