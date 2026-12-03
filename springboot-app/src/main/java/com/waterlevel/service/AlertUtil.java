package com.waterlevel.service;

/**
 * Reservoir-specific alert thresholds have not been verified for the uploaded station.
 * Never label a level as flood/scarcity risk using generic demo thresholds.
 */
public final class AlertUtil {
    private AlertUtil() {}
    public static String alertFor(double level) {
        return "THRESHOLD NOT CONFIGURED";
    }
}
