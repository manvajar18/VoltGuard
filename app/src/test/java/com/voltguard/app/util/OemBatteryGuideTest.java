package com.voltguard.app.util;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OemBatteryGuideTest {
    @Test
    public void matchesMajorOemsCaseInsensitively() {
        assertTrue(OemBatteryGuide.forManufacturer("vivo").vendorTitle.contains("Vivo"));
        assertTrue(OemBatteryGuide.forManufacturer("iQOO").vendorTitle.contains("iQOO"));
        assertTrue(OemBatteryGuide.forManufacturer("Xiaomi").vendorTitle.contains("Xiaomi"));
        assertTrue(OemBatteryGuide.forManufacturer("realme").vendorTitle.contains("Realme"));
        assertTrue(OemBatteryGuide.forManufacturer("samsung").vendorTitle.contains("Samsung"));
        assertTrue(OemBatteryGuide.forManufacturer(null).steps.contains("Unrestricted"));
    }
}
