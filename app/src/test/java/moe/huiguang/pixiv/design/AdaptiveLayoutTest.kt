package moe.huiguang.pixiv.design

import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogPlacement
import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun `computeAdaptiveGridColumns scales across phone and tablet breakpoints`() {
        assertEquals(2, computeAdaptiveGridColumns(360.dp))
        assertEquals(2, computeAdaptiveGridColumns(412.dp))
        assertEquals(3, computeAdaptiveGridColumns(800.dp))
        assertEquals(3, computeAdaptiveGridColumns(920.dp))
        assertEquals(5, computeAdaptiveGridColumns(1280.dp))
        assertEquals(5, computeAdaptiveGridColumns(1600.dp))
    }

    @Test
    fun `computeAdaptiveDialogPlacement centers on landscape phones and tablets`() {
        assertEquals(CouiDialogPlacement.Bottom, computeAdaptiveDialogPlacement(412.dp, 915.dp))
        assertEquals(CouiDialogPlacement.Bottom, computeAdaptiveDialogPlacement(428.dp, 932.dp))
        assertEquals(CouiDialogPlacement.Center, computeAdaptiveDialogPlacement(932.dp, 428.dp))
        assertEquals(CouiDialogPlacement.Center, computeAdaptiveDialogPlacement(580.dp, 360.dp))
        assertEquals(CouiDialogPlacement.Center, computeAdaptiveDialogPlacement(768.dp, 1024.dp))
        assertEquals(CouiDialogPlacement.Center, computeAdaptiveDialogPlacement(1280.dp, 800.dp))
    }
}
