package net.holowbark.config

/**
 * Parsed AmneziaWG .conf file.
 * Supports standard WireGuard fields plus AmneziaWG obfuscation parameters
 * (Jc, Jmin, Jmax, S1-S4, H1-H4, I1-I5).
 *
 * H1-H4 are stored as raw strings to support both fixed values ("N") and
 * range format ("N-M") as defined by the official amneziawg-go UAPI.
 * I1-I5 are obfuscation chain spec strings (e.g. "<r 8><d>").
 * The AWG 3 keys in [AWG3_KEYS] are kept verbatim in [awg3].
 */
data class AwgConfig(
    // [Interface]
    val privateKey: String,
    val address: String,
    val dns: String? = null,
    val mtu: Int? = null,
    // AmneziaWG junk params
    val jc: Int? = null,
    val jmin: Int? = null,
    val jmax: Int? = null,
    // AmneziaWG padding params (s1=init, s2=response, s3=cookie, s4=transport)
    val s1: Int? = null,
    val s2: Int? = null,
    val s3: Int? = null,
    val s4: Int? = null,
    // AmneziaWG magic header params (raw string: "N" or "N-M")
    val h1: String? = null,
    val h2: String? = null,
    val h3: String? = null,
    val h4: String? = null,
    // AmneziaWG initialization obfuscation chains (I1-I5)
    val i1: String? = null,
    val i2: String? = null,
    val i3: String? = null,
    val i4: String? = null,
    val i5: String? = null,
    // AmneziaWG 3 keys as written in the .conf, in [AWG3_KEYS] order
    val awg3: Map<String, String> = emptyMap(),
    // [Peer]
    val publicKey: String,
    val presharedKey: String? = null,
    val endpoint: String,
    val allowedIPs: String = "0.0.0.0/0, ::/0",
    // "N" or, from AWG 3, a range "N-M"
    val persistentKeepalive: String? = null,
) {
    /** True when the config contains at least one AmneziaWG-specific field. */
    val isAwg: Boolean get() = jc != null || s1 != null || h1 != null || i1 != null || awg3.isNotEmpty()

    /** The name shown to the user and written to logs for this config. */
    val protocolName: String get() = if (isAwg) "AmneziaWG" else "WireGuard"

    /**
     * The MTU both tunnel layers run at. wg-quick derives an unset MTU from the
     * route to the endpoint minus 80, which on a normally configured server lands
     * on [DEFAULT_MTU] — so matching that default is what keeps the two ends from
     * disagreeing about how large a packet may be.
     */
    val effectiveMtu: Int get() = mtu ?: DEFAULT_MTU

    companion object {
        const val DEFAULT_MTU = 1420
    }
}

/** AmneziaWG 3 [Interface] keys of amneziawg-tools and the UAPI keys they map to. */
val AWG3_KEYS = linkedMapOf(
    "HeaderProtectionKey" to "header_protection_key",
    "ContentPaddingAddition" to "content_padding_addition",
    "RandomTrailers" to "random_trailers",
    "DisableCookies" to "disable_cookies",
    "RekeyAfterTime" to "rekey_after_time",
    "RekeyTimeout" to "rekey_timeout",
    "RejectAfterTime" to "reject_after_time",
    "KeepaliveTimeout" to "keepalive_timeout",
    "MaxHandshakeAttempts" to "max_handshake_attempts",
)

/** UAPI device lines for [AwgConfig.awg3]. The header key is base64 in a .conf and hex in UAPI. */
fun AwgConfig.awg3UapiLines(): String = awg3.entries.joinToString("") { (key, value) ->
    val v = if (key == "HeaderProtectionKey") base64ToHex(value) else value
    "${AWG3_KEYS.getValue(key)}=$v\n"
}

/** WireGuard UAPI takes keys as lowercase hex, a .conf as base64. */
fun base64ToHex(value: String): String =
    java.util.Base64.getDecoder().decode(value).joinToString("") { "%02x".format(it) }

class AwgConfigParseException(message: String) : Exception(message)

/**
 * Ensure an IPv6 endpoint is bracketed as required by netip.ParseAddrPort / UAPI.
 *   "[200:...]:port"       → unchanged
 *   "200:...:port"         → "[200:...]:port"
 *   "1.2.3.4:port"         → unchanged
 */
private fun normalizeEndpoint(raw: String): String {
    if (raw.startsWith("[")) return raw
    val lastColon = raw.lastIndexOf(':')
    if (lastColon < 0) return raw
    val host = raw.substring(0, lastColon)
    val port = raw.substring(lastColon + 1)
    return if (':' in host) "[$host]:$port" else raw
}

/**
 * Parse a WireGuard/AmneziaWG .conf file into [AwgConfig].
 * Handles multiple [Peer] sections; only the first peer is used.
 */
fun parseAwgConf(text: String): AwgConfig {
    val map = mutableMapOf<String, String>()
    for (line in text.lines()) {
        val trimmed = line.trim()
        if (trimmed.startsWith('#') || trimmed.startsWith('[') || trimmed.isEmpty()) continue
        val idx = trimmed.indexOf('=')
        if (idx <= 0) continue
        val key = trimmed.substring(0, idx).trim()
        val value = trimmed.substring(idx + 1).trim()
        // First occurrence wins (handles multiple [Peer] sections gracefully)
        map.putIfAbsent(key, value)
    }
    // A config copied with its keys left out still has the lines, so presence is not enough.
    for (key in listOf("PrivateKey", "PublicKey", "PresharedKey", "HeaderProtectionKey")) {
        val value = map[key] ?: continue
        val bytes = runCatching { java.util.Base64.getDecoder().decode(value) }.getOrNull()
        if (bytes?.size != 32) throw AwgConfigParseException("$key is not a valid key")
    }

    return AwgConfig(
        privateKey          = map["PrivateKey"] ?: throw AwgConfigParseException("PrivateKey missing"),
        address             = map["Address"]    ?: throw AwgConfigParseException("Address missing"),
        dns                 = map["DNS"],
        mtu                 = map["MTU"]?.toIntOrNull(),
        jc                  = map["Jc"]?.toIntOrNull(),
        jmin                = map["Jmin"]?.toIntOrNull(),
        jmax                = map["Jmax"]?.toIntOrNull(),
        s1                  = map["S1"]?.toIntOrNull(),
        s2                  = map["S2"]?.toIntOrNull(),
        s3                  = map["S3"]?.toIntOrNull(),
        s4                  = map["S4"]?.toIntOrNull(),
        h1                  = map["H1"],
        h2                  = map["H2"],
        h3                  = map["H3"],
        h4                  = map["H4"],
        i1                  = map["I1"],
        i2                  = map["I2"],
        i3                  = map["I3"],
        i4                  = map["I4"],
        i5                  = map["I5"],
        awg3                = AWG3_KEYS.keys.mapNotNull { k -> map[k]?.let { k to it } }.toMap(),
        publicKey           = map["PublicKey"]  ?: throw AwgConfigParseException("PublicKey missing"),
        presharedKey        = map["PresharedKey"],
        endpoint            = normalizeEndpoint(map["Endpoint"] ?: throw AwgConfigParseException("Endpoint missing")),
        allowedIPs          = map["AllowedIPs"] ?: "0.0.0.0/0, ::/0",
        persistentKeepalive = map["PersistentKeepalive"],
    )
}

/** Serialise config back to wg-quick .conf format. */
fun AwgConfig.toConfString(): String = buildString {
    appendLine("[Interface]")
    appendLine("PrivateKey = $privateKey")
    appendLine("Address = $address")
    dns?.let { appendLine("DNS = $it") }
    mtu?.let { appendLine("MTU = $it") }
    jc?.let   { appendLine("Jc = $it") }
    jmin?.let { appendLine("Jmin = $it") }
    jmax?.let { appendLine("Jmax = $it") }
    s1?.let   { appendLine("S1 = $it") }
    s2?.let   { appendLine("S2 = $it") }
    s3?.let   { appendLine("S3 = $it") }
    s4?.let   { appendLine("S4 = $it") }
    h1?.let   { appendLine("H1 = $it") }
    h2?.let   { appendLine("H2 = $it") }
    h3?.let   { appendLine("H3 = $it") }
    h4?.let   { appendLine("H4 = $it") }
    i1?.let   { appendLine("I1 = $it") }
    i2?.let   { appendLine("I2 = $it") }
    i3?.let   { appendLine("I3 = $it") }
    i4?.let   { appendLine("I4 = $it") }
    i5?.let   { appendLine("I5 = $it") }
    awg3.forEach { (k, v) -> appendLine("$k = $v") }
    appendLine()
    appendLine("[Peer]")
    appendLine("PublicKey = $publicKey")
    presharedKey?.let { appendLine("PresharedKey = $it") }
    appendLine("Endpoint = $endpoint")
    appendLine("AllowedIPs = $allowedIPs")
    persistentKeepalive?.let { appendLine("PersistentKeepalive = $it") }
}
