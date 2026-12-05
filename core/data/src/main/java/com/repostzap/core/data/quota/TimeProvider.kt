package com.repostzap.core.data.quota

import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

interface TimeProvider {
    fun nowEpochMillis(): Long
    fun currentLocalEpochDay(): Long
    fun millisUntilLocalMidnight(): Long
}

@Singleton
class SystemTimeProvider @Inject constructor() : TimeProvider {
    override fun nowEpochMillis(): Long = System.currentTimeMillis()

    override fun currentLocalEpochDay(): Long {
        val now = System.currentTimeMillis()
        val offset = TimeZone.getDefault().getOffset(now)
        return Math.floorDiv(now + offset, MILLIS_PER_DAY)
    }

    override fun millisUntilLocalMidnight(): Long {
        val now = Calendar.getInstance()
        val midnight = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return (midnight.timeInMillis - now.timeInMillis).coerceAtLeast(0L)
    }

    private companion object {
        const val MILLIS_PER_DAY = 86_400_000L
    }
}
