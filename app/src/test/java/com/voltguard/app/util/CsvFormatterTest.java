package com.voltguard.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class CsvFormatterTest {
    @Test
    public void buildSessionCsv_formatsMetadataHeaderAndRows() {
        CsvFormatter.SampleRow r1 = new CsvFormatter.SampleRow(
                0L, 40, 2500.5f, 4120, 10.302f, 315, 0.25f, 2, 1);
        CsvFormatter.SampleRow r2 = new CsvFormatter.SampleRow(
                1500L, 41, 2400.0f, 4135, 9.924f, 320, 0.40f, 2, 1);

        String csv = CsvFormatter.buildSessionCsv(
                7L, 40, 80, 1980.2f, 4950.5f, 18.4f, 14.2f, 37.5f, false,
                Arrays.asList(r1, r2));

        assertTrue(csv.startsWith("# VoltSecurity session=7 start_soc=40 end_soc=80"));
        assertTrue(csv.contains("elapsed_s,soc_pct,current_ma,voltage_mv,power_w,temp_c,slope_c_per_min,status,plugged_type\n"));
        assertTrue(csv.contains("0.0,40,2500.5,4120,10.302,31.5,0.250,2,1\n"));
        assertTrue(csv.contains("1.5,41,2400.0,4135,9.924,32.0,0.400,2,1\n"));
    }

    @Test
    public void buildSessionCsv_handlesEmptyRowsAndVerdictLabels() {
        String csv = CsvFormatter.buildSessionCsv(
                1L, 50, 50, 0f, 0f, 0f, 0f, 30f, true, Collections.emptyList());
        String[] lines = csv.trim().split("\n");
        assertEquals(2, lines.length);
        assertEquals("Slow cable", CsvFormatter.verdictToLabel("SLOW_OR_DEGRADED_CABLE"));
        assertEquals("Heat risk", CsvFormatter.verdictToLabel("HEAT_RISK"));
        assertEquals("Unknown", CsvFormatter.verdictToLabel(null));
    }
}
