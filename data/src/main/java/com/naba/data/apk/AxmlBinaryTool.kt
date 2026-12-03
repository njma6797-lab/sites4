package com.naba.data.apk

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class AxmlMetadata(
  val packageName: String? = null,
  val versionName: String? = null,
  val versionCode: Long? = null,
  val minSdk: Int = 24,
  val targetSdk: Int = 34,
  val applicationLabel: String? = null,
  val permissions: List<String> = emptyList(),
  val hasAdaptiveIconRef: Boolean = false
)

/**
 * Pure-Kotlin Android Binary XML (AXML) parser & label rewriter.
 * Parses StringPool (UTF-8 / UTF-16LE), ResourceIdMap, and StartElement attributes,
 * and can cleanly inject/rewrite the <application android:label="..."> attribute.
 */
object AxmlBinaryTool {

  private const val CHUNK_AXML_FILE = 0x0003
  private const val CHUNK_STRING_POOL = 0x0001
  private const val CHUNK_RESOURCE_IDS = 0x0180
  private const val CHUNK_XML_START_ELEMENT = 0x0102
  private const val TYPE_STRING = 0x03
  private const val ATTR_LABEL_RES_ID = 0x01010001
  private const val ATTR_MIN_SDK_RES_ID = 0x0101020c
  private const val ATTR_TARGET_SDK_RES_ID = 0x01010270
  private const val ATTR_VERSION_CODE_RES_ID = 0x0101021b
  private const val ATTR_VERSION_NAME_RES_ID = 0x0101021c

  fun parseMetadata(axmlBytes: ByteArray): AxmlMetadata {
    if (axmlBytes.size < 16) return AxmlMetadata()
    val buf = ByteBuffer.wrap(axmlBytes).order(ByteOrder.LITTLE_ENDIAN)
    val fileType = buf.getShort(0).toInt() and 0xFFFF
    if (fileType != CHUNK_AXML_FILE) return AxmlMetadata()

    var offset = buf.getShort(2).toInt() and 0xFFFF
    var strings: List<String> = emptyList()
    var resIds: IntArray = IntArray(0)

    var pkgName: String? = null
    var verName: String? = null
    var verCode: Long? = null
    var minSdk = 24
    var targetSdk = 34
    var appLabel: String? = null
    val permissions = mutableListOf<String>()

    while (offset + 8 <= axmlBytes.size) {
      val chunkType = buf.getShort(offset).toInt() and 0xFFFF
      val headerSize = buf.getShort(offset + 2).toInt() and 0xFFFF
      val chunkSize = buf.getInt(offset + 4)
      if (chunkSize < 8 || offset + chunkSize > axmlBytes.size) break

      when (chunkType) {
        CHUNK_STRING_POOL -> {
          strings = parseStringPool(axmlBytes, offset, chunkSize)
        }
        CHUNK_RESOURCE_IDS -> {
          val count = (chunkSize - headerSize) / 4
          resIds = IntArray(count) { i -> buf.getInt(offset + headerSize + i * 4) }
        }
        CHUNK_XML_START_ELEMENT -> {
          if (offset + 36 <= axmlBytes.size) {
            val nameIdx = buf.getInt(offset + 20)
            val attrStart = buf.getShort(offset + 24).toInt() and 0xFFFF
            val attrSize = buf.getShort(offset + 26).toInt() and 0xFFFF
            val attrCount = buf.getShort(offset + 28).toInt() and 0xFFFF
            val tagName = strings.getOrNull(nameIdx).orEmpty()
            val attrsBase = offset + 16 + attrStart // attributeStart is relative to ResXMLTree_node end (16 bytes)

            for (i in 0 until attrCount) {
              val attrOff = attrsBase + i * attrSize
              if (attrOff + 20 > offset + chunkSize) break
              val attrNameIdx = buf.getInt(attrOff + 4)
              val attrRawValIdx = buf.getInt(attrOff + 8)
              val valueType = buf.get(attrOff + 15).toInt() and 0xFF
              val valueData = buf.getInt(attrOff + 16)
              val attrName = strings.getOrNull(attrNameIdx).orEmpty()
              val attrResId = resIds.getOrNull(attrNameIdx) ?: 0

              when (tagName) {
                "manifest" -> {
                  if (attrName == "package") {
                    pkgName = strings.getOrNull(attrRawValIdx) ?: strings.getOrNull(valueData)
                  } else if (attrResId == ATTR_VERSION_CODE_RES_ID || attrName == "versionCode") {
                    verCode = valueData.toLong()
                  } else if (attrResId == ATTR_VERSION_NAME_RES_ID || attrName == "versionName") {
                    verName = strings.getOrNull(attrRawValIdx) ?: strings.getOrNull(valueData)
                  }
                }
                "uses-sdk" -> {
                  if (attrResId == ATTR_MIN_SDK_RES_ID || attrName == "minSdkVersion") {
                    if (valueData in 1..100) minSdk = valueData
                  } else if (attrResId == ATTR_TARGET_SDK_RES_ID || attrName == "targetSdkVersion") {
                    if (valueData in 1..100) targetSdk = valueData
                  }
                }
                "uses-permission", "uses-permission-sdk-23" -> {
                  if (attrName == "name") {
                    val perm = strings.getOrNull(attrRawValIdx) ?: strings.getOrNull(valueData)
                    if (!perm.isNullOrBlank()) permissions.add(perm)
                  }
                }
                "application" -> {
                  if (attrResId == ATTR_LABEL_RES_ID || attrName == "label") {
                    if (valueType == TYPE_STRING) {
                      appLabel = strings.getOrNull(valueData) ?: strings.getOrNull(attrRawValIdx)
                    }
                  }
                }
              }
            }
          }
        }
      }
      offset += chunkSize
    }

    return AxmlMetadata(
      packageName = pkgName,
      versionName = verName,
      versionCode = verCode,
      minSdk = minSdk,
      targetSdk = targetSdk,
      applicationLabel = appLabel,
      permissions = permissions.distinct()
    )
  }

  /**
   * Rewrites <application android:label="..."> in AndroidManifest.xml binary AXML
   * by appending the new label to the StringPool and pointing android:label to TYPE_STRING.
   */
  fun rewriteApplicationLabel(axmlBytes: ByteArray, newLabel: String): ByteArray? {
    if (axmlBytes.size < 36 || newLabel.isBlank()) return null
    val buf = ByteBuffer.wrap(axmlBytes).order(ByteOrder.LITTLE_ENDIAN)
    if ((buf.getShort(0).toInt() and 0xFFFF) != CHUNK_AXML_FILE) return null

    val fileHeaderSize = buf.getShort(2).toInt() and 0xFFFF
    var offset = fileHeaderSize
    var spOffset = -1
    var spChunkSize = -1

    while (offset + 8 <= axmlBytes.size) {
      val chunkType = buf.getShort(offset).toInt() and 0xFFFF
      val chunkSize = buf.getInt(offset + 4)
      if (chunkSize < 8 || offset + chunkSize > axmlBytes.size) return null
      if (chunkType == CHUNK_STRING_POOL) {
        spOffset = offset
        spChunkSize = chunkSize
        break
      }
      offset += chunkSize
    }
    if (spOffset < 0) return null

    val spHeaderSize = buf.getShort(spOffset + 2).toInt() and 0xFFFF
    val stringCount = buf.getInt(spOffset + 8)
    val styleCount = buf.getInt(spOffset + 12)
    val flags = buf.getInt(spOffset + 16)
    val isUtf8 = (flags and 0x0100) != 0
    val stringsStart = buf.getInt(spOffset + 20)
    val stylesStart = buf.getInt(spOffset + 24)

    val oldStrings = parseStringPool(axmlBytes, spOffset, spChunkSize).toMutableList()
    val newStringIdx = oldStrings.size
    oldStrings.add(newLabel)

    // Preserve styles tail if present
    val stylesTail = if (styleCount > 0 && stylesStart > 0 && stylesStart < spChunkSize) {
      axmlBytes.copyOfRange(spOffset + stylesStart, spOffset + spChunkSize)
    } else ByteArray(0)

    val encodedStringsOut = ByteArrayOutputStream()
    val newStringOffsets = IntArray(oldStrings.size)
    for (i in oldStrings.indices) {
      newStringOffsets[i] = encodedStringsOut.size()
      if (isUtf8) {
        encodeUtf8StringPoolEntry(oldStrings[i], encodedStringsOut)
      } else {
        encodeUtf16StringPoolEntry(oldStrings[i], encodedStringsOut)
      }
    }
    while (encodedStringsOut.size() % 4 != 0) encodedStringsOut.write(0)
    val stringDataBytes = encodedStringsOut.toByteArray()

    val newStringsStart = spHeaderSize + oldStrings.size * 4 + styleCount * 4
    val newStylesStart = if (styleCount > 0) newStringsStart + stringDataBytes.size else 0
    val newSpChunkSize = newStringsStart + stringDataBytes.size + stylesTail.size
    val deltaSize = newSpChunkSize - spChunkSize

    // Build rebuilt AXML buffer
    val out = ByteArrayOutputStream(axmlBytes.size + deltaSize)
    // 1) File header (patch total size later)
    out.write(axmlBytes, 0, spOffset)
    // 2) Rebuilt StringPool header
    val spHeaderBuf = ByteBuffer.allocate(spHeaderSize).order(ByteOrder.LITTLE_ENDIAN)
    spHeaderBuf.putShort(CHUNK_STRING_POOL.toShort())
    spHeaderBuf.putShort(spHeaderSize.toShort())
    spHeaderBuf.putInt(newSpChunkSize)
    spHeaderBuf.putInt(oldStrings.size)
    spHeaderBuf.putInt(styleCount)
    spHeaderBuf.putInt(flags)
    spHeaderBuf.putInt(newStringsStart)
    spHeaderBuf.putInt(newStylesStart)
    out.write(spHeaderBuf.array())

    val offBuf = ByteBuffer.allocate((oldStrings.size + styleCount) * 4).order(ByteOrder.LITTLE_ENDIAN)
    newStringOffsets.forEach { offBuf.putInt(it) }
    // Keep original style offsets if any
    for (s in 0 until styleCount) {
      val oldStyleOff = buf.getInt(spOffset + spHeaderSize + stringCount * 4 + s * 4)
      offBuf.putInt(oldStyleOff)
    }
    out.write(offBuf.array())
    out.write(stringDataBytes)
    if (stylesTail.isNotEmpty()) out.write(stylesTail)

    // 3) Remaining chunks after StringPool
    val tailStart = spOffset + spChunkSize
    val tailBytes = axmlBytes.copyOfRange(tailStart, axmlBytes.size)
    out.write(tailBytes)

    val result = out.toByteArray()
    val resBuf = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)
    resBuf.putInt(4, result.size) // patch total AXML size

    // Locate ResourceIds + <application> StartElement in the rebuilt AXML to update android:label
    var pos = fileHeaderSize
    var resIds = IntArray(0)
    var updated = false
    while (pos + 8 <= result.size) {
      val chunkType = resBuf.getShort(pos).toInt() and 0xFFFF
      val headerSize = resBuf.getShort(pos + 2).toInt() and 0xFFFF
      val chunkSize = resBuf.getInt(pos + 4)
      if (chunkSize < 8 || pos + chunkSize > result.size) break

      if (chunkType == CHUNK_RESOURCE_IDS) {
        val count = (chunkSize - headerSize) / 4
        resIds = IntArray(count) { i -> resBuf.getInt(pos + headerSize + i * 4) }
      } else if (chunkType == CHUNK_XML_START_ELEMENT && pos + 36 <= result.size) {
        val nameIdx = resBuf.getInt(pos + 20)
        val tagName = oldStrings.getOrNull(nameIdx).orEmpty()
        if (tagName == "application") {
          val attrStart = resBuf.getShort(pos + 24).toInt() and 0xFFFF
          val attrSize = resBuf.getShort(pos + 26).toInt() and 0xFFFF
          val attrCount = resBuf.getShort(pos + 28).toInt() and 0xFFFF
          val attrsBase = pos + 16 + attrStart
          for (i in 0 until attrCount) {
            val attrOff = attrsBase + i * attrSize
            if (attrOff + 20 > pos + chunkSize) break
            val attrNameIdx = resBuf.getInt(attrOff + 4)
            val attrName = oldStrings.getOrNull(attrNameIdx).orEmpty()
            val attrResId = resIds.getOrNull(attrNameIdx) ?: 0
            if (attrResId == ATTR_LABEL_RES_ID || attrName == "label") {
              resBuf.putInt(attrOff + 8, newStringIdx) // rawValue
              resBuf.putShort(attrOff + 12, 8.toShort()) // size
              resBuf.put(attrOff + 14, 0.toByte()) // res0
              resBuf.put(attrOff + 15, TYPE_STRING.toByte()) // dataType = TYPE_STRING
              resBuf.putInt(attrOff + 16, newStringIdx) // data = string index
              updated = true
              break
            }
          }
          if (updated) break
        }
      }
      pos += chunkSize
    }
    return if (updated) result else null
  }

  private fun parseStringPool(bytes: ByteArray, spOffset: Int, spChunkSize: Int): List<String> {
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val headerSize = buf.getShort(spOffset + 2).toInt() and 0xFFFF
    val stringCount = buf.getInt(spOffset + 8)
    val flags = buf.getInt(spOffset + 16)
    val isUtf8 = (flags and 0x0100) != 0
    val stringsStart = buf.getInt(spOffset + 20)
    val absStringsStart = spOffset + stringsStart
    val limit = spOffset + spChunkSize

    val result = ArrayList<String>(stringCount.coerceAtLeast(0))
    for (i in 0 until stringCount) {
      val offEntry = spOffset + headerSize + i * 4
      if (offEntry + 4 > limit) break
      val strRel = buf.getInt(offEntry)
      val p = absStringsStart + strRel
      if (p < 0 || p >= limit) {
        result.add("")
        continue
      }
      if (isUtf8) {
        var cur = p
        val (_, c1) = readLength8(bytes, cur, limit)
        cur = c1
        val (byteLen, c2) = readLength8(bytes, cur, limit)
        cur = c2
        val end = (cur + byteLen).coerceAtMost(limit)
        result.add(String(bytes, cur, (end - cur).coerceAtLeast(0), Charsets.UTF_8))
      } else {
        val (charLen, c1) = readLength16(bytes, p, limit)
        val byteLen = charLen * 2
        val end = (c1 + byteLen).coerceAtMost(limit)
        result.add(String(bytes, c1, (end - c1).coerceAtLeast(0), Charsets.UTF_16LE))
      }
    }
    return result
  }

  private fun readLength8(bytes: ByteArray, offset: Int, limit: Int): Pair<Int, Int> {
    if (offset >= limit) return 0 to offset
    val first = bytes[offset].toInt() and 0xFF
    return if ((first and 0x80) != 0 && offset + 1 < limit) {
      val second = bytes[offset + 1].toInt() and 0xFF
      (((first and 0x7F) shl 8) or second) to (offset + 2)
    } else {
      first to (offset + 1)
    }
  }

  private fun readLength16(bytes: ByteArray, offset: Int, limit: Int): Pair<Int, Int> {
    if (offset + 2 > limit) return 0 to offset
    val first = (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    return if ((first and 0x8000) != 0 && offset + 4 <= limit) {
      val second = (bytes[offset + 2].toInt() and 0xFF) or ((bytes[offset + 3].toInt() and 0xFF) shl 8)
      (((first and 0x7FFF) shl 16) or second) to (offset + 4)
    } else {
      first to (offset + 2)
    }
  }

  private fun encodeUtf8StringPoolEntry(str: String, out: ByteArrayOutputStream) {
    val utf8 = str.toByteArray(Charsets.UTF_8)
    writeLength8(str.length, out)
    writeLength8(utf8.size, out)
    out.write(utf8)
    out.write(0)
  }

  private fun encodeUtf16StringPoolEntry(str: String, out: ByteArrayOutputStream) {
    val utf16 = str.toByteArray(Charsets.UTF_16LE)
    writeLength16(str.length, out)
    out.write(utf16)
    out.write(0)
    out.write(0)
  }

  private fun writeLength8(len: Int, out: ByteArrayOutputStream) {
    if (len < 0x80) {
      out.write(len)
    } else {
      out.write(((len shr 8) and 0x7F) or 0x80)
      out.write(len and 0xFF)
    }
  }

  private fun writeLength16(len: Int, out: ByteArrayOutputStream) {
    if (len < 0x8000) {
      out.write(len and 0xFF)
      out.write((len shr 8) and 0xFF)
    } else {
      val hi = ((len shr 16) and 0x7FFF) or 0x8000
      val lo = len and 0xFFFF
      out.write(hi and 0xFF)
      out.write((hi shr 8) and 0xFF)
      out.write(lo and 0xFF)
      out.write((lo shr 8) and 0xFF)
    }
  }
}
