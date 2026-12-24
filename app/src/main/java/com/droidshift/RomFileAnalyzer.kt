package com.droidshift

import java.io.File
import java.io.FileInputStream

object RomFileAnalyzer {

    fun detect(file: File): String {
        if (!file.isFile || file.length() == 0L) return "Пустой файл"

        val data = ByteArray(65536)
        val count = FileInputStream(file).use { it.read(data) }
        if (count <= 0) return "Пустой файл"

        fun matches(offset: Int, signature: ByteArray): Boolean {
            if (offset < 0 || offset + signature.size > count) return false
            return signature.indices.all { data[offset + it] == signature[it] }
        }

        if (matches(0, "CrAU".toByteArray())) return "Android OTA payload"
        if (matches(0, byteArrayOf(0x3A, 0xFF.toByte(), 0x26, 0xED.toByte())))
            return "Android Sparse Image"
        if (matches(0, "ANDROID!".toByteArray())) return "Android Boot Image"
        if (matches(0, byteArrayOf(0x51, 0x46, 0x49, 0xFB.toByte())))
            return "QCOW2 Virtual Disk"
        if (matches(0, byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
            return "ZIP Archive"
        if (matches(0, byteArrayOf(0x1F, 0x8B.toByte())))
            return "GZIP"
        if (matches(0, byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00)))
            return "XZ"
        if (matches(0, byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte())))
            return "Zstandard"
        if (matches(0, byteArrayOf(0x42, 0x5A, 0x68)))
            return "BZIP2"
        if (matches(0, byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)))
            return "7-Zip"
        if (matches(0, "Rar!".toByteArray()))
            return "RAR Archive"
        if (matches(0, byteArrayOf(0x7F, 0x45, 0x4C, 0x46)))
            return "ELF Binary"
        if (matches(1024, byteArrayOf(0xE2.toByte(), 0xE1.toByte(), 0xF5.toByte(), 0xE0.toByte())))
            return "EROFS Image"
        if (matches(1080, byteArrayOf(0x53, 0xEF.toByte())))
            return "EXT Filesystem"
        if (matches(32769, "CD001".toByteArray()))
            return "ISO 9660 Image"

        return "Неизвестный формат"
    }
}
