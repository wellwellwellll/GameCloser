package com.gamecloser.app

import android.annotation.SuppressLint
import android.os.IBinder
import android.os.Parcel

/**
 * Client for the privileged "PServerBinder" system service that AYN ships in the firmware of its
 * handhelds (Odin / Thor). It runs a shell command as root without the app needing Shizuku or root.
 * The calling convention was worked out by the AYN community (O2P Tweaks, ClusterTune, PULSE).
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object PServer {
    private val binder: IBinder? by lazy {
        try {
            val sm = Class.forName("android.os.ServiceManager")
            sm.getDeclaredMethod("getService", String::class.java).invoke(null, "PServerBinder") as? IBinder
        } catch (t: Throwable) {
            null
        }
    }

    fun available(): Boolean = binder != null

    /**
     * Runs [cmd] as root. Returns the command's output ("" if none), or null if the service is
     * missing or the call failed.
     */
    fun exec(cmd: String): String? {
        val b = binder ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeStringArray(arrayOf(cmd, "1"))
            b.transact(0, data, reply, 0)
            val text = reply.createByteArray()?.toString(Charsets.UTF_8)?.trim().orEmpty()
            if (text == "null") "" else text
        } catch (t: Throwable) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
