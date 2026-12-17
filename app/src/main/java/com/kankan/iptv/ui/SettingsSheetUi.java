package com.kankan.iptv.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.kankan.iptv.R;
import com.kankan.iptv.repository.SourceCatalog;
import java.util.List;

/**
 * Unified dark-glass secondary choice sheet matching settings-liquid-glass-20261214.html.
 * Supports:
 * - Single-choice sheets (Access Mode, Player Core, Render View) with title/badge/tag/desc/blue check
 * - Single-layer Source Picker with horizontal Province Capsule Bar + TV Left/Right province switch
 * - Preserves AlertDialog.getListView() so existing automated source-picker contracts stay intact
 */
final class SettingsSheetUi {
    static final class Option {
        final String title;
        @Nullable final String badge;
        @Nullable final String tag;
        @Nullable final String desc;
        final boolean selected;
        final boolean enabled;

        Option(String title, @Nullable String badge, @Nullable String tag,
               @Nullable String desc, boolean selected, boolean enabled) {
            this.title = title;
            this.badge = badge;
            this.tag = tag;
            this.desc = desc;
            this.selected = selected;
            this.enabled = enabled;
        }
    }

    interface OnPick {
        void onPick(int index);
    }

    interface SourceItemsProvider {
        List<Option> build(String regionId);
    }

    interface OnSourcePick {
        void onPick(String regionId, int index);
    }

    private SettingsSheetUi() { }

    static AlertDialog showChoiceSheet(
            MainActivity activity,
            String title,
            @Nullable String subtitle,
            List<Option> options,
            OnPick onPick,
            @Nullable Runnable onDismissReturnFocus) {
        boolean isTv = DeviceUi.isTelevision(activity);
        OptionAdapter adapter = new OptionAdapter(activity, options, isTv);
        int checked = -1;
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).selected) {
                checked = i;
                break;
            }
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setSingleChoiceItems(adapter, checked, (d, which) -> {
                    if (which >= 0 && which < options.size() && options.get(which).enabled) {
                        d.dismiss();
                        onPick.onPick(which);
                    }
                })
                .create();
        dialog.setOnDismissListener(d -> {
            if (onDismissReturnFocus != null) onDismissReturnFocus.run();
        });
        dialog.show();
        mountSheet(activity, dialog, title, subtitle, null, null, null, null);
        if (checked >= 0 && dialog.getListView() != null) {
            dialog.getListView().setSelection(checked);
        }
        return dialog;
    }

    static AlertDialog showSourceSheet(
            MainActivity activity,
            String initialRegion,
            SourceItemsProvider provider,
            OnSourcePick onPick,
            Runnable fallbackRegionDialog,
            @Nullable Runnable onDismissReturnFocus) {
        boolean isTv = DeviceUi.isTelevision(activity);
        String[] activeRegion = {initialRegion};
        List<Option> initialOptions = provider.build(initialRegion);
        OptionAdapter adapter = new OptionAdapter(activity, initialOptions, isTv);
        int initialChecked = findSelected(initialOptions);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setSingleChoiceItems(adapter, initialChecked, (d, which) -> {
                    Option item = adapter.getItem(which);
                    if (item != null && item.enabled) {
                        d.dismiss();
                        onPick.onPick(activeRegion[0], which);
                    }
                })
                .create();
        dialog.setOnDismissListener(d -> {
            if (onDismissReturnFocus != null) onDismissReturnFocus.run();
        });
        dialog.show();

        String subtitle = isTv
                ? "按左右方向键切换省份，上下键选择宽带运营商。"
                : "先点上方省份，再选家中对应的宽带运营商。";
        mountSheet(activity, dialog, "选择节目源", subtitle, activeRegion, provider, adapter, fallbackRegionDialog);
        return dialog;
    }

    private static int findSelected(List<Option> options) {
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).selected) return i;
        }
        return -1;
    }

    private static void mountSheet(
            MainActivity activity,
            AlertDialog dialog,
            String title,
            @Nullable String subtitle,
            @Nullable String[] activeRegion,
            @Nullable SourceItemsProvider sourceProvider,
            @Nullable OptionAdapter sourceAdapter,
            @Nullable Runnable fallbackRegionDialog) {
        boolean isTv = DeviceUi.isTelevision(activity);
        View sheet = LayoutInflater.from(activity).inflate(R.layout.dialog_settings_sheet, null);
        TextView titleView = sheet.findViewById(R.id.settings_source_title);
        titleView.setText(title);
        if (isTv) titleView.setTextSize(20f);

        TextView subView = sheet.findViewById(R.id.settings_sheet_subtitle);
        if (subtitle != null && !subtitle.isEmpty()) {
            subView.setVisibility(View.VISIBLE);
            subView.setText(subtitle);
            if (isTv) subView.setTextSize(14f);
        }

        sheet.findViewById(R.id.btn_settings_source_close).setOnClickListener(v -> dialog.dismiss());

        View regionFallback = sheet.findViewById(R.id.btn_settings_source_region);
        if (fallbackRegionDialog != null) {
            regionFallback.setOnClickListener(v -> {
                dialog.dismiss();
                fallbackRegionDialog.run();
            });
        }

        ListView list = dialog.getListView();
        FrameLayout container = sheet.findViewById(R.id.settings_source_choices);
        if (list != null) {
            AdaptiveViews.move(list, container, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            list.setDivider(new ColorDrawable(Color.TRANSPARENT));
            list.setDividerHeight(AdaptiveViews.dp(activity, 6));
            list.setSelector(android.R.color.transparent);
            list.setClipToPadding(false);
            list.setClipChildren(false);
            list.setPadding(0, 0, 0, AdaptiveViews.dp(activity, 10));
            list.setVerticalFadingEdgeEnabled(true);
            list.setFadingEdgeLength(AdaptiveViews.dp(activity, 18));
            list.setVerticalScrollBarEnabled(false);
        }

        if (activeRegion != null && sourceProvider != null && sourceAdapter != null) {
            HorizontalScrollView regionScroll = sheet.findViewById(R.id.settings_region_scroll);
            LinearLayout regionBar = sheet.findViewById(R.id.settings_region_bar);
            regionScroll.setVisibility(View.VISIBLE);

            Runnable[] paintRegions = new Runnable[1];
            java.util.function.Consumer<String> switchRegion = nextRegion -> {
                if (nextRegion.equals(activeRegion[0])) return;
                activeRegion[0] = nextRegion;
                List<Option> nextItems = sourceProvider.build(nextRegion);
                sourceAdapter.replaceAll(nextItems);
                int sel = findSelected(nextItems);
                if (list != null) {
                    list.clearChoices();
                    if (sel >= 0) list.setItemChecked(sel, true);
                }
                if (paintRegions[0] != null) paintRegions[0].run();
            };

            paintRegions[0] = () -> {
                regionBar.removeAllViews();
                int padH = AdaptiveViews.dp(activity, 13);
                int padV = AdaptiveViews.dp(activity, 6);
                int gap = AdaptiveViews.dp(activity, 6);
                View activeView = null;
                for (int i = 0; i < SourceCatalog.REGION_IDS.length; i++) {
                    final String rid = SourceCatalog.REGION_IDS[i];
                    boolean isCurrent = rid.equals(activeRegion[0]);
                    TextView pill = new TextView(activity);
                    pill.setText(SourceCatalog.REGION_NAMES[i]);
                    pill.setTextSize(isTv ? 15f : 13f);
                    pill.setPadding(padH, padV, padH, padV);
                    pill.setBackgroundResource(R.drawable.bg_settings_region_pill);
                    pill.setSelected(isCurrent);
                    pill.setTextColor(isCurrent ? 0xFFD8E9FF
                            : ContextCompat.getColor(activity, R.color.settings_secondary_label));
                    pill.setClickable(true);
                    pill.setFocusable(false);
                    pill.setOnClickListener(v -> switchRegion.accept(rid));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.setMarginEnd(gap);
                    regionBar.addView(pill, lp);
                    if (isCurrent) activeView = pill;
                }
                if (activeView != null) {
                    final View target = activeView;
                    regionScroll.post(() -> regionScroll.smoothScrollTo(
                            Math.max(0, target.getLeft() - AdaptiveViews.dp(activity, 48)), 0));
                }
            };
            paintRegions[0].run();

            // TV remote Left / Right switches provinces directly inside the single-layer sheet
            java.util.function.IntPredicate handleProvinceKey = keyCode -> {
                if (!isTv) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    int idx = 0;
                    for (int i = 0; i < SourceCatalog.REGION_IDS.length; i++) {
                        if (SourceCatalog.REGION_IDS[i].equals(activeRegion[0])) {
                            idx = i;
                            break;
                        }
                    }
                    int next = Math.max(0, Math.min(SourceCatalog.REGION_IDS.length - 1,
                            idx + (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1)));
                    if (next != idx) switchRegion.accept(SourceCatalog.REGION_IDS[next]);
                    return true;
                }
                return false;
            };
            dialog.setOnKeyListener((d, keyCode, event) ->
                    event.getAction() == KeyEvent.ACTION_DOWN && handleProvinceKey.test(keyCode));
            if (list != null) {
                list.setOnKeyListener((v, keyCode, event) ->
                        event.getAction() == KeyEvent.ACTION_DOWN && handleProvinceKey.test(keyCode));
            }
        }

        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        int maxW = AdaptiveViews.dp(activity, isTv ? 540 : 460);
        int width = Math.min(maxW, metrics.widthPixels - AdaptiveViews.dp(activity, isTv ? 64 : 24));
        int maxH = Math.min(AdaptiveViews.dp(activity, isTv ? 540 : 420),
                metrics.heightPixels - AdaptiveViews.dp(activity, isTv ? 48 : 24));
        dialog.setContentView(sheet);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            if (DeviceUi.isPhone(activity)) PhoneWindow.configure(window);
            sheet.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST));
            int h = Math.min(maxH, Math.max(sheet.getMeasuredHeight(), AdaptiveViews.dp(activity, 200)));
            window.setLayout(width, h);
        }
        if (isTv && list != null) {
            list.post(list::requestFocus);
        }
    }

    private static final class OptionAdapter extends ArrayAdapter<Option> {
        private final boolean isTv;

        OptionAdapter(Context context, List<Option> items, boolean isTv) {
            super(context, 0, new java.util.ArrayList<>(items));
            this.isTv = isTv;
        }

        void replaceAll(List<Option> next) {
            clear();
            addAll(next);
            notifyDataSetChanged();
        }

        @Override public boolean areAllItemsEnabled() { return false; }

        @Override public boolean isEnabled(int position) {
            Option item = getItem(position);
            return item != null && item.enabled;
        }

        @NonNull @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            View row = convertView != null ? convertView
                    : LayoutInflater.from(getContext()).inflate(R.layout.item_settings_sheet_option, parent, false);
            Option item = getItem(position);
            if (item == null) return row;

            TextView title = row.findViewById(R.id.tv_opt_title);
            TextView badge = row.findViewById(R.id.tv_opt_badge);
            TextView tag = row.findViewById(R.id.tv_opt_tag);
            TextView desc = row.findViewById(R.id.tv_opt_desc);
            ImageView check = row.findViewById(R.id.ic_opt_check);

            title.setText(item.title);
            title.setTextSize(isTv ? 17.5f : 15f);

            if (item.badge != null && !item.badge.isEmpty()) {
                badge.setVisibility(View.VISIBLE);
                badge.setText(item.badge);
            } else {
                badge.setVisibility(View.GONE);
            }

            if (item.tag != null && !item.tag.isEmpty()) {
                tag.setVisibility(View.VISIBLE);
                tag.setText(item.tag);
            } else {
                tag.setVisibility(View.GONE);
            }

            if (item.desc != null && !item.desc.isEmpty()) {
                desc.setVisibility(View.VISIBLE);
                desc.setText(item.desc);
                desc.setTextSize(isTv ? 14f : 12.5f);
            } else {
                desc.setVisibility(View.GONE);
            }

            check.setVisibility(item.selected ? View.VISIBLE : View.INVISIBLE);
            row.setSelected(item.selected);
            row.setEnabled(item.enabled);
            row.setAlpha(item.enabled ? 1f : 0.42f);
            return row;
        }
    }
}
