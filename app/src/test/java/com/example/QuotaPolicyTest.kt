package com.example

import com.example.data.PlanStatus
import com.example.data.QuotaCheckResult
import com.example.data.QuotaPeriodKeys
import com.example.data.QuotaPolicy
import com.example.data.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaPolicyTest {

    private val today = QuotaPeriodKeys(
        dayKey = "2026-12-28",
        weekKey = "2026-W52",
        monthKey = "2026-12",
    )

    private val tomorrow = QuotaPeriodKeys(
        dayKey = "2026-12-29",
        weekKey = "2026-W52",
        monthKey = "2026-12",
    )

    private fun profile(
        plan: PlanStatus,
        totalGratis: Long = 0L,
        day: Long = 0L,
        week: Long = 0L,
        month: Long = 0L,
        dayKey: String = today.dayKey,
        weekKey: String = today.weekKey,
        monthKey: String = today.monthKey,
    ) = UserProfile(
        userId = "u1",
        planStatus = plan.wire,
        totalVideoGratis = totalGratis,
        videoHariIni = day,
        videoMingguIni = week,
        videoBulanIni = month,
        lastDayKey = dayKey,
        lastWeekKey = weekKey,
        lastMonthKey = monthKey,
    )

    @Test
    fun gratis_enforcesTotalAndDailyCapsWithExactMessages() {
        assertEquals(QuotaCheckResult.Allowed, QuotaPolicy.evaluate(profile(PlanStatus.GRATIS, 0, 0), today))

        val totalDenied = QuotaPolicy.evaluate(profile(PlanStatus.GRATIS, totalGratis = 3, day = 0), today)
        assertTrue(totalDenied is QuotaCheckResult.Denied)
        assertEquals("Jatah gratis habis. Upgrade ke PRO untuk lanjut.", (totalDenied as QuotaCheckResult.Denied).message)

        val dayDenied = QuotaPolicy.evaluate(profile(PlanStatus.GRATIS, totalGratis = 1, day = 1), today)
        assertTrue(dayDenied is QuotaCheckResult.Denied)
        assertEquals("Besok lagi ya, jatah gratis hari ini habis.", (dayDenied as QuotaCheckResult.Denied).message)

        // Next day resets daily counter while keeping totalGratis
        assertEquals(QuotaCheckResult.Allowed, QuotaPolicy.evaluate(profile(PlanStatus.GRATIS, totalGratis = 1, day = 1), tomorrow))
    }

    @Test
    fun harian_enforcesDailyLimit3() {
        assertEquals(QuotaCheckResult.Allowed, QuotaPolicy.evaluate(profile(PlanStatus.HARIAN, day = 2), today))
        val denied = QuotaPolicy.evaluate(profile(PlanStatus.HARIAN, day = 3), today)
        assertTrue(denied is QuotaCheckResult.Denied)
        assertEquals("Jatah harian habis.", (denied as QuotaCheckResult.Denied).message)
    }

    @Test
    fun mingguan_enforcesWeekly15AndDaily3() {
        assertEquals(QuotaCheckResult.Allowed, QuotaPolicy.evaluate(profile(PlanStatus.MINGGUAN, day = 2, week = 14), today))
        assertTrue(QuotaPolicy.evaluate(profile(PlanStatus.MINGGUAN, day = 0, week = 15), today) is QuotaCheckResult.Denied)
        assertTrue(QuotaPolicy.evaluate(profile(PlanStatus.MINGGUAN, day = 3, week = 5), today) is QuotaCheckResult.Denied)
    }

    @Test
    fun bulananPro_enforcesMonthly60AndDaily3() {
        assertEquals(QuotaCheckResult.Allowed, QuotaPolicy.evaluate(profile(PlanStatus.BULANAN_PRO, day = 2, month = 59), today))
        assertTrue(QuotaPolicy.evaluate(profile(PlanStatus.BULANAN_PRO, day = 0, month = 60), today) is QuotaCheckResult.Denied)
        assertTrue(QuotaPolicy.evaluate(profile(PlanStatus.BULANAN_PRO, day = 3, month = 10), today) is QuotaCheckResult.Denied)
    }

    @Test
    fun premiumVeo_enforcesMonthly20AndDaily1() {
        assertEquals(QuotaCheckResult.Allowed, QuotaPolicy.evaluate(profile(PlanStatus.PREMIUM_VEO, day = 0, month = 19), today))
        assertTrue(QuotaPolicy.evaluate(profile(PlanStatus.PREMIUM_VEO, day = 0, month = 20), today) is QuotaCheckResult.Denied)
        assertTrue(QuotaPolicy.evaluate(profile(PlanStatus.PREMIUM_VEO, day = 1, month = 5), today) is QuotaCheckResult.Denied)
    }

    @Test
    fun buildIncrementUpdate_rollsOverDayAndIncrementsGratisOnlyOnGratisPlan() {
        val nextGratis = QuotaPolicy.buildIncrementUpdate(
            profile(PlanStatus.GRATIS, totalGratis = 1, day = 1, week = 1, month = 1),
            tomorrow,
        )
        assertEquals(2L, nextGratis["totalVideoGratis"])
        assertEquals(1L, nextGratis["videoHariIni"])
        assertEquals(2L, nextGratis["videoMingguIni"])
        assertEquals(2L, nextGratis["videoBulanIni"])
        assertEquals(tomorrow.dayKey, nextGratis["lastDayKey"])

        val nextPro = QuotaPolicy.buildIncrementUpdate(
            profile(PlanStatus.BULANAN_PRO, totalGratis = 3, day = 1, week = 5, month = 10),
            today,
        )
        assertEquals(3L, nextPro["totalVideoGratis"])
        assertEquals(2L, nextPro["videoHariIni"])
        assertEquals(6L, nextPro["videoMingguIni"])
        assertEquals(11L, nextPro["videoBulanIni"])
    }
}
