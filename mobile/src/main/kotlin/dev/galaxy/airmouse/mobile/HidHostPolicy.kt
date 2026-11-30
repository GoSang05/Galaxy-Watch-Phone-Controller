package dev.galaxy.airmouse.mobile

/** Bluetooth Class of Device major Computer, excluding wearable computers.
 * Prevents the watch acting as its own mouse output through the relay phone.
 */
internal fun isSupportedHidHost(deviceClass: Int?): Boolean = deviceClass!=null &&
    deviceClass and 0x1f00==0x0100 && deviceClass and 0x1ffc!=0x0118
