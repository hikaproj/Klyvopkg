package com.example.pkg

import android.content.Context
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Security
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Date
import java.util.jar.Attributes
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Signs repacked APKs with JAR v1 (MANIFEST.MF, KLYVO.SF, KLYVO.RSA) and
 * APK Signature Scheme v2 (APK Signing Block) using an on-device generated RSA-2048 key.
 */
class ApkSignerEngine(private val context: Context) {
    private val keyDir = File(context.filesDir, "signing_keys").apply { mkdirs() }
    private val privFile = File(keyDir, "klyvopkg_rsa.pk8")
    private val certFile = File(keyDir, "klyvopkg_cert.der")

    init {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    data class KeyMaterial(
        val privateKey: PrivateKey,
        val certificate: X509Certificate,
        val sha256Hex: String
    )

    fun getOrCreateKeyMaterial(): KeyMaterial {
        if (privFile.exists() && certFile.exists()) {
            try {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val cf = CertificateFactory.getInstance("X.509")
                val cert = certFile.inputStream().use { cf.generateCertificate(it) as X509Certificate }
                return KeyMaterial(priv, cert, sha256Hex(cert.encoded))
            } catch (_: Exception) {
            }
        }
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val now = System.currentTimeMillis()
        val start = Date(now - 86_400_000L)
        val end = Date(now + 25L * 365 * 86_400_000L)
        val subject = X500Name("CN=Klyvopkg Local Signer, O=Hikaproj, C=JP")
        val builder = JcaX509v3CertificateBuilder(
            subject,
            BigInteger.valueOf(now),
            start,
            end,
            subject,
            kp.public
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
        val certHolder = builder.build(signer)
        val cert = JcaX509CertificateConverter().getCertificate(certHolder)

        privFile.writeBytes(kp.private.encoded)
        certFile.writeBytes(cert.encoded)
        return KeyMaterial(kp.private, cert, sha256Hex(cert.encoded))
    }

    fun signApk(inputApk: File, outputApk: File) {
        val mat = getOrCreateKeyMaterial()
        val tempV1 = File(outputApk.parentFile, "${outputApk.name}.v1.tmp")
        writeV1SignedZip(inputApk, tempV1, mat)
        appendV2SignatureBlock(tempV1, outputApk, mat)
        tempV1.delete()
    }

    private fun writeV1SignedZip(inputApk: File, outputApk: File, mat: KeyMaterial) {
        val manifest = Manifest()
        val mainAttrs = manifest.mainAttributes
        mainAttrs[Attributes.Name.MANIFEST_VERSION] = "1.0"
        mainAttrs.putValue("Created-By", "Klyvopkg Signer (Hikaproj)")

        val entryDigests = linkedMapOf<String, String>()
        ZipFile(inputApk).use { zf ->
            ZipOutputStream(outputApk.outputStream().buffered()).use { zos ->
                val entries = zf.entries().toList()
                for (entry in entries) {
                    if (entry.isDirectory) continue
                    val name = entry.name
                    if (name.startsWith("META-INF/") && (name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC") || name == "META-INF/MANIFEST.MF")) {
                        continue
                    }
                    val bytes = zf.getInputStream(entry).readBytes()
                    val sha = MessageDigest.getInstance("SHA-256").digest(bytes)
                    val b64 = Base64.getEncoder().encodeToString(sha)
                    entryDigests[name] = b64

                    val outEntry = ZipEntry(name).apply {
                        if (entry.method == ZipEntry.STORED) {
                            method = ZipEntry.STORED
                            size = bytes.size.toLong()
                            compressedSize = bytes.size.toLong()
                            crc = entry.crc
                        }
                    }
                    zos.putNextEntry(outEntry)
                    zos.write(bytes)
                    zos.closeEntry()
                }

                entryDigests.forEach { (name, digest) ->
                    val attrs = Attributes()
                    attrs.putValue("SHA-256-Digest", digest)
                    manifest.entries[name] = attrs
                }

                val mfBytes = ByteArrayOutputStream().also { manifest.write(it) }.toByteArray()
                zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                zos.write(mfBytes)
                zos.closeEntry()

                val sfBuilder = StringBuilder()
                sfBuilder.append("Signature-Version: 1.0\r\n")
                sfBuilder.append("Created-By: Klyvopkg Signer\r\n")
                val mfDigest = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(mfBytes)
                )
                sfBuilder.append("SHA-256-Digest-Manifest: ").append(mfDigest).append("\r\n")
                sfBuilder.append("X-Android-APK-Signed: 2\r\n\r\n")

                entryDigests.forEach { (name, _) ->
                    val section = "Name: $name\r\nSHA-256-Digest: ${entryDigests[name]}\r\n\r\n"
                    val secDigest = Base64.getEncoder().encodeToString(
                        MessageDigest.getInstance("SHA-256").digest(section.toByteArray(Charsets.UTF_8))
                    )
                    sfBuilder.append("Name: ").append(name).append("\r\n")
                    sfBuilder.append("SHA-256-Digest: ").append(secDigest).append("\r\n\r\n")
                }
                val sfBytes = sfBuilder.toString().toByteArray(Charsets.UTF_8)
                zos.putNextEntry(ZipEntry("META-INF/KLYVO.SF"))
                zos.write(sfBytes)
                zos.closeEntry()

                val gen = CMSSignedDataGenerator()
                val signerInfo = JcaSignerInfoGeneratorBuilder(
                    JcaDigestCalculatorProviderBuilder().build()
                ).build(JcaContentSignerBuilder("SHA256withRSA").build(mat.privateKey), mat.certificate)
                gen.addSignerInfoGenerator(signerInfo)
                val cms = gen.generate(CMSProcessableByteArray(sfBytes), false)
                zos.putNextEntry(ZipEntry("META-INF/KLYVO.RSA"))
                zos.write(cms.encoded)
                zos.closeEntry()
            }
        }
    }

    /**
     * Inserts an APK Signature Scheme v2 Signing Block right before the Central Directory.
     */
    private fun appendV2SignatureBlock(v1Apk: File, outApk: File, mat: KeyMaterial) {
        val raw = v1Apk.readBytes()
        val eocdOffset = findEocdOffset(raw)
        if (eocdOffset < 0) {
            outApk.writeBytes(raw)
            return
        }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val cdSize = buf.getInt(eocdOffset + 12)
        val cdOffset = buf.getInt(eocdOffset + 16)
        if (cdOffset < 0 || cdOffset + cdSize > eocdOffset) {
            outApk.writeBytes(raw)
            return
        }

        val contents = raw.copyOfRange(0, cdOffset)
        val centralDir = raw.copyOfRange(cdOffset, eocdOffset)
        val eocd = raw.copyOfRange(eocdOffset, raw.size)

        // Compute APK Signing Scheme v2 1MB chunked SHA-256 digest over contents + centralDir + eocd (with cdOffset patched to cdOffset, wait - v2 patches eocd cdOffset to original cdOffset!)
        val contentDigest = computeV2ContentDigest(contents, centralDir, eocd)
        val v2SchemePair = buildV2SchemePair(contentDigest, mat)
        val sigBlock = wrapApkSigningBlock(0x7109871a, v2SchemePair)

        // Update EOCD central directory offset by sigBlock.size
        val patchedEocd = eocd.copyOf()
        ByteBuffer.wrap(patchedEocd).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(16, cdOffset + sigBlock.size)

        RandomAccessFile(outApk, "rw").use { raf ->
            raf.setLength(0)
            raf.write(contents)
            raf.write(sigBlock)
            raf.write(centralDir)
            raf.write(patchedEocd)
        }
    }

    private fun computeV2ContentDigest(contents: ByteArray, cd: ByteArray, eocd: ByteArray): ByteArray {
        val chunkDigests = mutableListOf<ByteArray>()
        for (section in listOf(contents, cd, eocd)) {
            var offset = 0
            while (offset < section.size) {
                val len = minOf(1024 * 1024, section.size - offset)
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xa5.toByte())
                md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(len).array())
                md.update(section, offset, len)
                chunkDigests.add(md.digest())
                offset += len
            }
        }
        val topMd = MessageDigest.getInstance("SHA-256")
        topMd.update(0x5a.toByte())
        topMd.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(chunkDigests.size).array())
        chunkDigests.forEach { topMd.update(it) }
        return topMd.digest()
    }

    private fun buildV2SchemePair(contentDigest: ByteArray, mat: KeyMaterial): ByteArray {
        val sigAlgId = 0x0103 // RSASSA-PKCS1-v1_5 with SHA-256
        val pubKeyBytes = KeyFactory.getInstance("RSA")
            .getKeySpec(mat.certificate.publicKey, X509EncodedKeySpec::class.java).encoded
        val certBytes = mat.certificate.encoded

        val digestEntry = lengthPrefixed(
            ByteBuffer.allocate(4 + 4 + contentDigest.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(sigAlgId)
                putInt(contentDigest.size)
                put(contentDigest)
            }.array()
        )
        val digestsSeq = lengthPrefixed(digestEntry)
        val certsSeq = lengthPrefixed(lengthPrefixed(certBytes))
        val attrsSeq = ByteArray(0)

        val signedData = ByteArrayOutputStream().apply {
            write(digestsSeq)
            write(certsSeq)
            write(int32LE(attrsSeq.size))
            write(attrsSeq)
        }.toByteArray()

        val sig = Signature.getInstance("SHA256withRSA").run {
            initSign(mat.privateKey)
            update(signedData)
            sign()
        }

        val sigEntry = lengthPrefixed(
            ByteBuffer.allocate(4 + 4 + sig.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(sigAlgId)
                putInt(sig.size)
                put(sig)
            }.array()
        )

        val signerBlock = ByteArrayOutputStream().apply {
            write(lengthPrefixed(signedData))
            write(lengthPrefixed(sigEntry))
            write(lengthPrefixed(pubKeyBytes))
        }.toByteArray()

        return lengthPrefixed(lengthPrefixed(signerBlock))
    }

    private fun wrapApkSigningBlock(id: Int, value: ByteArray): ByteArray {
        val pairLen = 4L + value.size
        val pairPayload = ByteBuffer.allocate(8 + 4 + value.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putLong(pairLen)
            putInt(id)
            put(value)
        }.array()
        val blockSizeField = 8L + pairPayload.size + 8L + 16L
        val total = 8 + blockSizeField.toInt()
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putLong(blockSizeField)
            put(pairPayload)
            putLong(blockSizeField)
            put("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
        }.array()
    }

    private fun lengthPrefixed(data: ByteArray): ByteArray =
        ByteBuffer.allocate(4 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(data.size).put(data).array()

    private fun int32LE(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun findEocdOffset(bytes: ByteArray): Int {
        val minOffset = maxOf(0, bytes.size - 65557)
        for (i in (bytes.size - 22) downTo minOffset) {
            if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4b.toByte() &&
                bytes[i + 2] == 0x05.toByte() && bytes[i + 3] == 0x06.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    companion object {
        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString(":") { "%02X".format(it) }
    }
}
