package es.aria_on_the_planet.quasar.ui.component.text

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection

/**
 * 段落の向き (右から左 / 左から右) を中身から決めるスタイル (段落ごとに最初の強い向きの文字。無ければ画面の向き)。
 * ユーザーが書いた文字 (本文・名前・自己紹介・入力欄) に使う。向きを指定済みのスタイルはそのまま。
 *
 * Compose の文字は `textDirection` が未指定だと中身ではなく画面のレイアウトの向き (英語・日本語の UI なら左から右) で
 * 段落を組むので、アラビア語・ヘブライ語のポストが左寄せになり、文末の句読点が逆側に付く。`TextAlign.Start` (既定) は
 * 段落の向きに従うので、中身が右から左なら右寄せになる。
 *
 * UI の文に名前を差し込んだもの (「〇〇さんがお気に入りに登録しました」等) には使わない (名前が右から左の文字だと、
 * 文全体が右から左で組まれる)。
 */
fun TextStyle.withContentDirection(): TextStyle =
    if (textDirection == TextDirection.Unspecified) copy(textDirection = TextDirection.Content) else this

/**
 * UI の文に差し込むユーザーの文字列 (表示名等) を Unicode の分離 (FSI U+2068 … PDI U+2069。UAX #9) で囲む。
 *
 * 段落の向きは文 (UI の言語) のまま、名前の中の向きは名前自身の最初の強い文字で決まり、名前の前後の記号・数字が
 * 名前の向きに巻き込まれない (右から左の名前の直後の「: 3」等が名前の側に並び替わらない)。HTML で組むときは
 * エスケープの後・`<b>` の内側で使う。
 */
fun String.bidiIsolated(): String = "⁨$this⁩"
