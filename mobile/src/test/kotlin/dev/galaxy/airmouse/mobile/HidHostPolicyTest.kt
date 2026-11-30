package dev.galaxy.airmouse.mobile

import org.junit.Assert.*
import org.junit.Test

class HidHostPolicyTest {
    @Test fun permitsComputersAndRejectsPhoneWatchHeadphonesAndUnknownTargets() {
        for(code in listOf(0x0100,0x0104,0x0108,0x010c)) assertTrue("Computer $code",isSupportedHidHost(code))
        for(code in listOf(null,0,0x0118,0x020c,0x0404,0x0704,0x1f00)) assertFalse("Non-computer $code",isSupportedHidHost(code))
    }
}
