package com.phonemouse.core

import java.io.DataInputStream
import java.io.EOFException
import java.io.OutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

const val MOUSE_PORT = 47813

/** What the phone can ask the Mac to do. Byte layouts are in PROTOCOL.md. */
sealed class Command {
    abstract fun bytes(): ByteArray

    object Ping : Command() { override fun bytes() = byteArrayOf(1) }
    data class Name(val name: String) : Command() { override fun bytes() = byteArrayOf(2) + name.toByteArray() }
    data class Move(val dx: Float, val dy: Float) : Command() { override fun bytes() = floats(0x10, dx, dy) }
    data class Button(val right: Boolean, val down: Boolean, val clicks: Int) : Command() {
        override fun bytes() = byteArrayOf(0x11, if (right) 1 else 0, if (down) 1 else 0, clicks.toByte())
    }
    data class Scroll(val dx: Float, val dy: Float) : Command() { override fun bytes() = floats(0x12, dx, dy) }
    data class Type(val deletes: Int, val text: String) : Command() {
        override fun bytes() = byteArrayOf(0x13, (deletes shr 8).toByte(), deletes.toByte()) + text.toByteArray()
    }
    data class Press(val key: Key, val mods: Int = 0) : Command() { override fun bytes() = byteArrayOf(0x14, key.code.toByte(), mods.toByte()) }
    data class Do(val action: Action) : Command() { override fun bytes() = byteArrayOf(0x15, action.code.toByte()) }
    data class Zoom(val steps: Int) : Command() { override fun bytes() = byteArrayOf(0x16, steps.toByte()) }
    data class Clip(val text: String) : Command() { override fun bytes() = byteArrayOf(0x17) + text.toByteArray() }
    object GetClip : Command() { override fun bytes() = byteArrayOf(0x18) }
    data class Settings(val speed: Int, val tap: Boolean, val natural: Boolean) : Command() {
        override fun bytes() = byteArrayOf(0x20, speed.toByte(), ((if (tap) 1 else 0) or (if (natural) 2 else 0)).toByte())
    }

    protected fun floats(type: Int, a: Float, b: Float): ByteArray =
        ByteBuffer.allocate(9).put(type.toByte()).putFloat(a).putFloat(b).array()
}

enum class Key(val code: Int) { C(1), V(2), Z(3), Tab(4), Escape(5), Space(6), Delete(7), Return(8) }
enum class Action(val code: Int) { MissionControl(1), Desktop(2), Search(3), NextSpace(4), PreviousSpace(5) }
const val CMD = 1

fun writeFrame(out: OutputStream, body: ByteArray) {
    require(body.size in 1..65535)
    out.write(byteArrayOf((body.size shr 8).toByte(), body.size.toByte()) + body)
    out.flush()
}

fun readFrame(input: DataInputStream): ByteArray {
    val size = input.readUnsignedShort()
    if (size == 0) throw EOFException("empty frame")
    return ByteArray(size).also { input.readFully(it) }
}

object Crypto {
    private val random = SecureRandom()
    private val curve: ECParameterSpec = AlgorithmParameters.getInstance("EC").run {
        init(ECGenParameterSpec("secp256r1")); getParameterSpec(ECParameterSpec::class.java)
    }

    fun random(n: Int) = ByteArray(n).also { random.nextBytes(it) }
    fun newKey(): KeyPair = KeyPairGenerator.getInstance("EC").run { initialize(ECGenParameterSpec("secp256r1"), random); generateKeyPair() }

    fun encode(key: KeyPair): ByteArray {
        val w = (key.public as ECPublicKey).w
        return byteArrayOf(4) + fixed(w.affineX) + fixed(w.affineY)
    }

    private fun fixed(n: BigInteger): ByteArray {
        val raw = n.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        return ByteArray(32 - raw.size) + raw
    }

    fun shared(mine: KeyPair, theirs: ByteArray): ByteArray {
        require(theirs.size == 65 && theirs[0] == 4.toByte()) { "bad public key" }
        val x = BigInteger(1, theirs.copyOfRange(1, 33)); val y = BigInteger(1, theirs.copyOfRange(33, 65))
        val p = (curve.curve.field as ECFieldFp).p
        // A point that isn't on the curve could leak the private key.
        require(x < p && y < p && y.multiply(y).mod(p) == x.pow(3).add(curve.curve.a.multiply(x)).add(curve.curve.b).mod(p)) { "bad public key" }
        val pub = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), curve))
        return KeyAgreement.getInstance("ECDH").run { init(mine.private); doPhase(pub, true); generateSecret() }
    }

    fun sha256(vararg parts: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run { parts.forEach { update(it) }; digest() }
    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); parts.forEach { update(it) }; doFinal() }

    fun hkdf(secret: ByteArray, salt: ByteArray, info: String, size: Int): ByteArray {
        val prk = hmac(salt, secret)
        var block = ByteArray(0); var out = ByteArray(0); var i = 1
        while (out.size < size) { block = hmac(prk, block, info.toByteArray(), byteArrayOf(i.toByte())); out += block; i++ }
        return out.copyOf(size)
    }

    fun pairKey(shared: ByteArray, t: ByteArray) = hkdf(shared, t, "phone-mouse v1 pair", 32)
    fun sessionKeys(shared: ByteArray, pairKey: ByteArray, t: ByteArray) = hkdf(shared + pairKey, t, "phone-mouse v1 session", 64)
    fun proof(nonce: ByteArray, who: String, t: ByteArray, code: String) = hmac(nonce, who.toByteArray(), t, code.toByteArray())
    fun same(a: ByteArray, b: ByteArray) = MessageDigest.isEqual(a, b)
}

/** One direction of the encrypted link. The counter makes every nonce new and stops replays. */
class Sealer(key: ByteArray, private val mode: Int) {
    private val key = SecretKeySpec(key, "AES")
    private var counter = 0L
    fun run(data: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(mode, key, GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(0).putLong(counter++).array()))
        doFinal(data)
    }
}
