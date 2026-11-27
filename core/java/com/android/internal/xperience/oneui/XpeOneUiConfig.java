/*
 * Copyright (C) 2026 The XPerience Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.internal.xperience.oneui;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe, per-process cached configuration for XPerience One UI 9 design features.
 * Automatically listens to {@link Settings.System} changes on-the-fly with zero IPC overhead
 * on hot paths like {@code onDraw} or {@code onTouchEvent}.
 *
 * @hide
 */
public final class XpeOneUiConfig {

    public interface OnConfigChangedListener {
        void onOneUiConfigChanged();
    }

    private static volatile boolean sInitialized = false;
    private static final Object sInitLock = new Object();

    private static volatile boolean sMasterEnabled = true;
    private static volatile boolean sPopupsEnabled = true;
    private static volatile boolean sSeekBarEnabled = true;
    private static volatile boolean sSwitchesEnabled = true;
    private static volatile boolean sRecoilEnabled = true;

    private static final CopyOnWriteArrayList<WeakReference<OnConfigChangedListener>> sListeners =
            new CopyOnWriteArrayList<>();

    private XpeOneUiConfig() {
    }

    /**
     * Ensures the settings cache and ContentObserver are initialized for the current process.
     * Safe to call repeatedly from any thread or UI context.
     */
    public static void ensureInitialized(Context context) {
        if (sInitialized || context == null) {
            return;
        }
        synchronized (sInitLock) {
            if (sInitialized) {
                return;
            }
            Context appCtx = context.getApplicationContext();
            Context targetCtx = appCtx != null ? appCtx : context;
            final ContentResolver resolver;
            try {
                resolver = targetCtx.getContentResolver();
            } catch (Throwable t) {
                return;
            }
            if (resolver == null) {
                return;
            }

            refreshValues(resolver);

            try {
                Handler handler = new Handler(Looper.getMainLooper());
                ContentObserver observer = new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        refreshValues(resolver);
                        notifyListeners();
                    }
                };
                registerUri(resolver, Settings.System.XPE_ONEUI_DESIGN_MASTER, observer);
                registerUri(resolver, Settings.System.XPE_ONEUI_DESIGN_POPUPS, observer);
                registerUri(resolver, Settings.System.XPE_ONEUI_DESIGN_SEEKBAR, observer);
                registerUri(resolver, Settings.System.XPE_ONEUI_DESIGN_SWITCHES, observer);
                registerUri(resolver, Settings.System.XPE_ONEUI_DESIGN_RECOIL, observer);
                sInitialized = true;
            } catch (Throwable ignored) {
                // Isolated/sandboxed processes may not be allowed to register observers;
                // keep the initial values read above and avoid crashing.
                sInitialized = true;
            }
        }
    }

    private static void registerUri(ContentResolver resolver, String key, ContentObserver observer) {
        Uri uri = Settings.System.getUriFor(key);
        if (uri != null) {
            resolver.registerContentObserver(uri, false, observer);
        }
    }

    private static void refreshValues(ContentResolver resolver) {
        try {
            sMasterEnabled = Settings.System.getInt(
                    resolver, Settings.System.XPE_ONEUI_DESIGN_MASTER, 1) == 1;
            sPopupsEnabled = Settings.System.getInt(
                    resolver, Settings.System.XPE_ONEUI_DESIGN_POPUPS, 1) == 1;
            sSeekBarEnabled = Settings.System.getInt(
                    resolver, Settings.System.XPE_ONEUI_DESIGN_SEEKBAR, 1) == 1;
            sSwitchesEnabled = Settings.System.getInt(
                    resolver, Settings.System.XPE_ONEUI_DESIGN_SWITCHES, 1) == 1;
            sRecoilEnabled = Settings.System.getInt(
                    resolver, Settings.System.XPE_ONEUI_DESIGN_RECOIL, 1) == 1;
        } catch (Throwable ignored) {
        }
    }

    /** Force-refresh cached values (useful immediately after a toggle change in Settings). */
    public static void forceRefresh(Context context) {
        if (context == null) return;
        try {
            ContentResolver resolver = context.getContentResolver();
            if (resolver != null) {
                refreshValues(resolver);
                notifyListeners();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void addListener(OnConfigChangedListener listener) {
        if (listener == null) return;
        for (WeakReference<OnConfigChangedListener> ref : sListeners) {
            if (ref.get() == listener) {
                return;
            }
        }
        sListeners.add(new WeakReference<>(listener));
    }

    public static void removeListener(OnConfigChangedListener listener) {
        if (listener == null) return;
        Iterator<WeakReference<OnConfigChangedListener>> it = sListeners.iterator();
        while (it.hasNext()) {
            WeakReference<OnConfigChangedListener> ref = it.next();
            OnConfigChangedListener target = ref.get();
            if (target == null || target == listener) {
                sListeners.remove(ref);
            }
        }
    }

    private static void notifyListeners() {
        for (WeakReference<OnConfigChangedListener> ref : sListeners) {
            OnConfigChangedListener listener = ref.get();
            if (listener != null) {
                listener.onOneUiConfigChanged();
            } else {
                sListeners.remove(ref);
            }
        }
    }

    public static boolean isMasterEnabled(Context context) {
        ensureInitialized(context);
        return sMasterEnabled;
    }

    public static boolean isPopupsEnabled(Context context) {
        ensureInitialized(context);
        return sMasterEnabled && sPopupsEnabled;
    }

    public static boolean isSeekBarEnabled(Context context) {
        ensureInitialized(context);
        return sMasterEnabled && sSeekBarEnabled;
    }

    public static boolean isSwitchesEnabled(Context context) {
        ensureInitialized(context);
        return sMasterEnabled && sSwitchesEnabled;
    }

    public static boolean isRecoilEnabled(Context context) {
        ensureInitialized(context);
        return sMasterEnabled && sRecoilEnabled;
    }

    public static boolean isMasterEnabled() {
        return sMasterEnabled;
    }

    public static boolean isPopupsEnabled() {
        return sMasterEnabled && sPopupsEnabled;
    }

    public static boolean isSeekBarEnabled() {
        return sMasterEnabled && sSeekBarEnabled;
    }

    public static boolean isSwitchesEnabled() {
        return sMasterEnabled && sSwitchesEnabled;
    }

    public static boolean isRecoilEnabled() {
        return sMasterEnabled && sRecoilEnabled;
    }
}
