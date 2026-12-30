package com.lelv.timetable.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.io.File
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * v1.0 本机静态数据加密。
 *
 * 设计边界：
 * - 密钥只存在于 Android Keystore（TEE/StrongBox 可用时由系统托管），不落盘、不导出；
 * - 采用 AES-256-GCM，随机 12 字节 IV，密文格式 `enc:v1:<base64url(iv+ciphertext)>`；
 * - 只保护“本机静态数据”，不承诺对抗已 Root/被调试的设备；
 * - 任何解密失败都返回 null，由上层决定降级策略，绝不把异常密文当明文使用。
 */
object CryptoBox {

    private const val KEY_ALIAS = "lelv_timetable_local_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX = "enc:v1:"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val lock = Any()

    fun isSealed(value: String?): Boolean = value?.startsWith(PREFIX) == true

    /** 加密任意 UTF-8 文本；空串保持空串，避免无意义密文。 */
    fun seal(plain: String): String {
        if (plain.isEmpty()) return ""
        if (isSealed(plain)) return plain
        synchronized(lock) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val packed = ByteArray(iv.size + body.size)
            iv.copyInto(packed, 0)
            body.copyInto(packed, iv.size)
            return PREFIX + Base64.encodeToString(packed, Base64.URL_SAFE or Base64.NO_WRAP)
        }
    }

    /** 解密；非本格式或密钥失效返回 null。 */
    fun open(sealed: String?): String? {
        if (sealed.isNullOrEmpty() || !isSealed(sealed)) return null
        return runCatching {
            synchronized(lock) {
                val packed = Base64.decode(sealed.removePrefix(PREFIX), Base64.URL_SAFE or Base64.NO_WRAP)
                if (packed.size <= IV_BYTES) return null
                val iv = packed.copyOfRange(0, IV_BYTES)
                val body = packed.copyOfRange(IV_BYTES, packed.size)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    secretKey(),
                    javax.crypto.spec.GCMParameterSpec(TAG_BITS, iv),
                )
                String(cipher.doFinal(body), Charsets.UTF_8)
            }
        }.getOrNull()
    }

    /** 兼容旧明文：密文解密，明文原样返回；解密失败回退 null。 */
    fun openOrPlain(value: String?): String? {
        if (value.isNullOrEmpty()) return value
        return if (isSealed(value)) open(value) else value
    }

    /** 密文无法解开时返回 null，供上层提示“密钥已失效，请重新填写”。 */
    fun requireOpen(value: String): String? = if (isSealed(value)) open(value) else value

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return generator.generateKey()
    }
}

/**
 * 本地数据健康台账（审计 S-01 / S-02 / S-03）。
 *
 * `SecureFile` 读不出、写不进时都会在这里留一条记录。设置页据此提示用户：
 * 「有 N 个本机数据文件读取失败，原文件已备份」——而不是像以前那样悄悄覆盖成默认值。
 * 只保留最近 50 条，全部是文件路径与时间，不含任何业务内容。
 */
object DataHealth {

    data class Incident(
        val kind: Kind,
        val path: String,
        val at: Long,
        val detail: String,
    ) {
        enum class Kind { DECRYPT_FAILED, WRITE_FAILED, BACKUP_FAILED }
    }

    private const val MAX = 50
    private val lock = Any()
    private val incidents = ArrayDeque<Incident>()

    fun record(kind: Incident.Kind, file: File, detail: String) {
        synchronized(lock) {
            incidents.addLast(Incident(kind, file.absolutePath, System.currentTimeMillis(), detail))
            while (incidents.size > MAX) incidents.removeFirst()
        }
    }

    fun snapshot(): List<Incident> = synchronized(lock) { incidents.toList() }

    /** 最近一次读取/写入失败（用于界面上的一句提示）。 */
    fun latestIncident(): Incident? = synchronized(lock) { incidents.lastOrNull() }

    fun clear() {
        synchronized(lock) { incidents.clear() }
    }
}

/**
 * 整文件加密读写（审计 S-01..S-03 修复）。
 *
 * 旧实现有三个会丢数据的问题：
 * 1. `read()` 把「文件不存在」和「解密失败」都返回 null，上层一律当空文件处理，
 *    下一次保存就用默认值把原密文覆盖掉了；
 * 2. 没有回读校验，加密或磁盘异常时写坏了也看不出来；
 * 3. 写入没有互斥，两个协程同时写同一个文件会互相截断。
 *
 * 现在：
 * - 解密失败先**原样备份**成 `xxx.bak-时间戳`，再返回 null；备份失败则拒绝后续写入；
 * - 写入走「临时文件 + fsync + 回读校验 + rename」，失败返回 false 并记入 [DataHealth]；
 * - 同一路径的读写用对象锁串行化。
 */
internal object SecureFile {

    private const val TAG = "SecureFile"
    private val fileLocks = ConcurrentHashMap<String, Any>()

    /** 备份失败、需要禁止覆盖的文件（绝对路径）。 */
    private val frozen = ConcurrentHashMap<String, Boolean>()

    private fun lockFor(file: File): Any = fileLocks.getOrPut(file.absolutePath) { Any() }

    /** 该文件是否因为无法恢复而被禁止覆盖。 */
    fun isFrozen(file: File): Boolean = frozen.containsKey(file.absolutePath)

    fun read(file: File): String? {
        if (!file.exists()) return null
        synchronized(lockFor(file)) {
            val raw = runCatching { file.readText() }.getOrNull()
            if (raw == null) {
                DataHealth.record(DataHealth.Incident.Kind.WRITE_FAILED, file, "文件存在但读不出来")
                return null
            }
            if (!CryptoBox.isSealed(raw)) {
                // 旧版本明文：照常返回，下次保存会自动加密
                return raw
            }
            val plain = CryptoBox.open(raw)
            if (plain == null) {
                quarantine(file, raw)
                return null
            }
            return plain
        }
    }

    /**
     * 写入并返回是否成功。调用方可以忽略返回值；需要向用户提示的地方再判断。
     */
    fun write(file: File, plaintext: String): Boolean {
        synchronized(lockFor(file)) {
            if (isFrozen(file)) {
                Log.w(TAG, "拒绝覆盖已冻结的文件：${file.name}")
                return false
            }
            val sealed = runCatching { CryptoBox.seal(plaintext) }.getOrElse {
                recordWriteFailure(file, "加密失败：${it.message ?: it.javaClass.simpleName}")
                return false
            }
            val dir = file.parentFile
            if (dir != null && !dir.exists() && !dir.mkdirs()) {
                recordWriteFailure(file, "无法创建目录")
                return false
            }
            val tmp = File(dir, file.name + ".tmp")
            val wrote = runCatching {
                tmp.outputStream().use { out ->
                    out.write(sealed.toByteArray(Charsets.UTF_8))
                    out.flush()
                    // fsync：避免掉电后 rename 成功但内容还是空的
                    (out as? java.io.FileOutputStream)?.fd?.sync()
                }
                true
            }.getOrElse {
                recordWriteFailure(file, "写临时文件失败：${it.message ?: it.javaClass.simpleName}")
                runCatching { tmp.delete() }
                false
            }
            if (!wrote) return false

            // 回读校验：确认临时文件能被解开再替换正式文件（避免写坏）
            val verified = runCatching {
                val check = tmp.readText()
                CryptoBox.isSealed(check) && CryptoBox.open(check) == plaintext
            }.getOrDefault(false)
            if (!verified) {
                recordWriteFailure(file, "写入校验失败（密文无法回读）")
                runCatching { tmp.delete() }
                return false
            }

            val renamed = tmp.renameTo(file)
            if (!renamed) {
                // rename 失败（比如跨卷或占用）：退化为直接覆盖，尽力保住数据
                val fallback = runCatching { file.writeText(sealed) }.isSuccess
                runCatching { tmp.delete() }
                if (!fallback) {
                    recordWriteFailure(file, "替换正式文件失败")
                    return false
                }
            }
            return true
        }
    }

    /**
     * 把解不开的密文原样拷一份备份，保留现场供以后恢复。
     * 备份成功则允许新数据覆盖原文件；备份失败就冻结该文件，宁可暂时不保存也不销毁证据。
     */
    private fun quarantine(file: File, raw: String) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val backup = File(file.parentFile, "${file.name}.bak-$stamp")
        val ok = runCatching {
            backup.outputStream().use { out ->
                out.write(raw.toByteArray(Charsets.UTF_8))
                out.flush()
                (out as? java.io.FileOutputStream)?.fd?.sync()
            }
            true
        }.getOrDefault(false)
        if (ok) {
            DataHealth.record(
                DataHealth.Incident.Kind.DECRYPT_FAILED,
                file,
                "密文无法解开，已备份为 ${backup.name}",
            )
            Log.w(TAG, "读取失败，已备份：${backup.name}")
        } else {
            frozen[file.absolutePath] = true
            DataHealth.record(
                DataHealth.Incident.Kind.BACKUP_FAILED,
                file,
                "密文无法解开且备份失败，已停止写入以保护原文件",
            )
            Log.e(TAG, "读取失败且备份失败，冻结文件：${file.name}")
        }
    }

    private fun recordWriteFailure(file: File, detail: String) {
        DataHealth.record(DataHealth.Incident.Kind.WRITE_FAILED, file, detail)
        Log.w(TAG, "$detail（${file.name}）")
    }
}
