package com.mkx.hrttracker.healthconnect

import android.annotation.SuppressLint
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthConnectManagerTest {
    // The fakes model this end, so only this sees the real read's filter.
    @SuppressLint("RestrictedApi")
    @Test
    fun latestWeightRequest_endsAtNow() {
        val now = Instant.parse("2026-10-16T09:00:00Z")

        // Never open-ended (Android 14+ would end it at now + 1 day) and never
        // beyond now: a record dated after now makes the whole read throw there.
        assertEquals(now, latestWeightRequest(now).timeRangeFilter.endTime)
    }

    // On Android 9–13 a Health Connect app that never answers its bind leaves both calls waiting.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aHealthConnectThatNeverAnswers_failsBothCalls() = runTest {
        val client = mockk<HealthConnectClient>()
        coEvery { client.permissionController.getGrantedPermissions() } coAnswers { awaitCancellation() }
        coEvery { client.readRecords(any<ReadRecordsRequest<WeightRecord>>()) } coAnswers { awaitCancellation() }
        mockkObject(HealthConnectClient.Companion)
        try {
            every { HealthConnectClient.getOrCreate(any(), any()) } returns client
            val manager = AndroidHealthConnectManager(mockk(relaxed = true))

            val access = runCatching { manager.hasWeightAccess() }
            assertTrue(access.exceptionOrNull() is TimeoutCancellationException)
            val read = runCatching { manager.readLatestWeight(Instant.EPOCH) }
            assertTrue(read.exceptionOrNull() is TimeoutCancellationException)
        } finally {
            unmockkObject(HealthConnectClient.Companion)
        }
    }
}
