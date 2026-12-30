package eu.clearsubs.app.cloud

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

const val MIN_PASSWORD_LENGTH = 8

private const val FORMAT = "clearsubs-backup"
private const val VERSION = 1
private const val DEFAULT_ITERATIONS = 600_000
/** A file asking for less would be weak, one asking for more could stall the app. */
private val ITERATIONS = 100_000..2_000_000

/** salt and key in Base64. */
@Serializable
data class BackupKey(val salt: String, val iterations: Int, val key: String) {
    override fun toString() = "BackupKey($iterations)"
}

@Serializable
data class EncryptedFile(
    val format: String,
    val version: Int,
    val salt: String,
    val iterations: Int,
    val iv: String,
    val ciphertext: String,
)

sealed interface ReadResult {
    data class Ok(val file: EncryptedFile) : ReadResult
    data class TooNew(val version: Int) : ReadResult
    data object NotABackup : ReadResult
}

/** The backup file of docs/cloud-backup-format.md: PBKDF2 and AES-256-GCM. */
object BackupCrypto {
    private val encoder = Base64.getEncoder()
    private val decoder = Base64.getDecoder()
    private val random = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true }

    private fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)

    fun derive(password: String, salt: ByteArray = randomBytes(16), iterations: Int = DEFAULT_ITERATIONS): BackupKey {
        // NFC: the same umlaut typed on two keyboards must be the same password.
        val spec = PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(), salt, iterations, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return BackupKey(encoder.encodeToString(salt), iterations, encoder.encodeToString(key))
    }

    fun encrypt(text: String, key: BackupKey): String {
        val iv = randomBytes(12)
        val cipher = cipher(Cipher.ENCRYPT_MODE, key.key, iv, key.iterations, key.salt)
        val sealed = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        val file = EncryptedFile(FORMAT, VERSION, key.salt, key.iterations, encoder.encodeToString(iv), encoder.encodeToString(sealed))
        return json.encodeToString(EncryptedFile.serializer(), file)
    }

    fun read(file: String): ReadResult = runCatching {
        val fields = json.parseToJsonElement(file).jsonObject
        if (fields.getValue("format").jsonPrimitive.content != FORMAT) return ReadResult.NotABackup
        val version = fields.getValue("version").jsonPrimitive.int
        if (version > VERSION) return ReadResult.TooNew(version)
        val encrypted = json.decodeFromString(EncryptedFile.serializer(), file)
        if (encrypted.iterations in ITERATIONS) ReadResult.Ok(encrypted) else ReadResult.NotABackup
    }.getOrDefault(ReadResult.NotABackup)

    /** Null: wrong password or damaged file. */
    fun decrypt(file: EncryptedFile, key: BackupKey): String? = try {
        val cipher = cipher(Cipher.DECRYPT_MODE, key.key, decoder.decode(file.iv), file.iterations, file.salt)
        String(cipher.doFinal(decoder.decode(file.ciphertext)), Charsets.UTF_8)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null // not Base64
    }

    /** The head is authenticated too, so it cannot be changed unnoticed. */
    private fun cipher(mode: Int, key: String, iv: ByteArray, iterations: Int, salt: String): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(decoder.decode(key), "AES"), GCMParameterSpec(128, iv))
            updateAAD("$FORMAT:$VERSION:$iterations:$salt".toByteArray(Charsets.UTF_8))
        }
}
