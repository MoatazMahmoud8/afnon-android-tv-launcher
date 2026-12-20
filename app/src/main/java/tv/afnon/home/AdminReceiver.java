package tv.afnon.home;

import android.app.admin.DeviceAdminReceiver;

/**
 * The device admin Afnon carries for one thing only: putting a TV that a call woke back to sleep when
 * the call ends ({@link CallRestore#lockNow}). It holds no other policy and does nothing on its own.
 * Until it is switched on — Settings → Security → Device admin apps, or
 * `dpm set-active-admin tv.afnon.home/.AdminReceiver` — the call screen simply leaves the TV on.
 */
public class AdminReceiver extends DeviceAdminReceiver {
}
