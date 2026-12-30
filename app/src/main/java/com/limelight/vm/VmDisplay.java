package com.limelight.vm;

import android.crosvm.ICrosvmAndroidDisplayService;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.view.Surface;

/**
 * Finds the running VM's display and gives it our Surface; the VM then draws into it itself (no stream, no codec).
 * The VM registers its display with virtualizationservice (crosvm --android-display-service); we ask for it there.
 */
final class VmDisplay {
    private static final String SERVICE = "android.system.virtualizationservice";
    private static final String DESCRIPTOR =
            "android.system.virtualizationservice_internal.IVirtualizationServiceInternal";
    /** Position of waitDisplayService() in the ROM's IVirtualizationServiceInternal.aidl. Check it after a ROM update. */
    private static final int WAIT_DISPLAY_SERVICE = IBinder.FIRST_CALL_TRANSACTION + 20;

    private VmDisplay() {}

    /** Blocks until a VM with a display runs. Never call on the main thread. */
    static ICrosvmAndroidDisplayService await() throws Exception {
        IBinder virt = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("waitForService", String.class).invoke(null, SERVICE);
        if (virt == null) throw new RemoteException("no " + SERVICE);
        Parcel in = Parcel.obtain(), out = Parcel.obtain();
        try {
            in.writeInterfaceToken(DESCRIPTOR);
            if (!virt.transact(WAIT_DISPLAY_SERVICE, in, out, 0)) throw new RemoteException("waitDisplayService unknown");
            out.readException();
            return ICrosvmAndroidDisplayService.Stub.asInterface(out.readStrongBinder());
        } finally {
            in.recycle();
            out.recycle();
        }
    }

    static void attach(ICrosvmAndroidDisplayService d, Surface s) throws RemoteException {
        try {
            d.setSurface(s, false);
        } catch (IllegalArgumentException e) {
            // Always happens and is harmless: the VM takes the surface out of the parcel, then cannot write it back
            // into the reply ("inout"). By then it already draws into it. Google's Terminal app ignores this as well.
        }
    }
}
