package cloud.mallne.dicentra.areaassist.codex.sync

import cloud.mallne.dicentra.areaassist.model.parcel.KeyType
import cloud.mallne.dicentra.areaassist.model.sync.SyncAggregateResponse
import cloud.mallne.dicentra.areaassist.model.sync.SyncEntryFull
import cloud.mallne.dicentra.areaassist.model.sync.SyncPacket
import cloud.mallne.dicentra.areaassist.model.sync.SyncUpsert
import cloud.mallne.dicentra.areaassist.statics.Serialization
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class ParcelPropertySyncContractTest {
    @Test
    fun existingParcelLinkWireFormatRemainsUnchanged() {
        val packet: SyncPacket = SyncPacket.ParcelLink("parcel", "provider")
        val encoded = Serialization().encodeToString(packet)
        assertTrue(encoded.contains("\"type\""))
        assertTrue(encoded.contains("\"forParcel\""))
        assertEquals(packet, Serialization().decodeFromString<SyncPacket>(encoded))
    }

    @Test
    fun appUploadCanBeChecksummedAndReturnedByCodex() {
        val now = Instant.fromEpochMilliseconds(1234)
        val packet = SyncPacket.ParcelPropertyPacket(
            link = SyncPacket.ParcelLink("parcel", "provider"),
            key = "name", value = JsonPrimitive("value"), type = KeyType.STRING, updated = now,
        )
        val appBody = Serialization().encodeToString<Map<String, SyncUpsert>>(mapOf("request" to SyncUpsert.New(packet, null)))
        val serverRequest = Serialization().decodeFromString<Map<String, SyncUpsert>>(appBody)
        val received = assertIs<SyncUpsert.New>(serverRequest.getValue("request")).packet
        assertEquals(packet, received)
        val checksum = JvmSyncChecksumGenerator().compute(received)
        assertEquals(64, checksum.length)
        assertNotEquals(checksum, JvmSyncChecksumGenerator().compute(packet.copy(value = JsonPrimitive("changed"))))
        val entry = SyncEntryFull(
            scope = "user:alice", fingerprint = "fingerprint", packet = received,
            checksum = checksum, version = 1, created = now, updated = now, blame = "alice",
        )
        val response = SyncAggregateResponse(listOf(entry), now)
        val serverBody = Serialization().encodeToString(response)
        val appResponse = Serialization().decodeFromString<SyncAggregateResponse>(serverBody)
        assertEquals(packet, appResponse.entries.single().packet)
        assertEquals(checksum, appResponse.entries.single().checksum)
    }
}
