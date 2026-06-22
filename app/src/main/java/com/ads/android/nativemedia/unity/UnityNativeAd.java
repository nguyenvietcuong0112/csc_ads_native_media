package com.ads.android.nativemedia.unity;

import android.app.Activity;
import android.util.Log;
import java.util.HashMap;
import java.util.Map;

/**
 * Optimized UnityNativeAd by CodeOptimizer.
 * Chế độ: Đa thực thể (Multi-instance) dựa trên AdUnitId.
 */
public class UnityNativeAd {

    private static UnityNativeAd instance;
    private final Activity activity;
    private NativeAdListener listener;

    // Lưu trữ các Manager theo từng AdUnitId để tránh xung đột
    private final Map<String, NativeFullScreenManager> fullScreenMap = new HashMap<>();

    public UnityNativeAd(Activity activity) {
        this.activity = activity;
        instance = this;
    }

    public static UnityNativeAd getInstance(Activity activity) {
        if (instance == null) {
            instance = new UnityNativeAd(activity);
        }
        return instance;
    }

    public void setListener(NativeAdListener listener) {
        this.listener = listener;

        // Đồng bộ listener cho tất cả các manager đang sống
        for (NativeFullScreenManager m : fullScreenMap.values()) m.setListener(listener);

        Log.d("UnityNativeAd", "Listener assigned to all active managers.");
    }

    public void preloadNativeFull(final String adUnitId, final int mode, final boolean isPortrait, final String placement) {
        NativeFullScreenManager manager = fullScreenMap.get(adUnitId);
        if (manager == null) {
            manager = new NativeFullScreenManager(activity);
            if (listener != null) manager.setListener(listener);
            fullScreenMap.put(adUnitId, manager);
        }
        manager.preloadAd(adUnitId, mode, isPortrait, placement);
    }

    // --- Native Full Screen (Show / Hide) ---
    public void showNativeFull(final String adUnitId, final int mode, final boolean isPortrait, final String placement) {
        NativeFullScreenManager manager = fullScreenMap.get(adUnitId);
        if (manager == null) {
            manager = new NativeFullScreenManager(activity);
            if (listener != null) manager.setListener(listener);
            fullScreenMap.put(adUnitId, manager);
        }
        manager.loadAd(adUnitId, mode, isPortrait, placement);
    }

    public void hideAdNativeFull(String adUnitId) {
        if (fullScreenMap.containsKey(adUnitId)) {
            fullScreenMap.get(adUnitId).hideAd();
        }
    }

    // --- Lifecycle Management ---
    public void onDestroy() {
        // Hủy từng instance để giải phóng bộ nhớ và View trong Android
        for (NativeFullScreenManager m : fullScreenMap.values()) m.onDestroy();

        fullScreenMap.clear();

        instance = null;
        Log.d("UnityNativeAd", "Destroyed - All ad instances cleared.");
    }
}