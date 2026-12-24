package com.voltguard.app.hardware;

import android.annotation.SuppressLint;
import android.content.Context;
import com.voltguard.app.data.PrefsStore;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * 3-tier battery design capacity resolver:
 * 1) User-confirmed mAh (always wins),
 * 2) Guarded reflection lookup of PowerProfile.getBatteryCapacity() (best-effort),
 * 3) Unset prompt so the user can enter the exact factory spec in 1 tap.
 */
public final class DesignCapacityResolver {
    public enum Source {
        USER_CONFIRMED,
        SYSTEM_PROFILE_ESTIMATE,
        UNSET
    }

    public static final class Result {
        public final float capacityMah;
        public final Source source;

        public Result(float capacityMah, Source source) {
            this.capacityMah = capacityMah;
            this.source = source;
        }

        public boolean isKnown() {
            return capacityMah > 0f && source != Source.UNSET;
        }

        public String getSourceLabel() {
            switch (source) {
                case USER_CONFIRMED:
                    return "Confirmed by you";
                case SYSTEM_PROFILE_ESTIMATE:
                    return "System profile (verify for 2S packs)";
                default:
                    return "Not set — tap Edit";
            }
        }
    }

    private static final float MIN_PLAUSIBLE_MAH = 1000.0f;
    private static final float MAX_PLAUSIBLE_MAH = 12000.0f;

    private final Context appContext;
    private final PrefsStore prefsStore;
    private float cachedProfileMah = Float.NaN;

    public DesignCapacityResolver(Context context, PrefsStore prefsStore) {
        this.appContext = context.getApplicationContext();
        this.prefsStore = prefsStore;
    }

    public Result resolve() {
        float userMah = prefsStore.getUserDesignCapacityMah();
        if (isPlausible(userMah)) {
            return new Result(userMah, Source.USER_CONFIRMED);
        }

        if (Float.isNaN(cachedProfileMah)) {
            cachedProfileMah = readPowerProfileCapacityMah(appContext);
        }
        if (isPlausible(cachedProfileMah)) {
            return new Result(cachedProfileMah, Source.SYSTEM_PROFILE_ESTIMATE);
        }

        return new Result(-1f, Source.UNSET);
    }

    public void saveUserCapacity(float capacityMah) {
        if (isPlausible(capacityMah)) {
            prefsStore.setUserDesignCapacityMah(capacityMah);
        }
    }

    public void clearUserCapacity() {
        prefsStore.setUserDesignCapacityMah(-1f);
    }

    public static boolean isPlausible(float mah) {
        return !Float.isNaN(mah) && !Float.isInfinite(mah)
                && mah >= MIN_PLAUSIBLE_MAH && mah <= MAX_PLAUSIBLE_MAH;
    }

    @SuppressLint("PrivateApi")
    private static float readPowerProfileCapacityMah(Context context) {
        try {
            Class<?> powerProfileClass = Class.forName("com.android.internal.os.PowerProfile");
            Constructor<?> ctor = powerProfileClass.getConstructor(Context.class);
            Object instance = ctor.newInstance(context);
            Method method = powerProfileClass.getMethod("getBatteryCapacity");
            Object result = method.invoke(instance);
            if (result instanceof Number) {
                return ((Number) result).floatValue();
            }
        } catch (Throwable ignored) {
            // Optional best-effort fallback; UI gracefully asks user to enter factory mAh.
        }
        return -1f;
    }
}
