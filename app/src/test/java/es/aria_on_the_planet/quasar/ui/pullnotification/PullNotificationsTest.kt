package es.aria_on_the_planet.quasar.ui.pullnotification

import es.aria_on_the_planet.quasar.data.notification.NotificationReadState
import es.aria_on_the_planet.quasar.domain.model.CustomEmoji
import es.aria_on_the_planet.quasar.domain.model.Notification
import es.aria_on_the_planet.quasar.domain.model.NotificationType
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PullNotificationsTest {
    private fun user(id: String) = User(id, "u$id", "User $id", "https://e", "", "", emptyList())
    private fun post(id: String) = Post(id, user("me"), "", Instant.EPOCH, 0, 0, 0, emptyList(), statusId = id)

    private fun notification(id: Int, type: NotificationType, who: String, postId: String? = null) =
        Notification(id.toString(), type, Instant.ofEpochSecond(id.toLong()), user(who), postId?.let(::post))

    @Test
    fun newerIdComparesNumerically() {
        assertEquals("100", newerId("99", "100"))
        assertEquals("100", newerId("100", null))
        assertEquals("7", newerId(null, "7"))
        assertNull(newerId(null, null))
        assertTrue(isNewer("100", "99"))
        assertFalse(isNewer("99", "99"))
        assertTrue(isNewer("1", null))
    }

    @Test
    fun readIdIsTheNewerOfLocalAndServer() {
        assertEquals("20", NotificationReadState(localReadId = "20", serverReadId = "9").readId)
        assertEquals("30", NotificationReadState(localReadId = "20", serverReadId = "30").readId)
        assertNull(NotificationReadState().readId)
    }

    @Test
    fun showsOnlyNotificationsNewerThanReadAndNotified() {
        val fetched = listOf(15, 12, 10, 8).map { notification(it, NotificationType.Mention, "a") }
        val state = NotificationReadState(localReadId = "8", serverReadId = "5", notifiedId = "10")
        assertEquals(listOf("15", "12"), notificationsToShow(fetched, state).map { it.id })
        // サーバで (Web で) 読んだ位置が進んでいれば、そこまでは出さない
        assertEquals(listOf("15"), notificationsToShow(fetched, state.copy(serverReadId = "12")).map { it.id })
    }

    @Test
    fun groupsReactionsOnTheSamePostAndFollows() {
        val fetched = listOf(
            notification(9, NotificationType.Favourite, "a", postId = "p1"),
            notification(8, NotificationType.Mention, "b", postId = "p2"),
            notification(7, NotificationType.Favourite, "c", postId = "p1"),
            notification(6, NotificationType.Reblog, "a", postId = "p1"),
            notification(5, NotificationType.Follow, "d"),
            notification(4, NotificationType.Favourite, "a", postId = "p1"),
            notification(3, NotificationType.Follow, "e"),
            notification(2, NotificationType.Mention, "b", postId = "p3"),
        )
        val items = groupForSystem(fetched)
        assertEquals(listOf("favourite:p1", "n:8", "reblog:p1", "follow", "n:2"), items.map { it.key })
        val favourites = items.first()
        assertEquals("9", favourites.latestId)
        // 同じ人は 1 人に数える (新しい順)
        assertEquals(listOf("a", "c"), favourites.accounts.map { it.inServerId })
        assertEquals(listOf("d", "e"), items[3].accounts.map { it.inServerId })
    }

    @Test
    fun accountsAreCountedTogetherWithTheShownNotification() {
        val item = groupForSystem(listOf(notification(9, NotificationType.Favourite, "a", postId = "p1"))).single()
        val shown = ShownPullNotification("favourite:p1", latestId = "4", accountIds = listOf("b", "a"))
        assertEquals(listOf("a", "b"), item.accountIdsWith(shown))
        assertEquals(listOf("a"), item.accountIdsWith(null))
    }

    @Test
    fun cancelsShownNotificationsUpToTheReadPosition() {
        val shown = listOf(
            ShownPullNotification("n:12", "12", listOf("a")),
            ShownPullNotification("n:10", "10", listOf("a")),
            ShownPullNotification("favourite:p1", "9", listOf("a")),
        )
        assertEquals(listOf("n:10", "favourite:p1"), shown.readUpTo("10").map { it.key })
        assertEquals(emptyList<ShownPullNotification>(), shown.readUpTo(null))
    }

    @Test
    fun targetOpensPostProfileOrNotifications() {
        val favourite = groupForSystem(listOf(notification(9, NotificationType.Favourite, "a", postId = "p1"))).single()
        assertEquals(PullNotificationTarget.Post("p1"), favourite.target())
        val follow = groupForSystem(listOf(notification(9, NotificationType.Follow, "a"))).single()
        assertEquals(PullNotificationTarget.Profile("a"), follow.target())
        // 前に出ていた分と合わせて複数人なら通知のカラム
        assertEquals(PullNotificationTarget.Notifications, follow.target(accountCount = 2))
        val request = groupForSystem(listOf(notification(9, NotificationType.FollowRequest, "b"))).single()
        assertEquals(PullNotificationTarget.Profile("b"), request.target())
    }

    @Test
    fun plainNameDropsCustomEmojis() {
        val emoji = CustomEmoji("blob", "https://e/blob.png", "https://e/blob.png")
        assertEquals("Alice", user("a").copy(displayName = ":blob: Alice :blob:", emojis = listOf(emoji)).plainName())
        // 知らないショートコードは残す
        assertEquals(":x: Bob", user("b").copy(displayName = ":x: Bob").plainName())
        assertEquals("ua", user("a").copy(displayName = ":blob:", emojis = listOf(emoji)).plainName())
    }

    @Test
    fun markerIsSentOnlyWhenAheadAndAfterTheInterval() {
        val interval = NotificationReadTracker.MarkerInterval
        val state = NotificationReadState(localReadId = "20", serverReadId = "10", markerSentAtMillis = 1_000_000L)
        assertTrue(NotificationReadTracker.shouldSendMarker(state, 1_000_000L + interval))
        assertFalse(NotificationReadTracker.shouldSendMarker(state, 1_000_000L + interval - 1))
        // サーバの方が進んでいる (Web で先に読んだ) なら送らない
        assertFalse(NotificationReadTracker.shouldSendMarker(state.copy(serverReadId = "20"), 1_000_000L + interval))
        assertFalse(NotificationReadTracker.shouldSendMarker(state.copy(localReadId = null), 1_000_000L + interval))
        // 一度も送っていない・時計が戻った
        assertTrue(NotificationReadTracker.shouldSendMarker(state.copy(markerSentAtMillis = 0L), 1_000_000L))
        assertTrue(NotificationReadTracker.shouldSendMarker(state, 0L))
    }
}
