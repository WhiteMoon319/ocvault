package com.whitemoon319.ocvault.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoDecoderTest {
    @Test fun smallImagesKeepOriginalResolution() {
        assertEquals(1, photoSample(300, 200, 720))
    }

    @Test fun samplingBoundsLandscapeAndPortrait() {
        assertEquals(8, photoSample(8000, 6000, 720))
        assertEquals(8, photoSample(6000, 8000, 720))
    }
}
