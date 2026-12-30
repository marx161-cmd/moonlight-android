package com.limelight.vm;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;

/**
 * Our own Fedora VM on this phone, shown in the computer list like any other PC. It is not a streaming host: nothing
 * polls it, nothing is saved for it, and opening it goes to VmActivity instead of a stream.
 */
public final class LocalVm {
    /** Fixed, so that shortcuts can point at it later. */
    public static final String UUID = "fed0a77a-0000-4000-8000-000000000077";

    private LocalVm() {}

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
