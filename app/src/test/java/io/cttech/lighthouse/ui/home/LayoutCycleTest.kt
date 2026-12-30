package io.cttech.lighthouse.ui.home

import io.cttech.lighthouse.model.HomeLayout
import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutCycleTest {
    @Test fun yCyclesThroughEveryLayout() {
        assertEquals(HomeLayout.Grid, nextLayout(HomeLayout.Carousel))
        assertEquals(HomeLayout.ListDetails, nextLayout(HomeLayout.Grid))
        assertEquals(HomeLayout.Showcase, nextLayout(HomeLayout.ListDetails))
        assertEquals(HomeLayout.Carousel, nextLayout(HomeLayout.Showcase))
    }
}
