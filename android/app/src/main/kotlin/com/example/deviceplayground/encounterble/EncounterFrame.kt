package com.example.deviceplayground.encounterble

import java.security.SecureRandom
import java.util.UUID

/** Legacy advertising の service data。フレームを識別した後に固定長の乱数だけを取り出す。 */
internal object EncounterFrame {
    val service: UUID = UUID.fromString("f158dca7-ae7d-4bb3-92cc-1b2b84ec729a")
    const val version: Byte = 1
    const val tokenBytes = 8

    fun generate(): ByteArray = ByteArray(tokenBytes).also { SecureRandom().nextBytes(it) }

    fun encode(token: ByteArray): ByteArray {
        require(token.size == tokenBytes)
        return byteArrayOf(version) + token
    }

    fun decode(frame: ByteArray?): String? {
        if (frame == null || frame.size != tokenBytes + 1 || frame[0] != version) return null
        return hex(frame.copyOfRange(1, frame.size))
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
