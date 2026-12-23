package com.example.router

/**
 * Validates router host inputs to ensure cleartext HTTP traffic is strictly confined
 * to private local-network (RFC-1918) gateways, protecting router credentials from
 * ever being transmitted to public internet hosts.
 */
object RouterHostValidator {

    sealed class ValidationResult {
        data class Valid(val normalizedHost: String, val port: Int) : ValidationResult()
        data class Invalid(val reasonEn: String, val reasonAr: String) : ValidationResult()
    }

    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun validate(
        rawInput: String,
        useHttps: Boolean = false,
        allowLoopbackForTesting: Boolean = false
    ): ValidationResult {
        val cleaned = rawInput
            .trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
            .trim()

        if (cleaned.isEmpty()) {
            return ValidationResult.Invalid(
                reasonEn = "Router IP address is required.",
                reasonAr = "عنوان IP الخاص بالراوتر مطلوب."
            )
        }

        val hostPart: String
        val port: Int
        if (cleaned.contains(":")) {
            val parts = cleaned.split(":")
            if (parts.size != 2) {
                return ValidationResult.Invalid(
                    reasonEn = "Invalid host:port format.",
                    reasonAr = "صيغة العنوان والمنفذ غير صالحة."
                )
            }
            hostPart = parts[0].trim()
            val parsedPort = parts[1].trim().toIntOrNull()
            if (parsedPort == null || parsedPort !in 1..65535) {
                return ValidationResult.Invalid(
                    reasonEn = "Port must be between 1 and 65535.",
                    reasonAr = "رقم المنفذ يجب أن يكون بين 1 و 65535."
                )
            }
            port = parsedPort
        } else {
            hostPart = cleaned
            port = if (useHttps) 443 else 80
        }

        if (allowLoopbackForTesting && (hostPart == "127.0.0.1" || hostPart.equals("localhost", ignoreCase = true))) {
            return ValidationResult.Valid(hostPart, port)
        }

        val match = IPV4_REGEX.matchEntire(hostPart)
            ?: return ValidationResult.Invalid(
                reasonEn = "Enter a valid local IPv4 address (e.g. 192.168.1.1).",
                reasonAr = "أدخل عنوان IPv4 محلي صالح (مثال: 192.168.1.1)."
            )

        val octets = match.groupValues.drop(1).map { it.toIntOrNull() ?: -1 }
        if (octets.any { it !in 0..255 }) {
            return ValidationResult.Invalid(
                reasonEn = "Each IPv4 segment must be between 0 and 255.",
                reasonAr = "كل جزء من عنوان IP يجب أن يكون بين 0 و 255."
            )
        }

        if (!isPrivateLanIpv4(octets[0], octets[1])) {
            return ValidationResult.Invalid(
                reasonEn = "Only private local network router IPs (192.168.x.x, 10.x.x.x, 172.16-31.x.x) are permitted.",
                reasonAr = "يُسمح فقط بعناوين الشبكة المحلية الخاصة (192.168.x.x أو 10.x.x.x أو 172.16-31.x.x)."
            )
        }

        return ValidationResult.Valid(hostPart, port)
    }

    fun isPrivateLanIpv4(a: Int, b: Int): Boolean {
        return when {
            a == 192 && b == 168 -> true
            a == 10 -> true
            a == 172 && b in 16..31 -> true
            else -> false
        }
    }
}
