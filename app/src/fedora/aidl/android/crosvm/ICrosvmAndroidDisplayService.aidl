// Copy of the ROM's packages/modules/Virtualization/libs/android_display_backend interface. Method order matters.
package android.crosvm;

import android.os.ParcelFileDescriptor;
import android.view.Surface;

interface ICrosvmAndroidDisplayService {
    void setSurface(inout Surface surface, boolean forCursor);
    void setCursorStream(in ParcelFileDescriptor stream);
    void removeSurface(boolean forCursor);
    void saveFrameForSurface(boolean forCursor);
    void drawSavedFrameForSurface(boolean forCursor);
}
