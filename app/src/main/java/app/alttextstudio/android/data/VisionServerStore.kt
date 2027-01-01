package app.alttextstudio.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import app.alttextstudio.android.core.pipeline.VisionServer
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Store the destination and key as one authenticated record outside Android backup. Call on IO. */
class VisionServerStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "vision-server"))
    private val alias = "vision-server-v1"

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key(): SecretKey = keyStore().getKey(alias, null) as? SecretKey ?:
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }

    @Synchronized fun save(server: VisionServer) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        check(cipher.iv.size == 12)
        val record = JSONObject().put("url", server.endpoint.toString())
            .put("model", server.model).put("key", server.token).toString()
        val encrypted = cipher.iv + cipher.doFinal(record.toByteArray())
        val out = file.startWrite()
        try {
            out.write(encrypted)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    @Synchronized fun load(): VisionServer? {
        val bytes = try { file.readFully() } catch (_: java.io.FileNotFoundException) { return null }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        val record = JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
        return VisionServer.create(record.getString("url"), record.getString("model"), record.getString("key"))
    }

    @Synchronized fun forget() {
        file.delete()
        keyStore().deleteEntry(alias)
    }
}
