package com.example.data

import java.util.Calendar
import java.util.Locale

enum class PlanStatus(
    val wire: String,
    val label: String,
    val summary: String,
    val priceIdr: Long,
    val priceLabel: String,
    val includesVeo: Boolean,
    val dailyLimit: Long,
    val weeklyLimit: Long?,
    val monthlyLimit: Long?,
    val lifetimeFreeLimit: Long?,
) {
    GRATIS(
        wire = "GRATIS",
        label = "GRATIS",
        summary = "3 video demo lokal total · maks 1 video/hari",
        priceIdr = 0L,
        priceLabel = "Gratis",
        includesVeo = false,
        dailyLimit = 1L,
        weeklyLimit = null,
        monthlyLimit = null,
        lifetimeFreeLimit = 3L,
    ),
    HARIAN(
        wire = "HARIAN",
        label = "HARIAN",
        summary = "Maks 3 video Veo/hari",
        priceIdr = 59_000L,
        priceLabel = "Rp 59.000 / hari",
        includesVeo = true,
        dailyLimit = 3L,
        weeklyLimit = null,
        monthlyLimit = null,
        lifetimeFreeLimit = null,
    ),
    MINGGUAN(
        wire = "MINGGUAN",
        label = "MINGGUAN",
        summary = "15 video Veo/minggu · maks 3 video/hari",
        priceIdr = 299_000L,
        priceLabel = "Rp 299.000 / minggu",
        includesVeo = true,
        dailyLimit = 3L,
        weeklyLimit = 15L,
        monthlyLimit = null,
        lifetimeFreeLimit = null,
    ),
    BULANAN_PRO(
        wire = "BULANAN PRO",
        label = "BULANAN PRO",
        summary = "60 video Veo/bulan · maks 3 video/hari",
        priceIdr = 1_099_000L,
        priceLabel = "Rp 1.099.000 / bulan",
        includesVeo = true,
        dailyLimit = 3L,
        weeklyLimit = null,
        monthlyLimit = 60L,
        lifetimeFreeLimit = null,
    ),
    PREMIUM_VEO(
        wire = "PREMIUM Veo",
        label = "PREMIUM Veo",
        summary = "20 video Veo/bulan · maks 1 video/hari",
        priceIdr = 379_000L,
        priceLabel = "Rp 379.000 / bulan",
        includesVeo = true,
        dailyLimit = 1L,
        weeklyLimit = null,
        monthlyLimit = 20L,
        lifetimeFreeLimit = null,
    );

    companion object {
        fun fromWire(value: String?): PlanStatus =
            entries.firstOrNull { it.wire == value } ?: GRATIS
    }
}

data class QuotaPeriodKeys(
    val dayKey: String,
    val weekKey: String,
    val monthKey: String,
) {
    companion object {
        fun current(cal: Calendar = Calendar.getInstance()): QuotaPeriodKeys {
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH) + 1
            val day = cal.get(Calendar.DAY_OF_MONTH)

            val isoCal = (cal.clone() as Calendar).apply {
                firstDayOfWeek = Calendar.MONDAY
                minimalDaysInFirstWeek = 4
            }
            val week = isoCal.get(Calendar.WEEK_OF_YEAR)
            val weekYear = when {
                isoCal.get(Calendar.MONTH) == Calendar.JANUARY && week >= 52 -> isoCal.get(Calendar.YEAR) - 1
                isoCal.get(Calendar.MONTH) == Calendar.DECEMBER && week == 1 -> isoCal.get(Calendar.YEAR) + 1
                else -> isoCal.get(Calendar.YEAR)
            }

            return QuotaPeriodKeys(
                dayKey = String.format(Locale.US, "%04d-%02d-%02d", year, month, day),
                weekKey = String.format(Locale.US, "%04d-W%02d", weekYear, week),
                monthKey = String.format(Locale.US, "%04d-%02d", year, month),
            )
        }
    }
}

data class EffectiveQuotaUsage(
    val plan: PlanStatus,
    val totalGratis: Long,
    val hariIni: Long,
    val mingguIni: Long,
    val bulanIni: Long,
    val dayKey: String,
    val weekKey: String,
    val monthKey: String,
)

sealed interface QuotaCheckResult {
    data object Allowed : QuotaCheckResult
    data class Denied(val message: String, val suggestUpgrade: Boolean = false) : QuotaCheckResult
}

object QuotaPolicy {
    fun effectiveUsage(
        profile: UserProfile,
        keys: QuotaPeriodKeys = QuotaPeriodKeys.current(),
    ): EffectiveQuotaUsage {
        val plan = PlanStatus.fromWire(profile.planStatus)
        val dayForward = profile.lastDayKey.isBlank() || keys.dayKey > profile.lastDayKey
        val weekForward = profile.lastWeekKey.isBlank() || keys.weekKey > profile.lastWeekKey
        val monthForward = profile.lastMonthKey.isBlank() || keys.monthKey > profile.lastMonthKey

        val effectiveDay = if (dayForward) 0L else profile.videoHariIni.coerceAtLeast(0L)
        val effectiveWeek = if (weekForward) 0L else profile.videoMingguIni.coerceAtLeast(0L)
        val effectiveMonth = if (monthForward) 0L else profile.videoBulanIni.coerceAtLeast(0L)

        val resolvedDayKey = if (dayForward) keys.dayKey else profile.lastDayKey
        val resolvedWeekKey = if (weekForward) keys.weekKey else profile.lastWeekKey
        val resolvedMonthKey = if (monthForward) keys.monthKey else profile.lastMonthKey

        return EffectiveQuotaUsage(
            plan = plan,
            totalGratis = profile.totalVideoGratis.coerceAtLeast(0L),
            hariIni = effectiveDay,
            mingguIni = effectiveWeek,
            bulanIni = effectiveMonth,
            dayKey = resolvedDayKey,
            weekKey = resolvedWeekKey,
            monthKey = resolvedMonthKey,
        )
    }

    fun evaluate(
        profile: UserProfile,
        keys: QuotaPeriodKeys = QuotaPeriodKeys.current(),
    ): QuotaCheckResult {
        val usage = effectiveUsage(profile, keys)
        return when (usage.plan) {
            PlanStatus.GRATIS -> when {
                usage.totalGratis >= 3L -> QuotaCheckResult.Denied(
                    message = "Jatah gratis habis. Upgrade ke PRO untuk lanjut.",
                    suggestUpgrade = true,
                )
                usage.hariIni >= 1L -> QuotaCheckResult.Denied(
                    message = "Besok lagi ya, jatah gratis hari ini habis.",
                    suggestUpgrade = true,
                )
                else -> QuotaCheckResult.Allowed
            }
            PlanStatus.HARIAN -> when {
                usage.hariIni >= 3L -> QuotaCheckResult.Denied(
                    message = "Jatah harian Veo habis (3/3).",
                    suggestUpgrade = true,
                )
                else -> QuotaCheckResult.Allowed
            }
            PlanStatus.MINGGUAN -> when {
                usage.mingguIni >= 15L -> QuotaCheckResult.Denied(
                    message = "Jatah mingguan Veo habis (15/15).",
                    suggestUpgrade = true,
                )
                usage.hariIni >= 3L -> QuotaCheckResult.Denied(
                    message = "Jatah harian Veo habis (3/3).",
                    suggestUpgrade = false,
                )
                else -> QuotaCheckResult.Allowed
            }
            PlanStatus.BULANAN_PRO -> when {
                usage.bulanIni >= 60L -> QuotaCheckResult.Denied(
                    message = "Jatah bulanan PRO Veo habis (60/60).",
                    suggestUpgrade = true,
                )
                usage.hariIni >= 3L -> QuotaCheckResult.Denied(
                    message = "Jatah harian Veo habis (3/3).",
                    suggestUpgrade = false,
                )
                else -> QuotaCheckResult.Allowed
            }
            PlanStatus.PREMIUM_VEO -> when {
                usage.bulanIni >= 20L -> QuotaCheckResult.Denied(
                    message = "Jatah bulanan PREMIUM Veo habis (20/20).",
                    suggestUpgrade = false,
                )
                usage.hariIni >= 1L -> QuotaCheckResult.Denied(
                    message = "Jatah harian PREMIUM Veo habis (1/1).",
                    suggestUpgrade = false,
                )
                else -> QuotaCheckResult.Allowed
            }
        }
    }

    fun buildIncrementUpdate(
        profile: UserProfile,
        keys: QuotaPeriodKeys = QuotaPeriodKeys.current(),
    ): Map<String, Any> {
        val usage = effectiveUsage(profile, keys)
        val nextTotal = if (usage.plan == PlanStatus.GRATIS) usage.totalGratis + 1L else usage.totalGratis
        return mapOf(
            "totalVideoGratis" to nextTotal,
            "videoHariIni" to (usage.hariIni + 1L),
            "videoMingguIni" to (usage.mingguIni + 1L),
            "videoBulanIni" to (usage.bulanIni + 1L),
            "lastDayKey" to usage.dayKey,
            "lastWeekKey" to usage.weekKey,
            "lastMonthKey" to usage.monthKey,
        )
    }
}
