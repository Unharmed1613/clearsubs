package eu.clearsubs.app.cloud

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupCryptoTest {
    // Made with Node.js, so independent of the code tested here.
    private val vector = """{"format":"clearsubs-backup","version":1,"salt":"AAECAwQFBgcICQoLDA0ODw==","iterations":600000,"iv":"EBESExQVFhcYGRob","ciphertext":"gU28pAdcY9PFh50SVcrjZMw7qRjMs/lGJZQ="}"""
    private val salt = ByteArray(16) { it.toByte() }
    private val key by lazy { BackupCrypto.derive("K\u00e4se-Backup", salt) }

    private fun hex(base64: String) = Base64.getDecoder().decode(base64).joinToString("") { "%02x".format(it) }
    private fun ok(text: String) = (BackupCrypto.read(text) as ReadResult.Ok).file

    @Test fun `key derivation matches another implementation`() =
        assertEquals("ed8b88bbb8cfcd2085e452c28db31b7185972813d11c644652fbb0c0c04369a3", hex(key.key))

    @Test fun `a file of another implementation opens`() =
        assertEquals("{\"a\":\"\u00fc\"}", BackupCrypto.decrypt(ok(vector), key))

    @Test fun `composed and decomposed umlauts are the same password`() =
        assertEquals(key, BackupCrypto.derive("Ka\u0308se-Backup", salt))

    @Test fun `a wrong password opens nothing`() =
        assertNull(BackupCrypto.decrypt(ok(vector), BackupCrypto.derive("Kase-Backup", salt)))

    @Test fun `a changed byte or changed head opens nothing`() {
        assertNull(BackupCrypto.decrypt(ok(vector.replace("gU28", "gU29")), key))
        assertNull(BackupCrypto.decrypt(ok(vector.replace("\"EBES", "\"FBES")), key))
        // The key is unchanged, so only the check of the head can refuse this.
        assertNull(BackupCrypto.decrypt(ok(vector.replace("600000", "600001")), key))
    }

    @Test fun `every file has its own iv`() {
        val a = ok(BackupCrypto.encrypt("same", key))
        val b = ok(BackupCrypto.encrypt("same", key))
        assertNotEquals(a.iv, b.iv)
        assertNotEquals(a.ciphertext, b.ciphertext)
        assertEquals("same", BackupCrypto.decrypt(a, key))
    }

    @Test fun `odd files are told apart`() {
        assertEquals(ReadResult.TooNew(2), BackupCrypto.read(vector.replace("\"version\":1", "\"version\":2")))
        assertEquals(ReadResult.NotABackup, BackupCrypto.read(vector.replace("600000", "99999")))
        assertEquals(ReadResult.NotABackup, BackupCrypto.read(vector.replace("600000", "2000001")))
        assertEquals(ReadResult.NotABackup, BackupCrypto.read(vector.replace("clearsubs-backup", "other")))
        assertEquals(ReadResult.NotABackup, BackupCrypto.read("{}"))
        assertEquals(ReadResult.NotABackup, BackupCrypto.read("not json"))
    }
}
