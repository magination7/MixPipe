// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import org.schabi.newpipe.settings.SettingsActivity;

/** One-time, local handoff. Only a ZIP explicitly selected by the user is readable. */
public final class NewPipeTransfer extends DialogFragment {
    public static final String PICK_BACKUP = "mixpipe.pick_backup";
    private static final String PACKAGE = "org.schabi.newpipe";
    private static final String TAG = "mixpipe_transfer";
    private static final String OFFERED = "offered";
    private static final String RETURNING = "returning";

    private static SharedPreferences state(final Context context) {
        // Keep this outside imported settings to avoid prompting again after a restore.
        return context.getSharedPreferences(TAG, Context.MODE_PRIVATE);
    }

    @Nullable
    private static Intent launcher(final Context context) {
        return context.getPackageManager().getLaunchIntentForPackage(PACKAGE);
    }

    static void offer(final MainActivity activity) {
        final var manager = activity.getSupportFragmentManager();
        final Intent intent = activity.getIntent();
        if (activity.isFinishing() || activity.isDestroyed() || manager.isStateSaved()
                || intent == null || !Intent.ACTION_MAIN.equals(intent.getAction())
                || state(activity).getBoolean(OFFERED, false)
                || manager.findFragmentByTag(TAG) != null || launcher(activity) == null) {
            return;
        }
        state(activity).edit().putBoolean(OFFERED, true).apply();
        new NewPipeTransfer().show(manager, TAG);
    }

    static void onReturn(final MainActivity activity) {
        if (state(activity).getBoolean(RETURNING, false)) {
            state(activity).edit().remove(RETURNING).apply();
            pick(activity);
        }
    }

    private static void pick(final Context context) {
        context.startActivity(new Intent(context, SettingsActivity.class)
                .putExtra(PICK_BACKUP, true));
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable final Bundle savedInstanceState) {
        final Context context = requireContext();
        return new AlertDialog.Builder(context)
                .setTitle(R.string.mix_transfer_title)
                .setMessage(R.string.mix_transfer_message)
                .setPositiveButton(R.string.mix_transfer_open, (dialog, which) -> {
                    final Intent launch = launcher(context);
                    if (launch != null) {
                        try {
                            state(context).edit().putBoolean(RETURNING, true).apply();
                            startActivity(launch);
                            return;
                        } catch (final ActivityNotFoundException | SecurityException ignored) {
                            state(context).edit().remove(RETURNING).apply();
                        }
                    }
                    pick(context);
                })
                .setNeutralButton(R.string.mix_transfer_pick, (dialog, which) -> pick(context))
                .setNegativeButton(R.string.mix_transfer_skip, null)
                .create();
    }
}
