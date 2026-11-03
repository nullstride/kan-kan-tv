package com.kankan.iptv.ui;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.kankan.iptv.repository.SourceCatalog;

final class SourceRegionPicker {
    interface Selection { void select(String region); }
    private SourceRegionPicker() { }

    static void show(MainActivity activity, String current, Selection selection) {
        int checked = -1;
        for (int i = 0; i < SourceCatalog.REGION_IDS.length; i++)
            if (SourceCatalog.REGION_IDS[i].equals(current)) checked = i;
        AlertDialog picker = new MaterialAlertDialogBuilder(activity).setTitle("选择宽带所在省份")
                .setSingleChoiceItems(SourceCatalog.REGION_NAMES, checked, (dialog, position) -> {
                    dialog.dismiss();
                    selection.select(SourceCatalog.REGION_IDS[position]);
                }).setNegativeButton("取消", null).create();
        NetworkDialogUi.show(activity, picker);
        if (DeviceUi.isPhone(activity)) PhoneSettingsUi.sourcePicker(activity, picker, null, null);
    }
}
