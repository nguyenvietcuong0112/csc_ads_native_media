package com.ads.android.nativemedia.unity;

import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdView;

public class CloseButtonManager {

    public interface CloseButtonCallback {
        void onAdClosed(String message);
        void onAdClicked(String message);
        void onHideAdRequested(); // Thêm method mới để yêu cầu ẩn ad
    }

    public static void setupCloseButtonNativeFull(NativeAdView adViewLayout, NativeAd nativeAd, CloseButtonCallback callback) {
        setupCloseButtonNativeFull(adViewLayout, nativeAd, callback, 1);
    }

    public static void setupCloseButtonNativeFull(NativeAdView adViewLayout, NativeAd nativeAd, CloseButtonCallback callback, int mode) {
        ImageView closeBtn = adViewLayout.findViewById(R.id.close);
        TextView skipText = adViewLayout.findViewById(R.id.skip_text);

        if (skipText != null) skipText.setVisibility(View.GONE);

        if (closeBtn == null) return;

        closeBtn.setVisibility(View.VISIBLE);
        closeBtn.setOnClickListener(v -> {
            callback.onAdClosed("Closed by user immediately (NativeFull)");
            callback.onHideAdRequested();
        });
    }
}