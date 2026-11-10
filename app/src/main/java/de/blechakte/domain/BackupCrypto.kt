package de.blechakte.domain

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Optionale Verschlüsselung des Backups mit Passwort.
 *
 * Format: Kopf (Kennung, Version, Salt, Nonce-Präfix, PBKDF2-Runden), danach Blöcke à 1 MiB,
 * jeder einzeln mit AES-256-GCM verschlüsselt. Die Blocknummer und ein „letzter Block“-Merker
 * fließen als zusätzliche Daten in die Prüfsumme ein, so fallen vertauschte, fehlende oder
 * abgeschnittene Blöcke auf. Blockweise, damit auch große Backups mit vielen Fotos nicht
 * komplett in den Speicher müssen.
 */
object BackupCrypto {
    private val MAGIC = "BLECHAKTE-BACKUP".toByteArray(Charsets.US_ASCII) // 16 Byte
    private const val VERSION: Byte = 1
    private const val CHUNK = 1 shl 20
    private const val ITERATIONS = 210_000
    private const val TAG_BITS = 128

    class WrongPasswordException : IOException("Falsches Passwort oder beschädigte Datei")

    /** Prüft anhand der ersten Bytes, ob eine Datei ein verschlüsseltes Backup ist. */
    fun isEncrypted(header: ByteArray): Boolean =
        header.size >= MAGIC.size && header.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    val headerSize: Int get() = MAGIC.size

    fun encrypt(out: OutputStream, password: CharArray, iterations: Int = ITERATIONS): OutputStream {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val noncePrefix = ByteArray(8).also(random::nextBytes)
        val data = DataOutputStream(out)
        data.write(MAGIC)
        data.writeByte(VERSION.toInt())
        data.write(salt)
        data.write(noncePrefix)
        data.writeInt(iterations)
        return EncryptingStream(data, deriveKey(password, salt, iterations), noncePrefix)
    }

    fun decrypt(input: InputStream, password: CharArray): InputStream {
        val data = DataInputStream(input)
        val magic = ByteArray(MAGIC.size).also(data::readFully)
        if (!magic.contentEquals(MAGIC)) throw IOException("Keine verschlüsselte Blechakte-Sicherung")
        val version = data.readByte()
        if (version != VERSION) throw IOException("Unbekannte Backup-Version $version")
        val salt = ByteArray(16).also(data::readFully)
        val noncePrefix = ByteArray(8).also(data::readFully)
        val iterations = data.readInt()
        if (iterations !in 1..10_000_000) throw IOException("Beschädigter Backup-Kopf")
        return DecryptingStream(data, deriveKey(password, salt, iterations), noncePrefix)
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun nonce(prefix: ByteArray, counter: Int) =
        ByteBuffer.allocate(12).put(prefix).putInt(counter).array()

    private fun aad(counter: Int, last: Boolean) =
        ByteBuffer.allocate(5).putInt(counter).put(if (last) 1 else 0).array()

    private class EncryptingStream(
        private val out: DataOutputStream,
        private val key: SecretKeySpec,
        private val noncePrefix: ByteArray,
    ) : FilterOutputStream(out) {
        private val buffer = ByteArray(CHUNK)
        private var filled = 0
        private var counter = 0
        private var closed = false

        override fun write(b: Int) {
            if (filled == CHUNK) flushChunk(last = false)
            buffer[filled++] = b.toByte()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var offset = off
            var remaining = len
            while (remaining > 0) {
                if (filled == CHUNK) flushChunk(last = false)
                val n = minOf(remaining, CHUNK - filled)
                System.arraycopy(b, offset, buffer, filled, n)
                filled += n
                offset += n
                remaining -= n
            }
        }

        private fun flushChunk(last: Boolean) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(noncePrefix, counter)))
            cipher.updateAAD(aad(counter, last))
            val encrypted = cipher.doFinal(buffer, 0, filled)
            out.writeByte(if (last) 1 else 0)
            out.writeInt(encrypted.size)
            out.write(encrypted)
            counter++
            filled = 0
        }

        override fun flush() = out.flush()

        override fun close() {
            if (closed) return
            closed = true
            flushChunk(last = true)
            out.close()
        }
    }

    private class DecryptingStream(
        private val input: DataInputStream,
        private val key: SecretKeySpec,
        private val noncePrefix: ByteArray,
    ) : InputStream() {
        private var chunk = ByteArray(0)
        private var pos = 0
        private var counter = 0
        private var finished = false

        private fun nextChunk(): Boolean {
            if (finished) return false
            val last = try {
                input.readByte().toInt() == 1
            } catch (e: EOFException) {
                throw IOException("Backup ist unvollständig", e)
            }
            val size = input.readInt()
            if (size !in 16..(CHUNK + 16)) throw IOException("Beschädigter Backup-Block")
            val encrypted = ByteArray(size).also(input::readFully)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(noncePrefix, counter)))
            cipher.updateAAD(aad(counter, last))
            chunk = try {
                cipher.doFinal(encrypted)
            } catch (e: AEADBadTagException) {
                throw WrongPasswordException()
            }
            pos = 0
            counter++
            finished = last
            return true
        }

        override fun read(): Int {
            while (pos >= chunk.size) if (!nextChunk()) return -1
            return chunk[pos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= chunk.size) if (!nextChunk()) return -1
            val n = minOf(len, chunk.size - pos)
            System.arraycopy(chunk, pos, b, off, n)
            pos += n
            return n
        }

        override fun close() = input.close()
    }
}
