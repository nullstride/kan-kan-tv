package com.kankan.iptv.ui;

import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import androidx.core.graphics.Insets;
import androidx.core.view.DisplayCutoutCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.kankan.iptv.R;

/** Video fills the physical display; only interactive surfaces avoid cutouts and the keyboard. */
final class PhoneWindow {
    private PhoneWindow() { }

    static void configure(Window window) {
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(attributes);
        }
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }

    private static Insets safeArea(WindowInsetsCompat insets) {
        // Hidden system bars still report gesture reservations on some phones. Using those
        // would recreate the empty status/navigation strips inside the controls themselves.
        Insets safe = insets.getInsets(WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
        DisplayCutoutCompat cutout = insets.getDisplayCutout();
        if (cutout != null) {
            safe = Insets.max(safe, Insets.of(
                    cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                    cutout.getSafeInsetRight(), cutout.getSafeInsetBottom()));
        }
        return safe;
    }

    static void player(View root) {
        WindowInsetsCompat[] current = new WindowInsetsCompat[1];
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            current[0] = insets;
            alignPlayer(view, insets);
            return insets;
        });
        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (current[0] != null) alignPlayer(view, current[0]);
        });
        ViewCompat.requestApplyInsets(root);
    }

    private static void alignPlayer(View root, WindowInsetsCompat insets) {
        Insets safe = safeArea(insets);
        View hud = root.findViewById(R.id.player_hud_overlay);
        View drawer = root.findViewById(R.id.channel_drawer_panel);
        ViewGroup.MarginLayoutParams hudParams = (ViewGroup.MarginLayoutParams) hud.getLayoutParams();
        if (hudParams.leftMargin != 0 || hudParams.rightMargin != 0
                || hudParams.topMargin != safe.top || hudParams.bottomMargin != safe.bottom) {
            hudParams.setMargins(0, safe.top, 0, safe.bottom);
            hud.setLayoutParams(hudParams);
        }
        // A side camera usually sits between the top buttons and the bottom bar. Reserve
        // space only for the row it overlaps, and reserve it equally on both sides.
        int topEdge = rowEdge(root, insets, safe.top + AdaptiveViews.dp(root.getContext(), 14),
                safe.top + AdaptiveViews.dp(root.getContext(), 70));
        horizontalMargins(root.findViewById(R.id.glass_top_bar), topEdge, 0);
        horizontalMargins(root.findViewById(R.id.phone_more_surface), 0, topEdge);
        View bottom = root.findViewById(R.id.glass_player_bar);
        View status = root.findViewById(R.id.tv_playback_status);
        int bottomY = root.getHeight() - safe.bottom - AdaptiveViews.dp(root.getContext(), 20);
        int bottomEdge = rowEdge(root, insets,
                bottomY - bottom.getMeasuredHeight() - status.getMeasuredHeight()
                        - AdaptiveViews.dp(root.getContext(), 5), bottomY);
        ViewGroup.MarginLayoutParams bar = (ViewGroup.MarginLayoutParams) bottom.getLayoutParams();
        horizontalMargins(bottom, bar.leftMargin, bottomEdge);
        View menu = root.findViewById(R.id.phone_more_menu);
        horizontalMargins(menu, 0, Math.max(topEdge, safe.right + AdaptiveViews.dp(root.getContext(), 28)));

        ViewGroup.MarginLayoutParams drawerParams = (ViewGroup.MarginLayoutParams) drawer.getLayoutParams();
        int drawerLeft = safe.left + AdaptiveViews.dp(root.getContext(), 23);
        int drawerTop = safe.top + AdaptiveViews.dp(root.getContext(), 10);
        if (drawerParams.leftMargin != drawerLeft || drawerParams.topMargin != drawerTop) {
            drawerParams.leftMargin = drawerLeft;
            drawerParams.setMarginStart(drawerLeft);
            drawerParams.topMargin = drawerTop;
            drawer.setLayoutParams(drawerParams);
        }
        AdaptivePlayerLayout.updateDrawer(root);
    }

    private static int rowEdge(View root, WindowInsetsCompat insets, int top, int bottom) {
        int edge = AdaptiveViews.dp(root.getContext(), 28);
        int gap = AdaptiveViews.dp(root.getContext(), 8);
        DisplayCutoutCompat cutout = insets.getDisplayCutout();
        if (cutout == null || cutout.getBoundingRects().isEmpty()) {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            return Math.max(edge, Math.max(safe.left, safe.right) + gap);
        }
        for (Rect rect : cutout.getBoundingRects()) {
            if (rect.top >= bottom || rect.bottom <= top) continue;
            if (rect.left <= 0) edge = Math.max(edge, rect.right + gap);
            if (rect.right >= root.getWidth()) edge = Math.max(edge, root.getWidth() - rect.left + gap);
        }
        return edge;
    }

    private static void horizontalMargins(View view, int left, int right) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (params.leftMargin == left && params.rightMargin == right) return;
        params.leftMargin = left;
        params.rightMargin = right;
        params.setMarginStart(left);
        params.setMarginEnd(right);
        view.setLayoutParams(params);
    }

    static void page(View content) {
        View header = content.findViewById(R.id.settings_header);
        View sidebar = content.findViewById(R.id.settings_sidebar_container);
        View contentArea = content.findViewById(R.id.settings_content);
        if (header != null && sidebar != null && contentArea != null) {
            applyEdgeToEdgeSettingsPage(content, header, sidebar, contentArea);
            return;
        }
        View m3uHeader = content.findViewById(R.id.m3u_phone_header);
        View m3uBody = content.findViewById(R.id.m3u_phone_body);
        View m3uFooter = content.findViewById(R.id.m3u_phone_footer);
        if (m3uHeader != null && m3uBody != null && m3uFooter != null) {
            applyEdgeToEdgeFullBleedPage(content, m3uHeader, m3uBody, m3uFooter);
            return;
        }
        View scanTop = content.findViewById(R.id.scanner_top_bar);
        View scanBody = content.findViewById(R.id.scanner_body);
        if (scanTop != null && scanBody != null) {
            applyEdgeToEdgeFullBleedPage(content, scanTop, scanBody, content.findViewById(R.id.scanner_phone_footer));
            return;
        }
        int left = horizontalPaddingStart(content), top = content.getPaddingTop();
        int right = horizontalPaddingEnd(content), bottom = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
            Insets safe = safeArea(insets);
            view.setPadding(left + safe.left, top + safe.top, right + safe.right, bottom + safe.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(content);
    }

    private static void applyEdgeToEdgeFullBleedPage(View root, View header, View body, View footer) {
        final int hL = horizontalPaddingStart(header), hT = header.getPaddingTop();
        final int hR = horizontalPaddingEnd(header), hB = header.getPaddingBottom();
        final int hHeight = header.getLayoutParams() != null ? header.getLayoutParams().height : 0;
        final int bL = horizontalPaddingStart(body), bT = body.getPaddingTop();
        final int bR = horizontalPaddingEnd(body), bB = body.getPaddingBottom();
        final int fL = footer != null ? horizontalPaddingStart(footer) : 0;
        final int fT = footer != null ? footer.getPaddingTop() : 0;
        final int fR = footer != null ? horizontalPaddingEnd(footer) : 0;
        final int fB = footer != null ? footer.getPaddingBottom() : 0;
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets safe = safeArea(insets);
            view.setPadding(0, 0, 0, safe.bottom);
            header.setPadding(hL + safe.left, hT + safe.top, hR + safe.right, hB);
            ViewGroup.LayoutParams hlp = header.getLayoutParams();
            if (hlp != null && hHeight > 0 && hlp.height != hHeight + safe.top) {
                hlp.height = hHeight + safe.top;
                header.setLayoutParams(hlp);
            }
            body.setPadding(bL + safe.left, bT, bR + safe.right, bB);
            if (footer != null) {
                footer.setPadding(fL + safe.left, fT, fR + safe.right, fB);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    /**
     * Edge-to-edge phone settings layout: full-bleed header, sidebar, and canvas surfaces extend
     * continuously beneath the punch-hole camera cutout while interactive controls shift inward
     * cleanly in both normal landscape (left cutout) and reverse landscape (right cutout).
     */
    private static void applyEdgeToEdgeSettingsPage(
            View root, View header, View sidebar, View contentArea) {
        final int rootLeft = horizontalPaddingStart(root);
        final int rootTop = root.getPaddingTop();
        final int rootRight = horizontalPaddingEnd(root);
        final int rootBottom = root.getPaddingBottom();

        final int headerLeft = horizontalPaddingStart(header);
        final int headerTop = header.getPaddingTop();
        final int headerRight = horizontalPaddingEnd(header);
        final int headerBottom = header.getPaddingBottom();
        final int headerHeight = header.getLayoutParams() != null ? header.getLayoutParams().height : 0;

        final int sidebarLeft = horizontalPaddingStart(sidebar);
        final int sidebarTop = sidebar.getPaddingTop();
        final int sidebarRight = horizontalPaddingEnd(sidebar);
        final int sidebarBottom = sidebar.getPaddingBottom();
        final int sidebarWidth = sidebar.getLayoutParams() != null ? sidebar.getLayoutParams().width : 0;

        final int areaLeft = horizontalPaddingStart(contentArea);
        final int areaTop = contentArea.getPaddingTop();
        final int areaRight = horizontalPaddingEnd(contentArea);
        final int areaBottom = contentArea.getPaddingBottom();

        final View diffCard = root.findViewById(R.id.settings_diff_card);
        final int diffTop;
        final int diffRight;
        if (diffCard != null && diffCard.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) diffCard.getLayoutParams();
            diffTop = lp.topMargin;
            diffRight = lp.rightMargin != 0 ? lp.rightMargin : lp.getMarginEnd();
        } else {
            diffTop = 0;
            diffRight = 0;
        }

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets safe = safeArea(insets);
            // Keep root flush horizontally so header & sidebar backgrounds bleed seamlessly behind cutouts.
            view.setPadding(rootLeft, rootTop, rootRight, rootBottom + safe.bottom);

            // Header extends behind top/left/right cutouts; align < 返回 cleanly with sidebar tabs past left cutout.
            int targetHeaderLeft = safe.left > 0
                    ? Math.max(headerLeft, safe.left + sidebarLeft)
                    : headerLeft;
            int targetHeaderRight = headerRight + safe.right;
            header.setPadding(targetHeaderLeft, headerTop + safe.top, targetHeaderRight, headerBottom);
            ViewGroup.LayoutParams headerLp = header.getLayoutParams();
            if (headerLp != null && headerHeight > 0 && headerLp.height != headerHeight + safe.top) {
                headerLp.height = headerHeight + safe.top;
                header.setLayoutParams(headerLp);
            }

            // Sidebar extends behind left cutout while preserving its exact 160dp inner navigation width.
            sidebar.setPadding(sidebarLeft + safe.left, sidebarTop, sidebarRight, sidebarBottom);
            ViewGroup.LayoutParams sidebarLp = sidebar.getLayoutParams();
            if (sidebarLp != null && sidebarWidth > 0 && sidebarLp.width != sidebarWidth + safe.left) {
                sidebarLp.width = sidebarWidth + safe.left;
                sidebar.setLayoutParams(sidebarLp);
            }

            // Right content area avoids right-side cutout in reverse landscape (scrollbar & cards stay clear).
            contentArea.setPadding(areaLeft, areaTop, areaRight + safe.right, areaBottom);

            // Keep floating diff popover clear of right/top cutouts.
            if (diffCard != null && diffCard.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) diffCard.getLayoutParams();
                int targetTop = diffTop + safe.top;
                int targetRight = diffRight + safe.right;
                if (lp.topMargin != targetTop || lp.rightMargin != targetRight) {
                    lp.topMargin = targetTop;
                    lp.rightMargin = targetRight;
                    lp.setMarginEnd(targetRight);
                    diffCard.setLayoutParams(lp);
                }
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private static int horizontalPaddingStart(View view) {
        int left = view.getPaddingLeft();
        int start = view.getPaddingStart();
        return left != 0 ? left : start;
    }

    private static int horizontalPaddingEnd(View view) {
        int right = view.getPaddingRight();
        int end = view.getPaddingEnd();
        return right != 0 ? right : end;
    }
}
