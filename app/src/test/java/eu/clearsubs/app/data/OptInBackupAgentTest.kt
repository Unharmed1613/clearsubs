package eu.clearsubs.app.data

import android.app.backup.BackupAgent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptInBackupAgentTest {
    private val d2d = BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER
    private val cloud = 0

    @Test fun settingOffCloudBackupWritesNothing() = assertFalse(shouldBackUp(false, 34, cloud))
    @Test fun settingOnCloudBackupRuns() = assertTrue(shouldBackUp(true, 34, cloud))
    @Test fun deviceTransferAlwaysRunsEvenWhenOff() = assertTrue(shouldBackUp(false, 34, d2d))
    @Test fun deviceTransferFlagIsIgnoredBelowApi28() = assertFalse(shouldBackUp(false, 27, d2d))
    @Test fun settingOnBelowApi28Runs() = assertTrue(shouldBackUp(true, 27, 0))
}
