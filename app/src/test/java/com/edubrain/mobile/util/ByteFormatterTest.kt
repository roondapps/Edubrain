package com.edubrain.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ByteFormatterTest {
    @Test fun bytesToKilobytes() {
        assertEquals("1 KB", formatBytes(1024L))
        assertEquals("1.5 KB", formatBytes(1536L))
    }

    @Test fun bytesToMegabytes() = assertEquals("1 MB", formatBytes(1_048_576L))

    @Test fun bytesToGigabytes() = assertEquals("1 GB", formatBytes(1_073_741_824L))

    @Test fun zeroAndNegativeValues() {
        assertEquals("0 B", formatBytes(0L))
        assertEquals("-1 KB", formatBytes(-1024L))
        assertEquals("-5 B", formatBytes(-5L))
    }
}
