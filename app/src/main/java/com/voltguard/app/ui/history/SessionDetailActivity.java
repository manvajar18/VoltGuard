package com.voltguard.app.ui.history;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.voltguard.app.R;
import com.voltguard.app.VoltGuardApp;
import com.voltguard.app.data.BatteryRepository;
import com.voltguard.app.data.db.ChargeSessionEntity;
import com.voltguard.app.data.db.TelemetrySampleEntity;
import com.voltguard.app.databinding.ActivitySessionDetailBinding;
import com.voltguard.app.ui.scope.OscilloscopeView;
import com.voltguard.app.ui.scope.TelemetryRingBuffer;
import com.voltguard.app.util.CsvFormatter;
import com.voltguard.app.util.FormatUtils;
import com.voltguard.app.util.ShareExportHelper;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Static zoomable replay screen loading one persisted charge session from Room SQLite
 * into the existing zero-alloc {@link OscilloscopeView}.
 */
public final class SessionDetailActivity extends AppCompatActivity {
    public static final String EXTRA_SESSION_ID = "extra_session_id";

    private ActivitySessionDetailBinding binding;
    private final TelemetryRingBuffer replayBuffer = new TelemetryRingBuffer();
    private final ExecutorService loader = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vg-detail-loader");
        t.setDaemon(true);
        return t;
    });
    private final SimpleDateFormat dateFmt =
            new SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.US);
    private ChargeSessionEntity loadedSession;
    private List<TelemetrySampleEntity> loadedSamples;

    public static Intent createIntent(Context context, long sessionId) {
        Intent intent = new Intent(context, SessionDetailActivity.class);
        intent.putExtra(EXTRA_SESSION_ID, sessionId);
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        binding = ActivitySessionDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        applySystemBarInsets();

        binding.btnDetailBack.setOnClickListener(v -> finish());
        binding.btnExportCsv.setOnClickListener(v -> exportCsv());
        binding.btnExportPng.setOnClickListener(v -> exportPng());
        binding.detailScope.setLiveMode(false);
        binding.detailScope.setWindowSeconds(0f);
        binding.detailScope.attachBuffer(replayBuffer);
        wireChannelToggles();

        long sessionId = getIntent().getLongExtra(EXTRA_SESSION_ID, -1L);
        if (sessionId <= 0L) {
            finish();
            return;
        }
        loadSession(sessionId);
    }

    @Override
    protected void onDestroy() {
        loader.shutdownNow();
        super.onDestroy();
    }

    private void applySystemBarInsets() {
        final int baseL = binding.detailScroll.getPaddingLeft();
        final int baseT = binding.detailScroll.getPaddingTop();
        final int baseR = binding.detailScroll.getPaddingRight();
        final int baseB = binding.detailScroll.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(binding.detailScroll, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(baseL + bars.left, baseT + bars.top, baseR + bars.right, baseB + bars.bottom);
            return insets;
        });
    }

    private void wireChannelToggles() {
        binding.dChipPower.setOnClickListener(v -> toggleChannel(OscilloscopeView.CHANNEL_POWER));
        binding.dChipCurrent.setOnClickListener(v -> toggleChannel(OscilloscopeView.CHANNEL_CURRENT));
        binding.dChipVoltage.setOnClickListener(v -> toggleChannel(OscilloscopeView.CHANNEL_VOLTAGE));
        binding.dChipSlope.setOnClickListener(v -> toggleChannel(OscilloscopeView.CHANNEL_SLOPE));
        syncChannelVisuals();
    }

    private void toggleChannel(int flag) {
        int next = binding.detailScope.getActiveChannels() ^ flag;
        if (next == 0) {
            return;
        }
        binding.detailScope.setActiveChannels(next);
        syncChannelVisuals();
    }

    private void syncChannelVisuals() {
        int mask = binding.detailScope.getActiveChannels();
        styleChip(binding.dChipPower, (mask & OscilloscopeView.CHANNEL_POWER) != 0);
        styleChip(binding.dChipCurrent, (mask & OscilloscopeView.CHANNEL_CURRENT) != 0);
        styleChip(binding.dChipVoltage, (mask & OscilloscopeView.CHANNEL_VOLTAGE) != 0);
        styleChip(binding.dChipSlope, (mask & OscilloscopeView.CHANNEL_SLOPE) != 0);
    }

    private void styleChip(View chip, boolean active) {
        chip.setBackgroundResource(active ? R.drawable.bg_chip_active : R.drawable.bg_chip_idle);
        if (chip instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) chip;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child instanceof TextView) {
                    ((TextView) child).setTextColor(ContextCompat.getColor(
                            this, active ? R.color.vg_text_primary : R.color.vg_text_secondary));
                } else if (child instanceof ImageView) {
                    child.setAlpha(active ? 1.0f : 0.4f);
                }
            }
        }
    }

    private void loadSession(long sessionId) {
        BatteryRepository repo = VoltGuardApp.getRepository(this);
        loader.execute(() -> {
            ChargeSessionEntity session = repo.getSessionByIdSync(sessionId);
            List<TelemetrySampleEntity> samples = repo.getSamplesForSessionSync(sessionId);
            if (session == null) {
                runOnUiThread(this::finish);
                return;
            }

            replayBuffer.clear();
            long originNanos = 1_000_000_000L; // Strictly positive monotonic base
            for (TelemetrySampleEntity row : samples) {
                replayBuffer.append(
                        originNanos + row.elapsedMs * 1_000_000L,
                        row.currentMa,
                        row.voltageMv,
                        row.powerW,
                        row.tempSlopeCPerMin,
                        row.tempTenthsC / 10.0f,
                        row.socPct);
            }

            runOnUiThread(() -> {
                loadedSession = session;
                loadedSamples = samples;
                renderSummary(session, samples.size());
            });
        });
    }

    private void exportCsv() {
        final ChargeSessionEntity s = loadedSession;
        final List<TelemetrySampleEntity> rawRows = loadedSamples;
        if (s == null || rawRows == null) {
            return;
        }
        loader.execute(() -> {
            List<CsvFormatter.SampleRow> rows = new ArrayList<>(rawRows.size());
            for (TelemetrySampleEntity r : rawRows) {
                rows.add(new CsvFormatter.SampleRow(
                        r.elapsedMs,
                        r.socPct,
                        r.currentMa,
                        r.voltageMv,
                        r.powerW,
                        r.tempTenthsC,
                        r.tempSlopeCPerMin,
                        r.status,
                        r.pluggedType));
            }
            String csv = CsvFormatter.buildSessionCsv(
                    s.id, s.startSoc, s.endSoc, s.integratedMah, s.estimatedFullMah,
                    s.peakWatts, s.avgWatts, s.maxTempC, s.isDualCell, rows);
            String fileName = String.format(Locale.US, "voltsecurity_session_%d.csv", s.id);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                try {
                    ShareExportHelper.shareCsv(this, fileName, csv);
                } catch (IOException e) {
                    Toast.makeText(this, R.string.detail_export_failed, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void exportPng() {
        final ChargeSessionEntity s = loadedSession;
        if (s == null) {
            return;
        }
        String fileName = String.format(Locale.US, "voltsecurity_session_%d.png", s.id);
        try {
            ShareExportHelper.shareViewPng(this, fileName, binding.detailScope);
        } catch (IOException e) {
            Toast.makeText(this, R.string.detail_export_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void renderSummary(ChargeSessionEntity s, int sampleCount) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        binding.tvDetailTitle.setText(String.format(Locale.US, "Session #%d", s.id));
        binding.tvDetailSubtitle.setText(dateFmt.format(new Date(s.startTimeMs))
                + (s.isDualCell ? " · 2S pack" : ""));

        binding.detailScope.setWindowSeconds(0f);
        binding.detailScope.invalidate();

        binding.tvDetailSpan.setText(String.format(
                Locale.US, "%d%% → %d%% (%+d%%)", s.startSoc, s.endSoc, s.endSoc - s.startSoc));
        binding.tvDetailDuration.setText(
                FormatUtils.formatDurationMinutes(Math.max(0L, s.endTimeMs - s.startTimeMs)));
        binding.tvDetailIntegrated.setText(FormatUtils.formatMah(s.integratedMah));
        binding.tvDetailEstFull.setText(s.estimatedFullMah > 100f
                ? FormatUtils.formatMah(s.estimatedFullMah)
                : "—");
        binding.tvDetailCounter.setText(FormatUtils.formatCounterDiscrepancy(
                s.startChargeCounterUah, s.endChargeCounterUah, s.integratedMah));
        binding.tvDetailPower.setText(String.format(
                Locale.US, "%.1f W / %.1f W", s.peakWatts, s.avgWatts));
        binding.tvDetailThermal.setText(String.format(
                Locale.US, "%.1f °C / %+.2f °C/m", s.maxTempC, s.maxTempSlopeCPerMin));
        binding.tvDetailConfidence.setText(
                FormatUtils.formatConfidenceLabel(s.confidenceScore)
                        + (s.eligibleForHealth ? " (health eligible)" : " (excluded)"));
        binding.tvDetailSamplesGaps.setText(String.format(
                Locale.US, "%d / %d", sampleCount, s.gapCount));
    }
}
