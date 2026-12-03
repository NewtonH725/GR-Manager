package com.grmanager

import com.grmanager.transport.CameraPhoto
import com.grmanager.transport.GrStorageTarget
import com.grmanager.ui.screens.DayGrouper
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class DayGroupingTest {

    @Test
    fun groupsPhotosByCaptureDay() {
        val cal1 = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 1, 10, 0, 0) }
        val cal2 = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 2, 15, 0, 0) }

        val photos = listOf(
            CameraPhoto("1", GrStorageTarget.SD_CARD, "100", "A.JPG", "A", true, false, captureDateMillis = cal2.timeInMillis),
            CameraPhoto("2", GrStorageTarget.SD_CARD, "100", "B.JPG", "B", true, false, captureDateMillis = cal2.timeInMillis),
            CameraPhoto("3", GrStorageTarget.SD_CARD, "100", "C.JPG", "C", true, false, captureDateMillis = cal1.timeInMillis)
        )

        val groups = DayGrouper.groupByDay(photos)
        assertEquals(2, groups.size)
        assertEquals(2, groups[0].photos.size)
        assertEquals(1, groups[1].photos.size)
    }
}
