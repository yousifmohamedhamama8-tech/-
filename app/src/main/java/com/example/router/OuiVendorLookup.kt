package com.example.router

/**
 * IEEE OUI MAC prefix manufacturer lookup and locally-administered (randomized) MAC detection.
 * Returns null when the manufacturer cannot be reliably identified.
 */
object OuiVendorLookup {

    data class VendorResult(
        val manufacturer: String?,
        val isRandomizedMac: Boolean
    )

    fun normalizeMac(raw: String): String {
        val cleaned = raw.trim().uppercase().replace("-", ":").replace(".", ":")
        val hexOnly = cleaned.filter { it in '0'..'9' || it in 'A'..'F' }
        if (hexOnly.length != 12) return cleaned
        return hexOnly.chunked(2).joinToString(":")
    }

    fun isValidMac(raw: String): Boolean {
        val hexOnly = raw.trim().uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
        return hexOnly.length == 12 && hexOnly != "000000000000" && hexOnly != "FFFFFFFFFFFF"
    }

    fun lookup(macAddress: String): VendorResult {
        val normalized = normalizeMac(macAddress)
        val parts = normalized.split(":")
        if (parts.size < 3) return VendorResult(null, false)

        val firstOctet = parts[0].toIntOrNull(16)
        // IEEE 802: bit 1 (0x02) of first octet = Locally Administered Address (randomized Wi-Fi MAC)
        val isLocallyAdministered = firstOctet != null && (firstOctet and 0x02) != 0 && (firstOctet and 0x01) == 0

        val oui = "${parts[0]}:${parts[1]}:${parts[2]}"
        val vendor = OUI_MAP[oui]
        return VendorResult(
            manufacturer = vendor,
            isRandomizedMac = isLocallyAdministered && vendor == null
        )
    }

    // Verified IEEE OUI assignments for common consumer smartphones, laptops, smart TVs, consoles, and routers
    private val OUI_MAP: Map<String, String> = mapOf(
        // Apple
        "00:03:93" to "Apple", "00:1C:B3" to "Apple", "00:25:00" to "Apple",
        "14:10:9F" to "Apple", "24:A0:74" to "Apple", "28:CF:DA" to "Apple",
        "3C:07:54" to "Apple", "40:33:1A" to "Apple", "48:D7:05" to "Apple",
        "58:55:CA" to "Apple", "60:F8:1D" to "Apple", "6C:40:08" to "Apple",
        "78:31:C1" to "Apple", "84:38:35" to "Apple", "8C:85:90" to "Apple",
        "98:01:A7" to "Apple", "A4:5E:60" to "Apple", "AC:BC:32" to "Apple",
        "B8:E8:56" to "Apple", "C8:69:CD" to "Apple", "D0:25:98" to "Apple",
        "DC:2B:2A" to "Apple", "E0:AC:CB" to "Apple", "F0:18:98" to "Apple",
        "F4:5C:89" to "Apple", "FC:E9:98" to "Apple",
        // Samsung
        "00:12:47" to "Samsung", "00:1A:8A" to "Samsung", "08:D4:2B" to "Samsung",
        "10:1D:C0" to "Samsung", "18:22:7E" to "Samsung", "20:64:32" to "Samsung",
        "28:98:7B" to "Samsung", "34:23:BA" to "Samsung", "38:AA:3C" to "Samsung",
        "44:78:3E" to "Samsung", "50:01:BB" to "Samsung", "5C:0A:5B" to "Samsung",
        "68:EB:AE" to "Samsung", "78:47:1D" to "Samsung", "84:25:DB" to "Samsung",
        "8C:77:12" to "Samsung", "94:35:0A" to "Samsung", "A0:82:1F" to "Samsung",
        "AC:36:13" to "Samsung", "B4:EF:39" to "Samsung", "C0:BD:D1" to "Samsung",
        "CC:07:AB" to "Samsung", "D0:22:BE" to "Samsung", "E4:92:FB" to "Samsung",
        "F0:25:B7" to "Samsung", "FC:A1:3E" to "Samsung",
        // Xiaomi
        "0C:1D:AF" to "Xiaomi", "14:F6:5A" to "Xiaomi", "28:6C:07" to "Xiaomi",
        "34:80:B3" to "Xiaomi", "3C:BD:3E" to "Xiaomi", "50:64:2B" to "Xiaomi",
        "58:44:98" to "Xiaomi", "64:09:80" to "Xiaomi", "64:CC:2E" to "Xiaomi",
        "74:23:44" to "Xiaomi", "78:11:DC" to "Xiaomi", "8C:BE:BE" to "Xiaomi",
        "9C:99:A0" to "Xiaomi", "AC:C1:EE" to "Xiaomi", "B0:E2:35" to "Xiaomi",
        "C4:0B:CB" to "Xiaomi", "D4:97:0B" to "Xiaomi", "F0:B4:29" to "Xiaomi",
        "F8:A4:5F" to "Xiaomi",
        // Huawei / Honor
        "00:18:82" to "Huawei", "00:25:9E" to "Huawei", "0C:37:DC" to "Huawei",
        "14:B9:68" to "Huawei", "20:08:ED" to "Huawei", "28:31:52" to "Huawei",
        "34:6B:D3" to "Huawei", "48:46:FB" to "Huawei", "54:89:98" to "Huawei",
        "60:DE:44" to "Huawei", "70:72:3C" to "Huawei", "80:B6:86" to "Huawei",
        "88:E3:AB" to "Huawei", "9C:28:EF" to "Huawei", "AC:E2:15" to "Huawei",
        "B4:30:52" to "Huawei", "C8:D1:5E" to "Huawei", "D4:6A:A8" to "Huawei",
        "E0:24:7F" to "Huawei", "F4:C7:14" to "Huawei",
        // OPPO / Realme / OnePlus / Vivo
        "1C:77:F6" to "OPPO", "2C:5B:B8" to "OPPO", "4C:18:9A" to "OPPO",
        "6C:5C:14" to "OPPO", "8C:0E:E3" to "OPPO", "A4:3B:FA" to "OPPO",
        "C0:9F:05" to "OnePlus", "94:65:2D" to "OnePlus", "AC:37:43" to "OnePlus",
        "28:FA:7A" to "Vivo", "48:A4:93" to "Vivo", "7C:1C:F1" to "Vivo",
        "A8:6B:AD" to "Realme", "D8:32:E3" to "Realme",
        // Google
        "00:1A:11" to "Google", "3C:5A:B4" to "Google", "54:60:09" to "Google",
        "94:EB:2C" to "Google", "A4:77:33" to "Google", "D8:6C:63" to "Google",
        "F4:F5:D8" to "Google", "F8:8F:CA" to "Google",
        // Intel / Dell / HP / Lenovo / Asus / Realtek
        "00:1B:21" to "Intel", "34:13:E8" to "Intel", "48:51:B7" to "Intel",
        "5C:E0:C5" to "Intel", "7C:B2:7D" to "Intel", "8C:8D:28" to "Intel",
        "A4:4C:C8" to "Dell", "B8:2A:72" to "Dell", "D4:BE:D9" to "Dell",
        "00:1A:4B" to "HP", "3C:D9:2B" to "HP", "70:5A:0F" to "HP",
        "C8:CB:B8" to "HP", "00:21:CC" to "Lenovo", "28:D2:44" to "Lenovo",
        "50:7B:9D" to "Lenovo", "98:FA:9B" to "Lenovo", "04:D4:C4" to "ASUS",
        "1C:87:2C" to "ASUS", "38:D5:47" to "ASUS", "60:45:CB" to "ASUS",
        "00:E0:4C" to "Realtek", "52:54:00" to "QEMU/Virtual",
        // Sony / PlayStation / LG / Microsoft / Nintendo / Amazon
        "00:1D:BA" to "Sony", "00:24:BE" to "Sony", "28:0D:FC" to "Sony PlayStation",
        "70:9E:29" to "Sony PlayStation", "BC:60:A7" to "Sony PlayStation",
        "00:1E:75" to "LG", "10:68:3F" to "LG", "34:FC:EF" to "LG",
        "64:99:5D" to "LG", "A8:23:FE" to "LG",
        "00:50:F2" to "Microsoft", "28:18:78" to "Microsoft Xbox", "7C:1E:52" to "Microsoft",
        "00:1B:EA" to "Nintendo", "34:AF:2C" to "Nintendo", "98:B6:E9" to "Nintendo",
        "0C:47:C9" to "Amazon", "44:65:0D" to "Amazon", "68:37:E9" to "Amazon",
        // Networking & IoT (ZTE, TP-Link, Espressif, Raspberry Pi, D-Link)
        "00:19:C6" to "ZTE", "00:22:93" to "ZTE", "14:60:80" to "ZTE",
        "34:4B:50" to "ZTE", "54:22:F8" to "ZTE", "74:A7:8E" to "ZTE",
        "9C:D2:4B" to "ZTE", "CC:1A:FA" to "ZTE", "F4:B8:A7" to "ZTE",
        "14:CC:20" to "TP-Link", "50:C7:BF" to "TP-Link", "98:DA:C4" to "TP-Link",
        "B0:BE:76" to "TP-Link", "C0:25:E9" to "TP-Link",
        "24:0A:C4" to "Espressif IoT", "30:AE:A4" to "Espressif IoT", "A4:CF:12" to "Espressif IoT",
        "B8:27:EB" to "Raspberry Pi", "DC:A6:32" to "Raspberry Pi", "E4:5F:01" to "Raspberry Pi",
        "1C:7E:E5" to "D-Link", "C8:BE:19" to "D-Link"
    )
}
