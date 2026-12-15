package es.aria_on_the_planet.quasar.data.notification

import es.aria_on_the_planet.quasar.data.mapper.toDomain
import es.aria_on_the_planet.quasar.data.remote.MastodonApi
import es.aria_on_the_planet.quasar.data.session.Session
import es.aria_on_the_planet.quasar.domain.model.Notification

/**
 * 通知の読んだ位置 (`/api/v1/markers` の `notifications`。Mastodon Web と共有) と、それより新しい通知の取得。
 * 通知のカラム (読んだ位置を送る) と裏の確認 (`PullNotificationWorker`) が使う。
 *
 * キャッシュの DB に触らないので、使っていないアカウントの分も依存 (`AccountContext`) を作らずに使える。
 */
class NotificationMarkers(private val session: Session, private val api: MastodonApi) {
    /** サーバの読んだ位置。一度も保存されていなければ `null`。 */
    suspend fun readId(): String? = api.notificationMarker(session.serverUrl, session.accessToken)?.lastReadId

    /** 読んだ位置を [lastReadId] にする。応答の位置 (他から先に進められていればそちら) を返す。 */
    suspend fun save(lastReadId: String): String? =
        api.saveNotificationMarker(session.serverUrl, session.accessToken, lastReadId)?.lastReadId

    /**
     * [sinceId] より新しい通知を新しい順に最大 [limit] 件 (v1、まとめない)。[sinceId] が `null` なら最新の [limit] 件。
     * 中のポスト・アカウントはキャッシュに書かない。
     */
    suspend fun newerThan(sinceId: String?, limit: Int = MastodonApi.DEFAULT_LIMIT): List<Notification> =
        api.notifications(session.serverUrl, session.accessToken, sinceId = sinceId, limit = limit).map { it.toDomain() }
}
