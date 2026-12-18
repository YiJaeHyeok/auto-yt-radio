package com.autoytradio.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickPresetTest {

    @Test
    fun `strips youtube prefix and command suffix when deriving compact driving label`() {
        val preset = QuickPreset.fromInput("유투브에서 안될과학 심해소설 관련 영상 틀어줘")
        assertNotNull(preset)
        assertEquals("안될과학 심해소설", preset!!.label)
        assertEquals("유투브에서 안될과학 심해소설 관련 영상 틀어줘", preset.query)
        assertTrue(preset.id.startsWith("preset_"))
    }

    @Test
    fun `respects explicit custom label when provided`() {
        val preset = QuickPreset.fromInput(
            rawQuery = "운전할 때 듣기 좋은 잔잔한 재즈 플레이리스트",
            customLabel = "드라이브 재즈"
        )
        assertNotNull(preset)
        assertEquals("드라이브 재즈", preset!!.label)
    }

    @Test
    fun `returns null for blank input`() {
        assertNull(QuickPreset.fromInput("   "))
    }

    @Test
    fun `truncates overly long derived label to 18 chars for 2-column driving buttons`() {
        val preset = QuickPreset.fromInput("아주 긴 이름의 과학 역사 다큐멘터리 라디오 플레이리스트")
        assertNotNull(preset)
        assertTrue(preset!!.label.length <= 18)
    }
}
