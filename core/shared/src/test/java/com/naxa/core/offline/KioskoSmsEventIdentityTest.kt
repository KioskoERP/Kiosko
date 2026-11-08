package com.naxa.core.offline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KioskoSmsEventIdentityTest {
    private fun create(
        organizationId: String = "org-1",
        outletId: String = "outlet-1",
        deviceId: String = "device-1",
        timestampEpochMs: Long = 1_800_000_000_000L,
        sourceMessageId: String? = "145",
        body: String = "Dépôt effectué par 698354639 CLIENT to 658174722 POS.",
    ) = KioskoSmsEventIdentity.create(
        organizationId = organizationId,
        outletId = outletId,
        deviceId = deviceId,
        sender = "OrangeMoney",
        timestampEpochMs = timestampEpochMs,
        body = body,
        sourceMessageId = sourceMessageId,
    )

    @Test
    fun importAndLiveCaptureUsingSameProviderTimestampResolveToSameIdentity() {
        val providerTimestamp = 1_800_000_000_000L
        assertEquals(
            create(deviceId = "device-live", timestampEpochMs = providerTimestamp, sourceMessageId = "145"),
            create(deviceId = "device-import", timestampEpochMs = providerTimestamp, sourceMessageId = "991"),
        )
    }

    @Test
    fun sameMessageOnDifferentDevicesHasSameStableEventId() {
        assertEquals(create(deviceId = "device-1"), create(deviceId = "device-2"))
    }

    @Test
    fun differentAndroidInboxRowIdsDoNotChangeCrossDeviceIdentity() {
        assertEquals(create(sourceMessageId = "145"), create(deviceId = "device-2", sourceMessageId = "991"))
    }

    @Test
    fun sameMessageOnDifferentOutletsHasDistinctLocalEventIds() {
        assertNotEquals(create(outletId = "outlet-1"), create(outletId = "outlet-2"))
    }

    @Test
    fun sameMessageOnDifferentOrganizationsHasDistinctLocalEventIds() {
        assertNotEquals(create(organizationId = "org-1"), create(organizationId = "org-2"))
    }

    @Test
    fun fallbackWithoutProviderRowUsesTimestampAndBody() {
        assertNotEquals(
            create(sourceMessageId = null, timestampEpochMs = 1_800_000_000_000L),
            create(sourceMessageId = null, timestampEpochMs = 1_800_000_001_000L),
        )
        assertNotEquals(
            create(sourceMessageId = null, body = "message 1"),
            create(sourceMessageId = null, body = "message 2"),
        )
    }

    @Test
    fun identityIsUuidShapedAndDoesNotContainSourceBody() {
        val id = create()
        assertTrue(id.matches(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")))
        assertTrue(!id.contains("698354639"))
        assertTrue(!id.contains("Dépôt"))
    }
}
