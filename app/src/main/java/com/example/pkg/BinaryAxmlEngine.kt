package com.example.pkg

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin Android Binary XML (AXML / ResXMLTree) Parser & Rewriter.
 * Parses package, versionCode, versionName, label, minSdk, targetSdk, appCategory,
 * debuggable, allowBackup, testOnly, permissions, and components, and can rebuild
 * valid binary AXML with modified string pool entries and integer/boolean attributes.
 */
object BinaryAxmlEngine {
    private const val CHUNK_AXML_FILE = 0x0003
    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_RESOURCE_IDS = 0x0180
    private const val CHUNK_START_NAMESPACE = 0x0100
    private const val CHUNK_END_NAMESPACE = 0x0101
    private const val CHUNK_START_ELEMENT = 0x0102
    private const val CHUNK_END_ELEMENT = 0x0103
    private const val CHUNK_CDATA = 0x0104

    private const val TYPE_NULL = 0x00
    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12

    // Standard Android Framework Attribute Resource IDs
    private const val ATTR_NAME = 0x01010003
    private const val ATTR_LABEL = 0x01010001
    private const val ATTR_DEBUGGABLE = 0x0101000f
    private const val ATTR_MIN_SDK = 0x0101020c
    private const val ATTR_VERSION_CODE = 0x0101021b
    private const val ATTR_VERSION_NAME = 0x0101021c
    private const val ATTR_TARGET_SDK = 0x01010270
    private const val ATTR_TEST_ONLY = 0x01010272
    private const val ATTR_ALLOW_BACKUP = 0x01010280
    private const val ATTR_VALUE = 0x01010024
    private const val ATTR_APP_CATEGORY = 0x0101054e

    data class AxmlMetadata(
        val packageName: String = "",
        val versionCode: Long = 1L,
        val versionName: String = "1.0",
        val label: String = "",
        val minSdk: Int = 21,
        val targetSdk: Int = 34,
        val appCategory: Int = -1,
        val debuggable: Boolean = false,
        val allowBackup: Boolean = true,
        val testOnly: Boolean = false,
        val permissions: List<String> = emptyList(),
        val activities: List<String> = emptyList(),
        val services: List<String> = emptyList(),
        val receivers: List<String> = emptyList(),
        val providers: List<String> = emptyList(),
        val metaData: Map<String, String> = emptyMap()
    )

    private data class AttrRecord(
        val nsIdx: Int,
        val nameIdx: Int,
        var rawValueIdx: Int,
        var valueType: Int,
        var valueData: Int,
        val resId: Int
    )

    private data class ElementNode(
        val line: Int,
        val commentIdx: Int,
        val nsIdx: Int,
        val nameIdx: Int,
        val idAttrIdx: Short,
        val classAttrIdx: Short,
        val styleAttrIdx: Short,
        val attrs: MutableList<AttrRecord>,
        val tagName: String
    )

    private sealed class XmlChunk {
        data class StartNs(val line: Int, val commentIdx: Int, val prefixIdx: Int, val uriIdx: Int) : XmlChunk()
        data class EndNs(val line: Int, val commentIdx: Int, val prefixIdx: Int, val uriIdx: Int) : XmlChunk()
        data class StartEl(val node: ElementNode) : XmlChunk()
        data class EndEl(val line: Int, val commentIdx: Int, val nsIdx: Int, val nameIdx: Int) : XmlChunk()
        data class Cdata(val line: Int, val commentIdx: Int, val dataIdx: Int, val typedType: Int, val typedData: Int) : XmlChunk()
    }

    fun parse(bytes: ByteArray): AxmlMetadata {
        if (bytes.size < 16) return AxmlMetadata()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.getShort(0).toInt() and 0xFFFF
        if (fileType != CHUNK_AXML_FILE) return AxmlMetadata()

        var pos = buf.getShort(2).toInt() and 0xFFFF
        var strings = mutableListOf<String>()
        var resIds = intArrayOf()

        var pkg = ""
        var verCode = 1L
        var verName = "1.0"
        var label = ""
        var minSdk = 21
        var targetSdk = 34
        var appCategory = -1
        var debuggable = false
        var allowBackup = true
        var testOnly = false
        val permissions = mutableListOf<String>()
        val activities = mutableListOf<String>()
        val services = mutableListOf<String>()
        val receivers = mutableListOf<String>()
        val providers = mutableListOf<String>()
        val metaData = linkedMapOf<String, String>()

        while (pos + 8 <= bytes.size) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val headerSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > bytes.size) break

            when (chunkType) {
                CHUNK_STRING_POOL -> {
                    strings = parseStringPool(bytes, pos).toMutableList()
                }
                CHUNK_RESOURCE_IDS -> {
                    val count = (chunkSize - headerSize) / 4
                    resIds = IntArray(count) { idx ->
                        buf.getInt(pos + headerSize + idx * 4)
                    }
                }
                CHUNK_START_ELEMENT -> {
                    if (pos + 36 <= bytes.size) {
                        val nameIdx = buf.getInt(pos + 20)
                        val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                        val attrSize = (buf.getShort(pos + 26).toInt() and 0xFFFF).coerceAtLeast(20)
                        val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                        val tagName = strings.getOrNull(nameIdx) ?: ""
                        val attrsBase = pos + 16 + attrStart

                        var compName = ""
                        var metaName = ""
                        var metaVal = ""

                        for (i in 0 until attrCount) {
                            val ap = attrsBase + i * attrSize
                            if (ap + 20 > bytes.size) break
                            val aNameIdx = buf.getInt(ap + 4)
                            val aRawIdx = buf.getInt(ap + 8)
                            val aType = (buf.get(ap + 15).toInt() and 0xFF)
                            val aData = buf.getInt(ap + 16)
                            val aName = strings.getOrNull(aNameIdx) ?: ""
                            val resId = if (aNameIdx in resIds.indices) resIds[aNameIdx] else 0

                            fun strVal(): String = when {
                                aRawIdx in strings.indices -> strings[aRawIdx]
                                aType == TYPE_STRING && aData in strings.indices -> strings[aData]
                                else -> ""
                            }

                            when (tagName) {
                                "manifest" -> when {
                                    aName == "package" -> pkg = strVal()
                                    resId == ATTR_VERSION_CODE || aName == "versionCode" -> {
                                        if (aType == TYPE_INT_DEC || aType == TYPE_INT_HEX) verCode = aData.toLong()
                                    }
                                    resId == ATTR_VERSION_NAME || aName == "versionName" -> verName = strVal().ifEmpty { verName }
                                }
                                "uses-sdk" -> when {
                                    resId == ATTR_MIN_SDK || aName == "minSdkVersion" -> {
                                        if (aType == TYPE_INT_DEC || aType == TYPE_INT_HEX) minSdk = aData
                                    }
                                    resId == ATTR_TARGET_SDK || aName == "targetSdkVersion" -> {
                                        if (aType == TYPE_INT_DEC || aType == TYPE_INT_HEX) targetSdk = aData
                                    }
                                }
                                "application" -> when {
                                    resId == ATTR_LABEL || aName == "label" -> {
                                        val s = strVal()
                                        if (s.isNotEmpty()) label = s
                                    }
                                    resId == ATTR_APP_CATEGORY || aName == "appCategory" -> {
                                        if (aType == TYPE_INT_DEC || aType == TYPE_INT_HEX) appCategory = aData
                                    }
                                    resId == ATTR_DEBUGGABLE || aName == "debuggable" -> debuggable = aData != 0
                                    resId == ATTR_ALLOW_BACKUP || aName == "allowBackup" -> allowBackup = aData != 0
                                    resId == ATTR_TEST_ONLY || aName == "testOnly" -> testOnly = aData != 0
                                }
                                "uses-permission", "uses-permission-sdk-23" -> {
                                    if (resId == ATTR_NAME || aName == "name") {
                                        val p = strVal()
                                        if (p.isNotEmpty()) permissions.add(p)
                                    }
                                }
                                "activity", "activity-alias", "service", "receiver", "provider" -> {
                                    if (resId == ATTR_NAME || aName == "name") compName = strVal()
                                }
                                "meta-data" -> {
                                    if (resId == ATTR_NAME || aName == "name") metaName = strVal()
                                    if (resId == ATTR_VALUE || aName == "value") {
                                        metaVal = strVal().ifEmpty { aData.toString() }
                                    }
                                }
                            }
                        }

                        when (tagName) {
                            "activity", "activity-alias" -> if (compName.isNotEmpty()) activities.add(compName)
                            "service" -> if (compName.isNotEmpty()) services.add(compName)
                            "receiver" -> if (compName.isNotEmpty()) receivers.add(compName)
                            "provider" -> if (compName.isNotEmpty()) providers.add(compName)
                            "meta-data" -> if (metaName.isNotEmpty()) metaData[metaName] = metaVal
                        }
                    }
                }
            }
            pos += chunkSize
        }

        return AxmlMetadata(
            packageName = pkg,
            versionCode = verCode,
            versionName = verName,
            label = label,
            minSdk = minSdk,
            targetSdk = targetSdk,
            appCategory = appCategory,
            debuggable = debuggable,
            allowBackup = allowBackup,
            testOnly = testOnly,
            permissions = permissions.distinct(),
            activities = activities.distinct(),
            services = services.distinct(),
            receivers = receivers.distinct(),
            providers = providers.distinct(),
            metaData = metaData
        )
    }

    /**
     * Rebuilds the binary AndroidManifest.xml with modified metadata, permissions, and appCategory.
     */
    fun rewrite(bytes: ByteArray, edit: ManifestEditRequest): ByteArray {
        if (bytes.size < 16) return bytes
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if ((buf.getShort(0).toInt() and 0xFFFF) != CHUNK_AXML_FILE) return bytes

        var pos = buf.getShort(2).toInt() and 0xFFFF
        val strings = mutableListOf<String>()
        var stringPoolFlags = 0
        val resIds = mutableListOf<Int>()
        val chunks = mutableListOf<XmlChunk>()

        while (pos + 8 <= bytes.size) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val headerSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > bytes.size) break

            when (chunkType) {
                CHUNK_STRING_POOL -> {
                    stringPoolFlags = buf.getInt(pos + 16)
                    strings.addAll(parseStringPool(bytes, pos))
                }
                CHUNK_RESOURCE_IDS -> {
                    val count = (chunkSize - headerSize) / 4
                    for (i in 0 until count) resIds.add(buf.getInt(pos + headerSize + i * 4))
                }
                CHUNK_START_NAMESPACE -> {
                    chunks.add(
                        XmlChunk.StartNs(
                            line = buf.getInt(pos + 8),
                            commentIdx = buf.getInt(pos + 12),
                            prefixIdx = buf.getInt(pos + 16),
                            uriIdx = buf.getInt(pos + 20)
                        )
                    )
                }
                CHUNK_END_NAMESPACE -> {
                    chunks.add(
                        XmlChunk.EndNs(
                            line = buf.getInt(pos + 8),
                            commentIdx = buf.getInt(pos + 12),
                            prefixIdx = buf.getInt(pos + 16),
                            uriIdx = buf.getInt(pos + 20)
                        )
                    )
                }
                CHUNK_START_ELEMENT -> {
                    val line = buf.getInt(pos + 8)
                    val commentIdx = buf.getInt(pos + 12)
                    val nsIdx = buf.getInt(pos + 16)
                    val nameIdx = buf.getInt(pos + 20)
                    val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                    val attrSize = (buf.getShort(pos + 26).toInt() and 0xFFFF).coerceAtLeast(20)
                    val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                    val idIdx = buf.getShort(pos + 30)
                    val classIdx = buf.getShort(pos + 32)
                    val styleIdx = buf.getShort(pos + 34)
                    val attrs = mutableListOf<AttrRecord>()
                    val attrsBase = pos + 16 + attrStart
                    for (i in 0 until attrCount) {
                        val ap = attrsBase + i * attrSize
                        if (ap + 20 > bytes.size) break
                        val aNsIdx = buf.getInt(ap)
                        val aNameIdx = buf.getInt(ap + 4)
                        val aRawIdx = buf.getInt(ap + 8)
                        val aType = buf.get(ap + 15).toInt() and 0xFF
                        val aData = buf.getInt(ap + 16)
                        val rId = if (aNameIdx in resIds.indices) resIds[aNameIdx] else 0
                        attrs.add(AttrRecord(aNsIdx, aNameIdx, aRawIdx, aType, aData, rId))
                    }
                    chunks.add(
                        XmlChunk.StartEl(
                            ElementNode(
                                line = line,
                                commentIdx = commentIdx,
                                nsIdx = nsIdx,
                                nameIdx = nameIdx,
                                idAttrIdx = idIdx,
                                classAttrIdx = classIdx,
                                styleAttrIdx = styleIdx,
                                attrs = attrs,
                                tagName = strings.getOrNull(nameIdx) ?: ""
                            )
                        )
                    )
                }
                CHUNK_END_ELEMENT -> {
                    chunks.add(
                        XmlChunk.EndEl(
                            line = buf.getInt(pos + 8),
                            commentIdx = buf.getInt(pos + 12),
                            nsIdx = buf.getInt(pos + 16),
                            nameIdx = buf.getInt(pos + 20)
                        )
                    )
                }
                CHUNK_CDATA -> {
                    chunks.add(
                        XmlChunk.Cdata(
                            line = buf.getInt(pos + 8),
                            commentIdx = buf.getInt(pos + 12),
                            dataIdx = buf.getInt(pos + 16),
                            typedType = buf.get(pos + 23).toInt() and 0xFF,
                            typedData = buf.getInt(pos + 24)
                        )
                    )
                }
            }
            pos += chunkSize
        }

        // Helper to append new string safely after resourceId range
        fun internString(text: String): Int {
            val existing = strings.indexOf(text)
            if (existing >= resIds.size && existing >= 0) return existing
            // Also reuse if it's not colliding with resource ID slots when used for values
            strings.add(text)
            return strings.lastIndex
        }

        fun ensureAttrName(attrName: String, resId: Int): Int {
            val byRes = resIds.indexOf(resId)
            if (byRes >= 0 && byRes < strings.size) return byRes
            // Insert before non-resource strings? Keep resIds aligned with strings[0..resIds.lastIndex]
            val idx = resIds.size
            strings.add(idx, attrName)
            resIds.add(idx, resId)
            // Shift all string indices >= idx in existing chunks!
            fun shift(v: Int): Int = if (v >= idx) v + 1 else v
            for (i in chunks.indices) {
                when (val c = chunks[i]) {
                    is XmlChunk.StartNs -> chunks[i] = c.copy(commentIdx = shift(c.commentIdx), prefixIdx = shift(c.prefixIdx), uriIdx = shift(c.uriIdx))
                    is XmlChunk.EndNs -> chunks[i] = c.copy(commentIdx = shift(c.commentIdx), prefixIdx = shift(c.prefixIdx), uriIdx = shift(c.uriIdx))
                    is XmlChunk.EndEl -> chunks[i] = c.copy(commentIdx = shift(c.commentIdx), nsIdx = shift(c.nsIdx), nameIdx = shift(c.nameIdx))
                    is XmlChunk.Cdata -> chunks[i] = c.copy(commentIdx = shift(c.commentIdx), dataIdx = shift(c.dataIdx))
                    is XmlChunk.StartEl -> {
                        val n = c.node
                        n.attrs.forEach { a ->
                            if (a.nsIdx >= idx) { /* handled via copy below */ }
                        }
                        val shiftedAttrs = n.attrs.map { a ->
                            AttrRecord(
                                nsIdx = shift(a.nsIdx),
                                nameIdx = shift(a.nameIdx),
                                rawValueIdx = shift(a.rawValueIdx),
                                valueType = a.valueType,
                                valueData = if (a.valueType == TYPE_STRING) shift(a.valueData) else a.valueData,
                                resId = a.resId
                            )
                        }.toMutableList()
                        chunks[i] = XmlChunk.StartEl(
                            n.copy(
                                commentIdx = shift(n.commentIdx),
                                nsIdx = shift(n.nsIdx),
                                nameIdx = shift(n.nameIdx),
                                attrs = shiftedAttrs
                            )
                        )
                    }
                }
            }
            return idx
        }

        val androidNsIdx = strings.indexOf("http://schemas.android.com/apk/res/android")

        // Ensure framework attribute slots exist if we're setting them
        val appCategoryAttrIdx = ensureAttrName("appCategory", ATTR_APP_CATEGORY)
        val debuggableAttrIdx = ensureAttrName("debuggable", ATTR_DEBUGGABLE)
        val allowBackupAttrIdx = ensureAttrName("allowBackup", ATTR_ALLOW_BACKUP)
        val testOnlyAttrIdx = ensureAttrName("testOnly", ATTR_TEST_ONLY)
        val nameAttrIdx = ensureAttrName("name", ATTR_NAME)
        val valueAttrIdx = ensureAttrName("value", ATTR_VALUE)

        // Remove uses-permission elements marked for deletion
        val removeSet = edit.removePermissions.toSet()
        if (removeSet.isNotEmpty()) {
            val filtered = mutableListOf<XmlChunk>()
            var skipNextEndEl = false
            for (c in chunks) {
                if (skipNextEndEl && c is XmlChunk.EndEl) {
                    skipNextEndEl = false
                    continue
                }
                if (c is XmlChunk.StartEl && (c.node.tagName == "uses-permission" || c.node.tagName == "uses-permission-sdk-23")) {
                    val pName = c.node.attrs.firstOrNull { it.resId == ATTR_NAME || strings.getOrNull(it.nameIdx) == "name" }
                        ?.let { a -> strings.getOrNull(a.rawValueIdx) ?: strings.getOrNull(a.valueData) }
                    if (pName != null && pName in removeSet) {
                        skipNextEndEl = true
                        continue
                    }
                }
                filtered.add(c)
            }
            chunks.clear()
            chunks.addAll(filtered)
        }

        // Apply edits to manifest / uses-sdk / application nodes
        var applicationChunkIndex = -1
        for (i in chunks.indices) {
            val c = chunks[i] as? XmlChunk.StartEl ?: continue
            val node = c.node
            when (node.tagName) {
                "manifest" -> {
                    if (edit.packageName.isNotBlank()) {
                        val pkgStrIdx = internString(edit.packageName)
                        val attr = node.attrs.firstOrNull { strings.getOrNull(it.nameIdx) == "package" }
                        if (attr != null) {
                            attr.rawValueIdx = pkgStrIdx
                            attr.valueType = TYPE_STRING
                            attr.valueData = pkgStrIdx
                        }
                    }
                    val verCodeAttr = node.attrs.firstOrNull { it.resId == ATTR_VERSION_CODE || strings.getOrNull(it.nameIdx) == "versionCode" }
                    if (verCodeAttr != null) {
                        verCodeAttr.rawValueIdx = -1
                        verCodeAttr.valueType = TYPE_INT_DEC
                        verCodeAttr.valueData = edit.versionCode.toInt()
                    }
                    if (edit.versionName.isNotBlank()) {
                        val vnIdx = internString(edit.versionName)
                        val vnAttr = node.attrs.firstOrNull { it.resId == ATTR_VERSION_NAME || strings.getOrNull(it.nameIdx) == "versionName" }
                        if (vnAttr != null) {
                            vnAttr.rawValueIdx = vnIdx
                            vnAttr.valueType = TYPE_STRING
                            vnAttr.valueData = vnIdx
                        }
                    }
                }
                "uses-sdk" -> {
                    val minAttr = node.attrs.firstOrNull { it.resId == ATTR_MIN_SDK || strings.getOrNull(it.nameIdx) == "minSdkVersion" }
                    if (minAttr != null) {
                        minAttr.rawValueIdx = -1
                        minAttr.valueType = TYPE_INT_DEC
                        minAttr.valueData = edit.minSdk
                    }
                    val targetAttr = node.attrs.firstOrNull { it.resId == ATTR_TARGET_SDK || strings.getOrNull(it.nameIdx) == "targetSdkVersion" }
                    if (targetAttr != null) {
                        targetAttr.rawValueIdx = -1
                        targetAttr.valueType = TYPE_INT_DEC
                        targetAttr.valueData = edit.targetSdk
                    }
                }
                "application" -> {
                    applicationChunkIndex = i
                    if (edit.appLabel.isNotBlank()) {
                        val lblIdx = internString(edit.appLabel)
                        val lblAttr = node.attrs.firstOrNull { it.resId == ATTR_LABEL || strings.getOrNull(it.nameIdx) == "label" }
                        if (lblAttr != null) {
                            lblAttr.rawValueIdx = lblIdx
                            lblAttr.valueType = TYPE_STRING
                            lblAttr.valueData = lblIdx
                        }
                    }

                    fun setIntAttr(attrIdx: Int, resId: Int, value: Int) {
                        val existing = node.attrs.firstOrNull { it.resId == resId }
                        if (existing != null) {
                            existing.rawValueIdx = -1
                            existing.valueType = TYPE_INT_DEC
                            existing.valueData = value
                        } else if (androidNsIdx >= 0) {
                            node.attrs.add(AttrRecord(androidNsIdx, attrIdx, -1, TYPE_INT_DEC, value, resId))
                        }
                    }

                    fun setBoolAttr(attrIdx: Int, resId: Int, value: Boolean) {
                        val intVal = if (value) -1 else 0
                        val existing = node.attrs.firstOrNull { it.resId == resId }
                        if (existing != null) {
                            existing.rawValueIdx = -1
                            existing.valueType = TYPE_INT_BOOLEAN
                            existing.valueData = intVal
                        } else if (androidNsIdx >= 0) {
                            node.attrs.add(AttrRecord(androidNsIdx, attrIdx, -1, TYPE_INT_BOOLEAN, intVal, resId))
                        }
                    }

                    if (edit.appCategoryId in 0..8) {
                        setIntAttr(appCategoryAttrIdx, ATTR_APP_CATEGORY, edit.appCategoryId)
                    }
                    setBoolAttr(debuggableAttrIdx, ATTR_DEBUGGABLE, edit.debuggable)
                    setBoolAttr(allowBackupAttrIdx, ATTR_ALLOW_BACKUP, edit.allowBackup)
                    setBoolAttr(testOnlyAttrIdx, ATTR_TEST_ONLY, edit.testOnly)
                }
            }
        }

        // Insert added <uses-permission> and <meta-data> elements
        val existingPerms = chunks.filterIsInstance<XmlChunk.StartEl>()
            .filter { it.node.tagName == "uses-permission" }
            .mapNotNull { el ->
                el.node.attrs.firstOrNull { it.resId == ATTR_NAME }?.let {
                    strings.getOrNull(it.rawValueIdx) ?: strings.getOrNull(it.valueData)
                }
            }.toSet()

        val permTagIdx = internString("uses-permission")
        val metaTagIdx = internString("meta-data")

        if (applicationChunkIndex > 0) {
            val newPermChunks = mutableListOf<XmlChunk>()
            edit.addPermissions.filter { it.isNotBlank() && it !in existingPerms }.forEach { perm ->
                val pIdx = internString(perm.trim())
                newPermChunks.add(
                    XmlChunk.StartEl(
                        ElementNode(
                            line = 1,
                            commentIdx = -1,
                            nsIdx = -1,
                            nameIdx = permTagIdx,
                            idAttrIdx = 0,
                            classAttrIdx = 0,
                            styleAttrIdx = 0,
                            attrs = mutableListOf(
                                AttrRecord(androidNsIdx, nameAttrIdx, pIdx, TYPE_STRING, pIdx, ATTR_NAME)
                            ),
                            tagName = "uses-permission"
                        )
                    )
                )
                newPermChunks.add(XmlChunk.EndEl(1, -1, -1, permTagIdx))
            }
            if (newPermChunks.isNotEmpty()) {
                chunks.addAll(applicationChunkIndex, newPermChunks)
                applicationChunkIndex += newPermChunks.size
            }

            // Inject custom metadata + customCategoryTag inside <application>
            val metaEntries = linkedMapOf<String, String>().apply {
                if (edit.customCategoryTag.isNotBlank()) {
                    put("klyvopkg.app.sub_category", edit.customCategoryTag.trim())
                }
                putAll(edit.customMetadata)
            }
            val newMetaChunks = mutableListOf<XmlChunk>()
            metaEntries.forEach { (k, v) ->
                if (k.isNotBlank()) {
                    val kIdx = internString(k.trim())
                    val vIdx = internString(v)
                    newMetaChunks.add(
                        XmlChunk.StartEl(
                            ElementNode(
                                line = 1,
                                commentIdx = -1,
                                nsIdx = -1,
                                nameIdx = metaTagIdx,
                                idAttrIdx = 0,
                                classAttrIdx = 0,
                                styleAttrIdx = 0,
                                attrs = mutableListOf(
                                    AttrRecord(androidNsIdx, nameAttrIdx, kIdx, TYPE_STRING, kIdx, ATTR_NAME),
                                    AttrRecord(androidNsIdx, valueAttrIdx, vIdx, TYPE_STRING, vIdx, ATTR_VALUE)
                                ),
                                tagName = "meta-data"
                            )
                        )
                    )
                    newMetaChunks.add(XmlChunk.EndEl(1, -1, -1, metaTagIdx))
                }
            }
            if (newMetaChunks.isNotEmpty()) {
                chunks.addAll(applicationChunkIndex + 1, newMetaChunks)
            }
        }

        return serializeAxml(strings, stringPoolFlags, resIds, chunks)
    }

    private fun parseStringPool(bytes: ByteArray, pos: Int): List<String> {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(pos + 2).toInt() and 0xFFFF
        val stringCount = buf.getInt(pos + 8)
        val flags = buf.getInt(pos + 16)
        val stringsStart = buf.getInt(pos + 20)
        val isUtf8 = (flags and 0x100) != 0
        val offsetsBase = pos + headerSize
        val dataBase = pos + stringsStart
        val result = ArrayList<String>(stringCount.coerceAtLeast(0))

        for (i in 0 until stringCount) {
            val off = buf.getInt(offsetsBase + i * 4)
            val strPos = dataBase + off
            if (strPos < 0 || strPos >= bytes.size) {
                result.add("")
                continue
            }
            if (isUtf8) {
                var p = strPos
                // Skip UTF-16 length (1 or 2 bytes)
                if ((bytes[p].toInt() and 0x80) != 0) p += 2 else p += 1
                var byteLen = bytes[p].toInt() and 0x7F
                if ((bytes[p].toInt() and 0x80) != 0 && p + 1 < bytes.size) {
                    byteLen = (byteLen shl 8) or (bytes[p + 1].toInt() and 0xFF)
                    p += 2
                } else {
                    p += 1
                }
                val safeLen = byteLen.coerceIn(0, (bytes.size - p).coerceAtLeast(0))
                result.add(String(bytes, p, safeLen, Charsets.UTF_8))
            } else {
                var p = strPos
                var charLen = (buf.getShort(p).toInt() and 0xFFFF)
                if ((charLen and 0x8000) != 0 && p + 4 <= bytes.size) {
                    charLen = ((charLen and 0x7FFF) shl 16) or (buf.getShort(p + 2).toInt() and 0xFFFF)
                    p += 4
                } else {
                    p += 2
                }
                val byteLen = (charLen * 2).coerceIn(0, (bytes.size - p).coerceAtLeast(0))
                result.add(String(bytes, p, byteLen, Charsets.UTF_16LE))
            }
        }
        return result
    }

    private fun serializeAxml(
        strings: List<String>,
        origFlags: Int,
        resIds: List<Int>,
        chunks: List<XmlChunk>
    ): ByteArray {
        val spBytes = buildStringPoolChunk(strings, isUtf8 = (origFlags and 0x100) != 0)
        val resBytes = buildResourceIdsChunk(resIds)
        val bodyOut = ByteArrayOutputStream()
        for (c in chunks) {
            bodyOut.write(serializeXmlChunk(c))
        }
        val bodyBytes = bodyOut.toByteArray()
        val totalSize = 8 + spBytes.size + resBytes.size + bodyBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(CHUNK_AXML_FILE.toShort())
        out.putShort(8)
        out.putInt(totalSize)
        out.put(spBytes)
        out.put(resBytes)
        out.put(bodyBytes)
        return out.array()
    }

    private fun buildStringPoolChunk(strings: List<String>, isUtf8: Boolean): ByteArray {
        val dataOut = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        for (i in strings.indices) {
            offsets[i] = dataOut.size()
            val s = strings[i]
            if (isUtf8) {
                val u16Len = s.length
                val utf8 = s.toByteArray(Charsets.UTF_8)
                writeLen8(dataOut, u16Len)
                writeLen8(dataOut, utf8.size)
                dataOut.write(utf8)
                dataOut.write(0)
            } else {
                val u16 = s.toByteArray(Charsets.UTF_16LE)
                val cLen = s.length
                if (cLen >= 0x8000) {
                    val hi = ((cLen ushr 16) and 0x7FFF) or 0x8000
                    val lo = cLen and 0xFFFF
                    writeShortLE(dataOut, hi)
                    writeShortLE(dataOut, lo)
                } else {
                    writeShortLE(dataOut, cLen)
                }
                dataOut.write(u16)
                writeShortLE(dataOut, 0)
            }
        }
        while (dataOut.size() % 4 != 0) dataOut.write(0)
        val rawData = dataOut.toByteArray()
        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val chunkSize = stringsStart + rawData.size
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_STRING_POOL.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(if (isUtf8) 0x100 else 0)
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        offsets.forEach { buf.putInt(it) }
        buf.put(rawData)
        return buf.array()
    }

    private fun buildResourceIdsChunk(resIds: List<Int>): ByteArray {
        val chunkSize = 8 + resIds.size * 4
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_RESOURCE_IDS.toShort())
        buf.putShort(8)
        buf.putInt(chunkSize)
        resIds.forEach { buf.putInt(it) }
        return buf.array()
    }

    private fun serializeXmlChunk(chunk: XmlChunk): ByteArray = when (chunk) {
        is XmlChunk.StartNs -> ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(CHUNK_START_NAMESPACE.toShort()); putShort(16); putInt(24)
            putInt(chunk.line); putInt(chunk.commentIdx); putInt(chunk.prefixIdx); putInt(chunk.uriIdx)
        }.array()
        is XmlChunk.EndNs -> ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(CHUNK_END_NAMESPACE.toShort()); putShort(16); putInt(24)
            putInt(chunk.line); putInt(chunk.commentIdx); putInt(chunk.prefixIdx); putInt(chunk.uriIdx)
        }.array()
        is XmlChunk.EndEl -> ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(CHUNK_END_ELEMENT.toShort()); putShort(16); putInt(24)
            putInt(chunk.line); putInt(chunk.commentIdx); putInt(chunk.nsIdx); putInt(chunk.nameIdx)
        }.array()
        is XmlChunk.Cdata -> ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(CHUNK_CDATA.toShort()); putShort(16); putInt(28)
            putInt(chunk.line); putInt(chunk.commentIdx); putInt(chunk.dataIdx)
            putShort(8); put(0); put(chunk.typedType.toByte()); putInt(chunk.typedData)
        }.array()
        is XmlChunk.StartEl -> {
            val n = chunk.node
            val size = 36 + n.attrs.size * 20
            ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(CHUNK_START_ELEMENT.toShort()); putShort(16); putInt(size)
                putInt(n.line); putInt(n.commentIdx); putInt(n.nsIdx); putInt(n.nameIdx)
                putShort(20); putShort(20); putShort(n.attrs.size.toShort())
                putShort(n.idAttrIdx); putShort(n.classAttrIdx); putShort(n.styleAttrIdx)
                n.attrs.forEach { a ->
                    putInt(a.nsIdx)
                    putInt(a.nameIdx)
                    putInt(a.rawValueIdx)
                    putShort(8)
                    put(0)
                    put(a.valueType.toByte())
                    putInt(a.valueData)
                }
            }.array()
        }
    }

    private fun writeLen8(out: ByteArrayOutputStream, len: Int) {
        if (len >= 0x80) {
            out.write(((len ushr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len and 0x7F)
        }
    }

    private fun writeShortLE(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
    }
}
