package com.voltguard.app.util;

import java.util.Locale;

/**
 * Pure-Java OEM background-restriction tips helping real users keep ChargingMonitorService
 * alive overnight on aggressive Android vendor skins.
 */
public final class OemBatteryGuide {
    public static final class Tip {
        public final String vendorTitle;
        public final String steps;

        public Tip(String vendorTitle, String steps) {
            this.vendorTitle = vendorTitle;
            this.steps = steps;
        }
    }

    private OemBatteryGuide() {
    }

    public static Tip forManufacturer(String manufacturer) {
        String key = manufacturer == null ? "" : manufacturer.trim().toLowerCase(Locale.US);
        if (key.contains("vivo") || key.contains("iqoo")) {
            return new Tip(
                    "Vivo / iQOO (Funtouch / OriginOS)",
                    "Open App info → Battery → select Unrestricted, and enable High background power consumption if listed.");
        }
        if (key.contains("xiaomi") || key.contains("redmi") || key.contains("poco")) {
            return new Tip(
                    "Xiaomi / Redmi / Poco (MIUI / HyperOS)",
                    "Open App info → Battery saver → No restrictions, and enable Autostart for uninterrupted overnight logs.");
        }
        if (key.contains("oneplus") || key.contains("oppo") || key.contains("realme")) {
            return new Tip(
                    "OnePlus / Oppo / Realme (ColorOS / OxygenOS)",
                    "Open App info → Battery usage → enable Allow background activity and disable Pause app activity if unused.");
        }
        if (key.contains("samsung")) {
            return new Tip(
                    "Samsung (One UI)",
                    "Open App info → Battery → Unrestricted, and remove VoltSecurity from Deep sleeping apps.");
        }
        return new Tip(
                "Android background access",
                "Open App info → Battery → choose Unrestricted so the OS keeps VoltSecurity logging while the screen stays locked.");
    }
}
