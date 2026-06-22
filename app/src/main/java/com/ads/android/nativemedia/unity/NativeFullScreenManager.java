package com.ads.android.nativemedia.unity;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.google.android.gms.ads.AdLoader;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdView;

public class NativeFullScreenManager extends BaseAdManager {

    private int mode;
    private View loadingView;
    private Handler timeoutHandler;
    private Runnable timeoutRunnable;

    private boolean isAdLoaded = false;
    private boolean isLoadingTimeout = false;

    // Flag quan trọng: Đang có request mạng hay không
    private boolean isRequesting = false;

    // Flag mới: Đánh dấu việc người dùng muốn SHOW ngay khi request (preload) hiện tại kết thúc
    private boolean isWaitingToShow = false;

    private static final int LOADING_TIMEOUT_MS = 15000;

    public NativeFullScreenManager(Activity activity) {
        super(activity);
        timeoutHandler = new Handler(Looper.getMainLooper());
    }

    @Override
    public void setAdPosition(AdPosition position) {
        activity.runOnUiThread(() -> {
            if (adView != null) {
                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                );
                adView.setLayoutParams(params);
            }
        });
    }

    /**
     * Preload: Chỉ tải ngầm.
     * Xử lý xung đột: Nếu đang tải rồi -> Bỏ qua lệnh này.
     */
    public void preloadAd(String adUnitId, int mode, boolean isPortrait,String placement) {
        this.mode = mode;
        this.isPortrait = isPortrait;
        this.pendingPlacement = placement;
        activity.runOnUiThread(() -> {
            // 1. Nếu đã có ad sẵn -> Không làm gì
            if (nativeAd != null) {
                Log.d("CodeOptimizer", "Preload ignored: Ad already available in cache.");
                return;
            }

            // 2. Nếu đang request dở -> Không spam thêm request
            if (isRequesting) {
                Log.d("CodeOptimizer", "Preload ignored: Another request is in progress.");
                return;
            }

            startRequest(adUnitId, false); // False = đây là preload, không phải show ngay
        });
    }

    /**
     * LoadAd (Show): Tải và hiện.
     * Xử lý xung đột: Nếu đang preload dở -> "Móc nối" vào request đó để hiện loading và đợi kết quả.
     */
    public void loadAd(String adUnitId, int mode, boolean isPortrait,String placement) {
        this.mode = mode;
        this.isPortrait = isPortrait;
        this.pendingPlacement = placement;
        activity.runOnUiThread(() -> {
            // 1. Kiểm tra Cache: Có hàng -> Show luôn
            if (nativeAd != null) {
                Log.d("CodeOptimizer", "Show Immediately: Using cached ad.");
                showAdFull(adUnitId);
                return;
            }

            // 2. Nếu đang Request (Preload chưa xong): "Smart Attach"
            if (isRequesting) {
                Log.d("CodeOptimizer", "Request in progress. Attaching to existing request...");

                // Đánh dấu là người dùng đang chờ xem
                isWaitingToShow = true;
                isLoadingTimeout = false;

                // Hiện loading ngay lập tức để user biết hệ thống đang xử lý
                showLoadingScreen();

                // Bắt đầu đếm ngược timeout (tính từ lúc user bấm nút, không phải lúc bắt đầu request)
                setupTimeoutHandler(adUnitId);
                return;
            }

            // 3. Nếu chưa có gì -> Bắt đầu request mới hoàn toàn
            isLoadingTimeout = false;
            isWaitingToShow = true; // Load xong thì show luôn
            showLoadingScreen();
            setupTimeoutHandler(adUnitId);

            startRequest(adUnitId, true);
        });
    }

    /**
     * Hàm nội bộ xử lý logic request chung cho cả Preload và Load
     */
    private void startRequest(String adUnitId, boolean isShowRequest) {
        isRequesting = true;
        Log.d("CodeOptimizer", "Starting Ad Request...");

        if (isShowRequest) {
            adLayoutParams = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            );
        }

        AdLoader adLoader = new AdLoader.Builder(activity, adUnitId)
                .forNativeAd(unifiedNativeAd -> {
                    // --- SUCCESS CALLBACK ---
                    isRequesting = false;

                    if (nativeAd != null) nativeAd.destroy();
                    nativeAd = unifiedNativeAd;
                    isAdLoaded = true;

                    nativeAd.setOnPaidEventListener(adValue -> {
                        long micros = adValue.getValueMicros();
                        String currency = adValue.getCurrencyCode();
                        notifyAdRevenuePaid("nativeFull", micros, currency,pendingPlacement,adUnitId);
                    });

                    // Logic định tuyến quan trọng:
                    cancelTimeout();

                    if (isLoadingTimeout) {
                        // A. Đã timeout (User đã thấy lỗi/tắt loading) -> Chỉ Cache, không Show
                        Log.d("CodeOptimizer", "Ad loaded but timed out. Caching.");
                        hideLoadingScreen(); // Dọn dẹp nếu cần
                    }
                    else if (isWaitingToShow) {
                        // B. User đang đợi (gọi từ loadAd hoặc preload bị attach) -> Show
                        Log.d("CodeOptimizer", "Ad loaded. Showing now.");
                        hideLoadingScreen();
                        showAdFull(adUnitId);
                    }
                    else {
                        // C. Chỉ là Preload thuần túy -> Notify xong việc
                        Log.d("CodeOptimizer", "Preload complete. Ready for next call.");
                    }
                    notifyAdLoaded("nativeFull",adUnitId,LOADING_TIMEOUT_MS);
                    // Reset trạng thái chờ
                    isWaitingToShow = false;
                })
                .withAdListener(new com.google.android.gms.ads.AdListener() {
                    @Override
                    public void onAdFailedToLoad(com.google.android.gms.ads.LoadAdError adError) {
                        // --- FAIL CALLBACK ---
                        isRequesting = false;
                        cancelTimeout();
                        notifyFail("nativeFull", adError.getMessage(),adUnitId);
                        // Chỉ notify fail UI nếu user đang chờ xem
                        if (isWaitingToShow && !isLoadingTimeout) {
                            hideLoadingScreen();

                        } else {
                            // Nếu là preload fail ngầm
                            Log.e("CodeOptimizer", "Preload failed: " + adError.getMessage());
                        }
                        isWaitingToShow = false;
                    }

                    @Override
                    public void onAdClicked() {
                        notifyClicked("nativeFull", "Ad clicked native full",adUnitId);
                    }

                    @Override
                    public void onAdOpened() {
                        notifyAdOpened("nativeFull");
                    }

                    @Override
                    public void onAdClosed() {
                        notifyShowSuccess("nativeFull",adUnitId,LOADING_TIMEOUT_MS);
                        hideAd();
                    }

                    @Override
                    public void onAdImpression() {
                        notifyAdImpression("nativeFull");
                    }
                })
                .build();
        adLoader.loadAd(new AdRequest.Builder().build());
    }

    private void showLoadingScreen() {
        try {
            if (loadingView == null) {
                loadingView = LayoutInflater.from(activity).inflate(R.layout.loading_screen, null);
                if (loadingView == null) loadingView = createSimpleLoadingView();
            }
            if (loadingView.getParent() != null) return;

            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            );
            activity.addContentView(loadingView, params);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private View createSimpleLoadingView() {
        FrameLayout container = new FrameLayout(activity);
        container.setBackgroundColor(0x80000000);
        ProgressBar progressBar = new ProgressBar(activity);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2);
        params.gravity = android.view.Gravity.CENTER;
        container.addView(progressBar, params);
        return container;
    }

    private void hideLoadingScreen() {
        if (loadingView != null && loadingView.getParent() != null) {
            try {
                ((android.view.ViewGroup) loadingView.getParent()).removeView(loadingView);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private void setupTimeoutHandler(String adUnitID) {
        cancelTimeout();
        timeoutRunnable = () -> {
            // Khi timeout xảy ra
            isLoadingTimeout = true;

            // Nếu user đang đợi xem -> Báo lỗi UI
            if (isWaitingToShow) {
                hideLoadingScreen();
                notifyFail("nativeFull", "Timeout after " + (LOADING_TIMEOUT_MS/1000) + "s",adUnitID);
            }
            // KHÔNG set isRequesting = false ở đây.
            // Request mạng vẫn tiếp tục chạy ngầm, nếu thành công sẽ rơi vào logic caching.
        };
        timeoutHandler.postDelayed(timeoutRunnable, LOADING_TIMEOUT_MS);
    }

    private void cancelTimeout() {
        if (timeoutHandler != null && timeoutRunnable != null) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
        }
    }

    protected void notifyAdRevenuePaid(String adType, long revenue, String currencyCode,String placement, String adUnitID) {
        if (listener != null) {
            listener.onAdRevenuePaid(adType, revenue, currencyCode,placement,adUnitID);
        }
    }

    private void showAdFull(String adUnitId) {
        if (adLayoutParams == null) {
            adLayoutParams = new FrameLayout.LayoutParams(-1, -1);
        }

        int layoutResource;
        if(isPortrait) {
            layoutResource = new java.util.Random().nextBoolean()
                    ? R.layout.native_full_screen2
                    : R.layout.native_full_screen;
        } else {
            layoutResource = new java.util.Random().nextBoolean()
                    ? R.layout.native_full_land_screen2
                    : R.layout.native_full_land_screen;
        }

        try {
            if (adView != null && adView.getParent() != null) {
                ((android.view.ViewGroup) adView.getParent()).removeView(adView);
            }
            adView = LayoutInflater.from(activity).inflate(layoutResource, null);
        } catch (Exception e){
            e.printStackTrace();
            notifyFail("nativeFull", "Inflate error: " + e.getMessage(),adUnitId);
            return;
        }

        NativeAdView adViewLayout = (NativeAdView) adView;
        AdViewHelper.setupFullScreenAdView(adViewLayout, nativeAd);

        CloseButtonManager.setupCloseButtonNativeFull(adViewLayout, nativeAd,
                new CloseButtonManager.CloseButtonCallback() {
                    @Override
                    public void onAdClosed(String message) {
                        notifyClosed("nativeFull", message);
                    }
                    @Override
                    public void onAdClicked(String message) {
                        notifyClicked("nativeFull", message,adUnitId);
                    }
                    @Override
                    public void onHideAdRequested() {
                        hideAd();
                    }
                }, this.mode);

        try {
            activity.addContentView(adView, adLayoutParams);
        } catch (Exception e) {
            e.printStackTrace();
        }

        adViewLayout.setOnClickListener(v -> {
            notifyClicked("nativeFull", "Ad view clicked",adUnitId);
            notifyAdOpened("nativeFull");
        });
    }

    @Override
    public void hideAd() {
        activity.runOnUiThread(() -> {
            cancelTimeout();
            hideLoadingScreen();

            // Reset các cờ trạng thái
            isWaitingToShow = false;

            if (adView != null && adView.getParent() != null) {
                try {
                    ((android.view.ViewGroup) adView.getParent()).removeView(adView);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            adView = null;

            if (nativeAd != null) {
                nativeAd.destroy();
                nativeAd = null;
            }
            isAdLoaded = false;
        });
    }

    @Override
    public void onDestroy() {
        cancelTimeout();
        hideLoadingScreen();
        if (nativeAd != null) {
            nativeAd.destroy();
            nativeAd = null;
        }
        super.onDestroy();
    }
}