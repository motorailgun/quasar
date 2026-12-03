package es.aria_on_the_planet.quasar.domain.model.settings

import es.aria_on_the_planet.quasar.domain.model.NetworkCost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnknownMediaSettingsTest {
    @Test
    fun eachNetworkCostUsesItsOwnLimit() {
        val settings = UnknownMediaSettings(maxSizeMegabytes = 80, meteredMaxSizeMegabytes = 20, dataSaverMaxSizeMegabytes = 5)
        assertEquals(80_000_000L, settings.maxSizeBytes(NetworkCost.Unmetered))
        assertEquals(20_000_000L, settings.maxSizeBytes(NetworkCost.Metered))
        assertEquals(5_000_000L, settings.maxSizeBytes(NetworkCost.DataSaver))
    }

    @Test
    fun defaultsAreInRange() {
        val defaults = UnknownMediaSettings()
        listOf(defaults.maxSizeMegabytes, defaults.meteredMaxSizeMegabytes, defaults.dataSaverMaxSizeMegabytes).forEach {
            assertTrue(it in UnknownMediaSettings.MaxSizeRange)
        }
    }
}
