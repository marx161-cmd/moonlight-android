package com.limelight.vm;

import android.content.Context;
import android.content.Intent;

import com.limelight.Game;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;

/**
 * Our own Fedora VM on this phone, shown in the computer list like any other PC. It is not a streaming host: nothing
 * polls it, nothing is saved for it, and opening it starts the normal
 * stream screen (Game) with a VmConnection instead of a network connection.
 */
public final class LocalVm {
    /** Fixed, so that shortcuts can point at it later. */
    public static final String UUID = "fed0a77a-0000-4000-8000-000000000077";

    /** Never contacted; Game only wants some address. */
    static final String ADDRESS = "127.0.0.1";

    private LocalVm() {}

    /** What ServerHelper.createStartIntent does for a real computer. */
    public static Intent intent(Context c) {
        return new Intent(c, Game.class)
                .putExtra(Game.EXTRA_HOST, ADDRESS).putExtra(Game.EXTRA_PORT, 1)
                .putExtra(Game.EXTRA_PC_UUID, UUID).putExtra(Game.EXTRA_PC_NAME, "Fedora")
                .putExtra(Game.EXTRA_APP_NAME, "Fedora").putExtra(Game.EXTRA_APP_ID, 1);
    }

    public static ComputerDetails details() {
        ComputerDetails d = new ComputerDetails();
        d.uuid = UUID;
        d.name = "Fedora";
        d.state = ComputerDetails.State.ONLINE;
        d.pairState = PairingManager.PairState.PAIRED;
        return d;
    }

    public static boolean is(ComputerDetails d) {
        return d != null && UUID.equalsIgnoreCase(d.uuid);
    }
}
