package app.lisette.camera

/**
 * Rough light on the page in lux, worked out from the exposure the camera chose for it.
 * [sensitivity] is in ISO and includes any boost applied after the sensor.
 */
fun estimateLux(exposureNs: Long, sensitivity: Float, aperture: Float): Float? {
    if (exposureNs <= 0 || sensitivity <= 0 || aperture <= 0) return null
    return INCIDENT_LIGHT_CONSTANT * aperture * aperture / (exposureNs / 1e9f * sensitivity)
}

/** Whether a page this dark needs the lamp. Unknown light does not. */
fun needsLamp(lux: Float?): Boolean = lux != null && lux < DARK_LUX

private const val INCIDENT_LIGHT_CONSTANT = 250f

// A living room in the evening has 50 to 150 lux; below this, photos get noisy.
private const val DARK_LUX = 40f
