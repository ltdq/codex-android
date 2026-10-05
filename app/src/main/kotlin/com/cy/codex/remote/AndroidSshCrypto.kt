@file:Suppress("unused")

package com.cy.codex.remote

import com.jcraft.jsch.KeyPairGenEdDSA
import com.jcraft.jsch.SignatureEdDSA
import com.jcraft.jsch.XDH
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement

/*
 * jsch resolves these by class name, so they stay public with no-arg constructors. Android cannot
 * load the multi-release JAR implementations jsch ships for Java 15+, and Conscrypt rejects
 * EdECPrivateKeySpec/EdECPublicKeySpec outright, so the raw SSH key bytes are wrapped in the fixed
 * PKCS#8 and X.509 prefixes Conscrypt does accept.
 */

class AndroidEd25519Signature : SignatureEdDSA {
    private var signature: Signature? = null

    override fun init() {
        signature = Signature.getInstance("Ed25519")
    }

    override fun setPubKey(y: ByteArray) {
        signature!!.initVerify(ed25519Public(y))
    }

    override fun setPrvKey(bytes: ByteArray) {
        signature!!.initSign(ed25519Private(bytes))
    }

    override fun update(h: ByteArray) = signature!!.update(h)

    override fun sign(): ByteArray = signature!!.sign()

    /** [sig] is the SSH `string algorithm, string signature` blob; a raw signature also passes. */
    override fun verify(sig: ByteArray): Boolean = signature!!.verify(unwrapSignature(sig))
}

class AndroidEd25519KeyPairGen : KeyPairGenEdDSA {
    private var pub: ByteArray? = null
    private var prv: ByteArray? = null

    override fun init(
        name: String,
        keylen: Int,
    ) {
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        pub = pair.public.encoded.copyOfRange(ED25519_SPKI.size, pair.public.encoded.size)
        prv = pair.private.encoded.copyOfRange(ED25519_PKCS8.size, pair.private.encoded.size)
    }

    override fun getPub(): ByteArray = pub!!

    override fun getPrv(): ByteArray = prv!!
}

class AndroidX25519 : XDH {
    private var keylen = 0
    private var privateKey: PrivateKey? = null
    private var publicKey: ByteArray? = null

    override fun init(
        name: String,
        keylen: Int,
    ) {
        this.keylen = keylen
        val pair = KeyPairGenerator.getInstance("X25519").generateKeyPair()
        privateKey = pair.private
        publicKey = pair.public.encoded.copyOfRange(X25519_SPKI.size, pair.public.encoded.size)
    }

    override fun getQ(): ByteArray = publicKey!!

    override fun getSecret(u: ByteArray): ByteArray {
        val peer =
            KeyFactory
                .getInstance("X25519")
                .generatePublic(X509EncodedKeySpec(X25519_SPKI + u))
        return KeyAgreement.getInstance("X25519").run {
            init(privateKey)
            doPhase(peer, true)
            generateSecret()
        }
    }

    override fun validate(u: ByteArray): Boolean = u.size == keylen
}

private fun ed25519Private(seed: ByteArray): PrivateKey =
    KeyFactory
        .getInstance("Ed25519")
        .generatePrivate(PKCS8EncodedKeySpec(ED25519_PKCS8 + seed))

private fun ed25519Public(y: ByteArray) =
    KeyFactory
        .getInstance("Ed25519")
        .generatePublic(X509EncodedKeySpec(ED25519_SPKI + y))

private fun unwrapSignature(blob: ByteArray): ByteArray {
    if (blob.size < 8) return blob
    val nameLength = intAt(blob, 0)
    if (nameLength <= 0 || 4 + nameLength + 4 > blob.size) return blob
    if (String(blob, 4, nameLength, Charsets.US_ASCII) != "ssh-ed25519") return blob
    val signatureOffset = 4 + nameLength
    val signatureLength = intAt(blob, signatureOffset)
    if (signatureLength <= 0 || signatureOffset + 4 + signatureLength > blob.size) return blob
    return blob.copyOfRange(signatureOffset + 4, signatureOffset + 4 + signatureLength)
}

private fun intAt(
    value: ByteArray,
    offset: Int,
): Int =
    ((value[offset].toInt() and 255) shl 24) or
        ((value[offset + 1].toInt() and 255) shl 16) or
        ((value[offset + 2].toInt() and 255) shl 8) or
        (value[offset + 3].toInt() and 255)

// Ed25519 and X25519 private keys are a bare 32-byte seed, and public keys a bare compressed point;
// these are the RFC 8410 wrappers that carry them through the platform key factories.
private val ED25519_PKCS8 =
    byteArrayOf(0x30, 0x2e, 0x02, 0x01, 0x00, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x04, 0x22, 0x04, 0x20)
private val ED25519_SPKI =
    byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00)
private val X25519_SPKI =
    byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x6e, 0x03, 0x21, 0x00)
