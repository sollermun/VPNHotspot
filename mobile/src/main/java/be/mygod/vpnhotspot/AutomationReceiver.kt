package be.mygod.vpnhotspot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.TetheringManager
import be.mygod.vpnhotspot.App.Companion.app
import be.mygod.vpnhotspot.net.TetheringManagerCompat
import be.mygod.vpnhotspot.util.readableMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import timber.log.Timber

class AutomationReceiver : BroadcastReceiver() {
    companion object {
        const val KEY_ALLOW_REMOTE_CONTROL = "allowRemoteControl"

        const val ACTION_START_TETHERING = "be.mygod.vpnhotspot.action.START_TETHERING"
        const val ACTION_STOP_TETHERING = "be.mygod.vpnhotspot.action.STOP_TETHERING"
        const val ACTION_START_ROUTING = "be.mygod.vpnhotspot.action.START_ROUTING"
        const val ACTION_STOP_ROUTING = "be.mygod.vpnhotspot.action.STOP_ROUTING"
        const val ACTION_RESULT = "be.mygod.vpnhotspot.action.RESULT"

        const val EXTRA_TYPE = "type"
        const val EXTRA_INTERFACE = "interface"
        const val EXTRA_MONITOR = "monitor"

        const val EXTRA_ACTION = "action"
        const val EXTRA_SUCCESS = "success"
        const val EXTRA_ERROR = "error"
    }

    @OptIn(DelicateCoroutinesApi::class)
    override fun onReceive(context: Context, intent: Intent) {
        if (!app.pref.getBoolean(KEY_ALLOW_REMOTE_CONTROL, false)) {
            sendResult(context, intent.action, false, "Remote control disabled")
            return
        }
        val pending = goAsync()
        GlobalScope.launch(Dispatchers.Main.immediate) {
            try {
                when (intent.action) {
                    ACTION_START_TETHERING -> {
                        @Suppress("DEPRECATION")
                        val type = intent.getIntExtra(EXTRA_TYPE, TetheringManager.TETHERING_WIFI)
                        TetheringManagerCompat.startTethering(type, true)
                        sendResult(context, ACTION_START_TETHERING, true)
                    }
                    ACTION_STOP_TETHERING -> {
                        @Suppress("DEPRECATION")
                        val type = intent.getIntExtra(EXTRA_TYPE, TetheringManager.TETHERING_WIFI)
                        TetheringManagerCompat.stopTethering(type)
                        sendResult(context, ACTION_STOP_TETHERING, true)
                    }
                    ACTION_START_ROUTING -> {
                        val iface = intent.getStringExtra(EXTRA_INTERFACE)
                        if (iface.isNullOrEmpty()) {
                            sendResult(context, ACTION_START_ROUTING, false, "Missing interface")
                        } else {
                            val monitor = intent.getBooleanExtra(EXTRA_MONITOR, true)
                            context.startForegroundService(Intent(context, TetheringService::class.java).apply {
                                if (monitor) putExtra(TetheringService.EXTRA_ADD_INTERFACE_MONITOR, iface)
                                else putExtra(TetheringService.EXTRA_ADD_INTERFACES, arrayOf(iface))
                            })
                            sendResult(context, ACTION_START_ROUTING, true)
                        }
                    }
                    ACTION_STOP_ROUTING -> {
                        val iface = intent.getStringExtra(EXTRA_INTERFACE)
                        if (iface.isNullOrEmpty()) {
                            sendResult(context, ACTION_STOP_ROUTING, false, "Missing interface")
                        } else {
                            context.startForegroundService(Intent(context, TetheringService::class.java)
                                .putExtra(TetheringService.EXTRA_REMOVE_INTERFACE, iface))
                            sendResult(context, ACTION_STOP_ROUTING, true)
                        }
                    }
                    else -> sendResult(context, intent.action, false, "Unknown action")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TetheringManagerCompat.Failure) {
                sendResult(context, intent.action, false, e.message)
            } catch (e: Exception) {
                TetheringManagerCompat.reportException(e)
                sendResult(context, intent.action, false, e.readableMessage)
            } finally {
                pending.finish()
            }
        }
    }

    private fun sendResult(context: Context, action: String?, success: Boolean, error: String? = null) {
        context.sendBroadcast(Intent(ACTION_RESULT).apply {
            putExtra(EXTRA_ACTION, action)
            putExtra(EXTRA_SUCCESS, success)
            error?.let { putExtra(EXTRA_ERROR, it) }
        })
    }
}
