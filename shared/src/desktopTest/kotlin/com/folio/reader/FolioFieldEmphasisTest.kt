package com.folio.reader

import androidx.compose.ui.graphics.Color
import com.folio.reader.ui.theme.folioFieldPaletteAtEmphasis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FolioFieldEmphasisTest {
    @Test
    fun fullEmphasisPreservesTheAuthoredPalette() {
        val colors = listOf(Color.Red, Color.Blue)
        assertTrue(colors === folioFieldPaletteAtEmphasis(colors, Color.Black, 1f))
        assertEquals(colors, folioFieldPaletteAtEmphasis(colors, Color.Black, 2f))
    }

    @Test
    fun quietestEmphasisKeepsTheGroundAndPaletteShape() {
        val colors = listOf(Color.Red, Color.Blue)
        assertEquals(listOf(Color.Black, Color.Black), folioFieldPaletteAtEmphasis(colors, Color.Black, 0f))
        assertEquals(listOf(Color.Black, Color.Black), folioFieldPaletteAtEmphasis(colors, Color.Black, -1f))
    }
}
