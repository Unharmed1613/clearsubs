package eu.clearsubs.app.data

import android.app.backup.BackupAgent
import android.app.backup.FullBackupDataOutput
import android.os.Build
import android.util.Log

private const val TAG = "OptInBackupAgent"

/**
 * Whether a full backup may run (ADR 0003): when the user switched Android backup on, or, from API 28,
 * when the backup is a device-to-device transfer, which always works.
 */
fun shouldBackUp(settingOn: Boolean, apiLevel: Int, transportFlags: Int): Boolean =
    settingOn || (apiLevel >= 28 && transportFlags and BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER != 0)

/** Backs up nothing to the cloud while the setting is off. */
class OptInBackupAgent : BackupAgent() {
    override fun onFullBackup(data: FullBackupDataOutput) {
        val flags = if (Build.VERSION.SDK_INT >= 28) data.transportFlags else 0
        val settingOn = Settings(this).backupEnabledBlocking()
        val run = shouldBackUp(settingOn, Build.VERSION.SDK_INT, flags)
        Log.i(TAG, "onFullBackup: setting=$settingOn flags=$flags -> ${if (run) "backing up" else "skipped, nothing written"}")
        if (run) super.onFullBackup(data)
    }

    // fullBackupOnly="true": key/value backup is never used.
    override fun onBackup(
        oldState: android.os.ParcelFileDescriptor?,
        data: android.app.backup.BackupDataOutput?,
        newState: android.os.ParcelFileDescriptor?,
    ) = Unit

    override fun onRestore(
        data: android.app.backup.BackupDataInput?,
        appVersionCode: Int,
        newState: android.os.ParcelFileDescriptor?,
    ) = Unit
}
