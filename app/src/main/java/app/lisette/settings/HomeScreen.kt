package app.lisette.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP

/** Whether Android may use Lisette as the phone's home screen. The choice itself is Android's to offer. */
class HomeScreen(private val context: Context) {
    private val alias = ComponentName(context.packageName, "app.lisette.HomeScreen")

    var isOffered: Boolean
        get() = context.packageManager.getComponentEnabledSetting(alias) == COMPONENT_ENABLED_STATE_ENABLED
        set(value) = context.packageManager.setComponentEnabledSetting(
            alias,
            if (value) COMPONENT_ENABLED_STATE_ENABLED else COMPONENT_ENABLED_STATE_DEFAULT,
            DONT_KILL_APP,
        )
}
