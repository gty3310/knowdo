package com.ti.tasktimer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

/** 选强制模式怎么解锁：点一下选中，长按改那一项的数字。选完或取消后跑一次 changed。规则见 {@link ForceExit}。 */
final class ForceExitPicker {
    private static final String[] METHODS = {ForceExit.WALK, ForceExit.TYPE, ForceExit.WAIT, ForceExit.NONE};

    private ForceExitPicker() {}

    static void show(final Activity a, final Runnable changed) {
        if (GuardWhitelist.locked(a)) {
            Toast.makeText(a, Strings.workEnvLocked(), Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[METHODS.length];
        int now = 0;
        for (int i = 0; i < METHODS.length; i++) {
            names[i] = Strings.forceExitName(METHODS[i], ForceExit.param(a, METHODS[i]));
            if (METHODS[i].equals(ForceExit.method(a))) now = i;
        }
        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle(Strings.forceExitRowTitle())
                .setSingleChoiceItems(names, now, (x, which) -> {
                    x.dismiss();
                    save(a, METHODS[which], 0, changed);
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", (x, w) -> run(changed))
                .setOnCancelListener(x -> run(changed))
                .create();
        d.show();
        d.getListView().setOnItemLongClickListener((list, view, which, id) -> {
            if (ForceExit.NONE.equals(METHODS[which])) return false;
            d.dismiss();
            askNumber(a, METHODS[which], changed);
            return true;
        });
    }

    private static void askNumber(final Activity a, final String method, final Runnable changed) {
        final EditText input = new EditText(a);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(ForceExit.param(a, method)));
        input.setSelectAllOnFocus(true);
        new AlertDialog.Builder(a)
                .setTitle(Strings.forceExitNumberTitle(method))
                .setView(input)
                .setPositiveButton(Strings.en() ? "OK" : "确定", (d, w) -> {
                    int n = 0;
                    try {
                        n = Integer.parseInt(input.getText().toString().trim());
                    } catch (NumberFormatException ignored) { }
                    save(a, method, n, changed);
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", (d, w) -> run(changed))
                .setOnCancelListener(d -> run(changed))
                .show();
    }

    private static void save(Activity a, String method, int n, Runnable changed) {
        if (!ForceExit.set(a, method, n)) {
            Toast.makeText(a, Strings.workEnvLocked(), Toast.LENGTH_SHORT).show();
            return;
        }
        askStepPermission(a);
        run(changed);
    }

    private static void run(Runnable r) {
        if (r != null) r.run();
    }

    /** 选的是走路而计步权限还没开：现在（没锁着时）要。 */
    static void askStepPermission(Context c) {
        if (!(c instanceof Activity)) return;
        Activity a = (Activity) c;
        if (Build.VERSION.SDK_INT >= 29 && ForceExit.WALK.equals(ForceExit.method(a))
                && a.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)
                != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.ACTIVITY_RECOGNITION}, 1);
        }
    }
}
