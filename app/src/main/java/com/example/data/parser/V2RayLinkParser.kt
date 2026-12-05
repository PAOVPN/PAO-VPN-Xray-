package com.example.data.parser

import com.example.data.model.ServerConfig
import okio.ByteString.Companion.decodeBase64
import com.example.data.model.VpnProtocol
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

object V2RayLinkParser {

  private data class ParsedVless(
    val uuid: String,
    val address: String,
    val port: Int,
    val remark: String,
    val params: Map<String, String>,
  )

  private data class ParsedVmess(
    val id: String,
    val address: String,
    val port: Int,
    val alterId: Int,
    val security: String,
    val network: String,
    val headerType: String,
    val host: String,
    val path: String,
    val tls: String,
    val sni: String,
    val fp: String,
    val alpn: String,
    val remark: String,
  )

  fun parseUri(
    rawUri: String,
    overrideName: String? = null,
    overrideCountry: String? = null,
    isCustom: Boolean = false,
  ): ServerConfig? {
    val trimmed = rawUri.trim()
    val protocol = VpnProtocol.fromScheme(trimmed) ?: return null
    return when (protocol) {
      VpnProtocol.VLESS -> {
        val parsed = parseVless(trimmed) ?: return null
        val name = overrideName?.takeIf { it.isNotBlank() } ?: parsed.remark.ifBlank { "${parsed.address}:${parsed.port}" }
        val transport = parsed.params["type"]?.lowercase()?.ifBlank { "tcp" } ?: "tcp"
        val security = parsed.params["security"]?.lowercase()?.ifBlank { "none" } ?: "none"
        ServerConfig(
          id = stableId(trimmed),
          name = name,
          protocol = VpnProtocol.VLESS,
          address = parsed.address,
          port = parsed.port,
          rawUri = trimmed,
          countryCode = overrideCountry?.trim().orEmpty(),
          transport = transport,
          security = security,
          isCustom = isCustom,
        )
      }
      VpnProtocol.VMESS -> {
        val parsed = parseVmess(trimmed) ?: return null
        val name = overrideName?.takeIf { it.isNotBlank() } ?: parsed.remark.ifBlank { "${parsed.address}:${parsed.port}" }
        val security = if (parsed.tls.equals("tls", ignoreCase = true)) "tls" else "none"
        ServerConfig(
          id = stableId(trimmed),
          name = name,
          protocol = VpnProtocol.VMESS,
          address = parsed.address,
          port = parsed.port,
          rawUri = trimmed,
          countryCode = overrideCountry?.trim().orEmpty(),
          transport = parsed.network.lowercase().ifBlank { "tcp" },
          security = security,
          isCustom = isCustom,
        )
      }
    }
  }

  fun buildXrayConfigJson(
    server: ServerConfig,
    socksPort: Int = 10808,
    httpPort: Int = 10809,
    includeTunInbound: Boolean = true,
    tunMtu: Int = 1500,
  ): String {
    val proxyOutbound =
      when (server.protocol) {
        VpnProtocol.VLESS -> buildVlessOutbound(server.rawUri)
        VpnProtocol.VMESS -> buildVmessOutbound(server.rawUri)
      } ?: throw IllegalArgumentException("Invalid ${server.protocol.displayName} link")

    val root = JSONObject()
    root.put("log", JSONObject().put("loglevel", "warning"))
    root.put("stats", JSONObject())
    root.put(
      "policy",
      JSONObject()
        .put(
          "system",
          JSONObject()
            .put("statsOutboundUplink", true)
            .put("statsOutboundDownlink", true),
        ),
    )

    root.put(
      "dns",
      JSONObject()
        .put("servers", JSONArray().put("1.1.1.1").put("8.8.8.8")),
    )

    val sniffing =
      JSONObject()
        .put("enabled", true)
        .put("destOverride", JSONArray().put("http").put("tls").put("quic"))
        .put("routeOnly", false)

    val inbounds = JSONArray()

    if (includeTunInbound) {
      val tunInbound =
        JSONObject()
          .put("tag", "tun")
          .put("port", 0)
          .put("protocol", "tun")
          .put(
            "settings",
            JSONObject()
              .put("name", "tun0")
              .put("MTU", tunMtu),
          )
          .put("sniffing", sniffing)
      inbounds.put(tunInbound)
    }

    val socksInbound =
      JSONObject()
        .put("tag", "socks")
        .put("port", socksPort)
        .put("listen", "127.0.0.1")
        .put("protocol", "socks")
        .put("sniffing", sniffing)
        .put(
          "settings",
          JSONObject()
            .put("auth", "noauth")
            .put("udp", true),
        )

    val httpInbound =
      JSONObject()
        .put("tag", "http")
        .put("port", httpPort)
        .put("listen", "127.0.0.1")
        .put("protocol", "http")
        .put("sniffing", sniffing)
        .put("settings", JSONObject().put("allowTransparent", false))

    inbounds.put(socksInbound)
    inbounds.put(httpInbound)
    root.put("inbounds", inbounds)

    val directOutbound =
      JSONObject()
        .put("tag", "direct")
        .put("protocol", "freedom")
        .put("settings", JSONObject())

    val blockOutbound =
      JSONObject()
        .put("tag", "block")
        .put("protocol", "blackhole")
        .put("settings", JSONObject())

    root.put(
      "outbounds",
      JSONArray()
        .put(proxyOutbound)
        .put(directOutbound)
        .put(blockOutbound),
    )

    val privateCidrs =
      JSONArray()
        .put("10.0.0.0/8")
        .put("172.16.0.0/12")
        .put("192.168.0.0/16")
        .put("127.0.0.0/8")
        .put("169.254.0.0/16")
        .put("fc00::/7")
        .put("::1/128")

    val routing =
      JSONObject()
        .put("domainStrategy", "AsIs")
        .put(
          "rules",
          JSONArray()
            .put(
              JSONObject()
                .put("type", "field")
                .put("ip", privateCidrs)
                .put("outboundTag", "direct"),
            )
            .put(
              JSONObject()
                .put("type", "field")
                .put("port", "0-65535")
                .put("outboundTag", "proxy"),
            ),
        )

    root.put("routing", routing)
    return root.toString(2)
  }

  private fun parseVless(uriString: String): ParsedVless? {
    return runCatching {
      val hashIndex = uriString.indexOf('#')
      val remark =
        if (hashIndex != -1 && hashIndex < uriString.length - 1) {
          decodeUrlComponent(uriString.substring(hashIndex + 1))
        } else {
          ""
        }
      val withoutFragment = if (hashIndex != -1) uriString.substring(0, hashIndex) else uriString
      val uri = URI(withoutFragment)
      val uuid = uri.userInfo?.takeIf { it.isNotBlank() } ?: return null
      val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
      val port = uri.port.takeIf { it in 1..65535 } ?: return null
      val params = parseQueryParams(uri.rawQuery)
      ParsedVless(
        uuid = uuid,
        address = host,
        port = port,
        remark = remark,
        params = params,
      )
    }.getOrNull()
  }

  private fun parseVmess(uriString: String): ParsedVmess? {
    return runCatching {
      val payload = uriString.removePrefix("vmess://").removePrefix("VMESS://").trim()
      // Handle standard base64 JSON format (v2rayN)
      if (!payload.contains("@")) {
        val decoded = decodeBase64Flexible(payload)
        val json = JSONObject(decoded)
        val address = json.optString("add").trim()
        val id = json.optString("id").trim()
        val portStr = json.optString("port").ifBlank { json.optInt("port", 0).toString() }
        val port = portStr.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        if (address.isBlank() || id.isBlank()) return null

        val aid = json.optString("aid").toIntOrNull() ?: json.optInt("aid", 0)
        return ParsedVmess(
          id = id,
          address = address,
          port = port,
          alterId = aid,
          security = json.optString("scy", "auto").ifBlank { "auto" },
          network = json.optString("net", "tcp").ifBlank { "tcp" },
          headerType = json.optString("type", "none").ifBlank { "none" },
          host = json.optString("host", ""),
          path = json.optString("path", ""),
          tls = json.optString("tls", ""),
          sni = json.optString("sni", ""),
          fp = json.optString("fp", ""),
          alpn = json.optString("alpn", ""),
          remark = json.optString("ps", ""),
        )
      }

      // Fallback URI-style vmess://uuid@host:port?params#name
      val hashIndex = uriString.indexOf('#')
      val remark =
        if (hashIndex != -1 && hashIndex < uriString.length - 1) {
          decodeUrlComponent(uriString.substring(hashIndex + 1))
        } else {
          ""
        }
      val withoutFragment = if (hashIndex != -1) uriString.substring(0, hashIndex) else uriString
      val uri = URI(withoutFragment)
      val uuid = uri.userInfo?.takeIf { it.isNotBlank() } ?: return null
      val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
      val port = uri.port.takeIf { it in 1..65535 } ?: return null
      val params = parseQueryParams(uri.rawQuery)
      ParsedVmess(
        id = uuid,
        address = host,
        port = port,
        alterId = params["aid"]?.toIntOrNull() ?: 0,
        security = params["encryption"] ?: params["scy"] ?: "auto",
        network = params["type"] ?: "tcp",
        headerType = params["headerType"] ?: "none",
        host = params["host"] ?: "",
        path = params["path"] ?: "",
        tls = params["security"] ?: "",
        sni = params["sni"] ?: "",
        fp = params["fp"] ?: "",
        alpn = params["alpn"] ?: "",
        remark = remark,
      )
    }.getOrNull()
  }

  private fun buildVlessOutbound(rawUri: String): JSONObject? {
    val parsed = parseVless(rawUri) ?: return null
    val p = parsed.params

    val userObj =
      JSONObject()
        .put("id", parsed.uuid)
        .put("encryption", p["encryption"]?.ifBlank { "none" } ?: "none")
    val flow = p["flow"].orEmpty()
    if (flow.isNotBlank()) {
      userObj.put("flow", flow)
    }

    val vnextObj =
      JSONObject()
        .put("address", parsed.address)
        .put("port", parsed.port)
        .put("users", JSONArray().put(userObj))

    val streamSettings =
      buildStreamSettings(
        network = p["type"]?.lowercase()?.ifBlank { "tcp" } ?: "tcp",
        security = p["security"]?.lowercase()?.ifBlank { "none" } ?: "none",
        sni = p["sni"] ?: p["host"] ?: parsed.address,
        host = p["host"].orEmpty(),
        path = p["path"].orEmpty(),
        headerType = p["headerType"] ?: "none",
        serviceName = p["serviceName"] ?: p["path"].orEmpty(),
        grpcMode = p["mode"] ?: "gun",
        fingerprint = p["fp"].orEmpty(),
        alpn = p["alpn"].orEmpty(),
        allowInsecure = p["allowInsecure"] == "1" || p["allowInsecure"].equals("true", true),
        publicKey = p["pbk"].orEmpty(),
        shortId = p["sid"].orEmpty(),
        spiderX = p["spx"].orEmpty(),
        xhttpMode = p["mode"] ?: "auto",
      )

    return JSONObject()
      .put("tag", "proxy")
      .put("protocol", "vless")
      .put("settings", JSONObject().put("vnext", JSONArray().put(vnextObj)))
      .put("streamSettings", streamSettings)
  }

  private fun buildVmessOutbound(rawUri: String): JSONObject? {
    val parsed = parseVmess(rawUri) ?: return null

    val userObj =
      JSONObject()
        .put("id", parsed.id)
        .put("alterId", parsed.alterId)
        .put("security", parsed.security)

    val vnextObj =
      JSONObject()
        .put("address", parsed.address)
        .put("port", parsed.port)
        .put("users", JSONArray().put(userObj))

    val security = if (parsed.tls.equals("tls", ignoreCase = true)) "tls" else "none"
    val effectiveSni =
      parsed.sni.ifBlank { parsed.host.ifBlank { parsed.address } }

    val streamSettings =
      buildStreamSettings(
        network = parsed.network.lowercase().ifBlank { "tcp" },
        security = security,
        sni = effectiveSni,
        host = parsed.host,
        path = parsed.path,
        headerType = parsed.headerType,
        serviceName = parsed.path,
        grpcMode = if (parsed.headerType == "multi") "multi" else "gun",
        fingerprint = parsed.fp,
        alpn = parsed.alpn,
        allowInsecure = false,
        publicKey = "",
        shortId = "",
        spiderX = "",
        xhttpMode = "auto",
      )

    return JSONObject()
      .put("tag", "proxy")
      .put("protocol", "vmess")
      .put("settings", JSONObject().put("vnext", JSONArray().put(vnextObj)))
      .put("streamSettings", streamSettings)
  }

  private fun buildStreamSettings(
    network: String,
    security: String,
    sni: String,
    host: String,
    path: String,
    headerType: String,
    serviceName: String,
    grpcMode: String,
    fingerprint: String,
    alpn: String,
    allowInsecure: Boolean,
    publicKey: String,
    shortId: String,
    spiderX: String,
    xhttpMode: String,
  ): JSONObject {
    val stream = JSONObject()
    val normalizedNet =
      when (network) {
        "http" -> "h2"
        else -> network
      }
    stream.put("network", normalizedNet)
    stream.put("security", security)

    when (security) {
      "tls" -> {
        val tlsObj =
          JSONObject()
            .put("serverName", sni)
            .put("allowInsecure", allowInsecure)
        if (fingerprint.isNotBlank()) {
          tlsObj.put("fingerprint", fingerprint)
        }
        if (alpn.isNotBlank()) {
          val alpnArr = JSONArray()
          alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { alpnArr.put(it) }
          if (alpnArr.length() > 0) tlsObj.put("alpn", alpnArr)
        }
        stream.put("tlsSettings", tlsObj)
      }
      "reality" -> {
        val realityObj =
          JSONObject()
            .put("serverName", sni)
            .put("fingerprint", fingerprint.ifBlank { "chrome" })
            .put("publicKey", publicKey)
            .put("shortId", shortId)
            .put("spiderX", spiderX.ifBlank { "/" })
        stream.put("realitySettings", realityObj)
      }
    }

    when (normalizedNet) {
      "ws" -> {
        val wsObj = JSONObject().put("path", path.ifBlank { "/" })
        if (host.isNotBlank()) {
          wsObj.put("headers", JSONObject().put("Host", host))
        }
        stream.put("wsSettings", wsObj)
      }
      "httpupgrade" -> {
        val huObj = JSONObject().put("path", path.ifBlank { "/" })
        if (host.isNotBlank()) {
          huObj.put("host", host)
        }
        stream.put("httpupgradeSettings", huObj)
      }
      "xhttp", "splithttp" -> {
        val xObj =
          JSONObject()
            .put("path", path.ifBlank { "/" })
            .put("mode", xhttpMode.ifBlank { "auto" })
        if (host.isNotBlank()) {
          xObj.put("host", host)
        }
        stream.put("${normalizedNet}Settings", xObj)
      }
      "grpc" -> {
        val grpcObj =
          JSONObject()
            .put("serviceName", serviceName)
            .put("multiMode", grpcMode.equals("multi", ignoreCase = true))
        stream.put("grpcSettings", grpcObj)
      }
      "h2" -> {
        val h2Obj = JSONObject().put("path", path.ifBlank { "/" })
        if (host.isNotBlank()) {
          h2Obj.put("host", JSONArray().put(host))
        }
        stream.put("httpSettings", h2Obj)
      }
      "tcp" -> {
        if (headerType.equals("http", ignoreCase = true)) {
          val reqObj = JSONObject()
          reqObj.put("path", JSONArray().put(path.ifBlank { "/" }))
          if (host.isNotBlank()) {
            reqObj.put("headers", JSONObject().put("Host", JSONArray().put(host)))
          }
          stream.put(
            "tcpSettings",
            JSONObject()
              .put(
                "header",
                JSONObject()
                  .put("type", "http")
                  .put("request", reqObj),
              ),
          )
        }
      }
    }

    return stream
  }

  private fun parseQueryParams(rawQuery: String?): Map<String, String> {
    if (rawQuery.isNullOrBlank()) return emptyMap()
    return rawQuery.split("&").mapNotNull { pair ->
      val idx = pair.indexOf('=')
      if (idx <= 0) return@mapNotNull null
      val key = decodeUrlComponent(pair.substring(0, idx))
      val value = decodeUrlComponent(pair.substring(idx + 1))
      key to value
    }.toMap()
  }

  private fun decodeUrlComponent(value: String): String {
    return runCatching {
      URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    }.getOrDefault(value)
  }

  private fun decodeBase64Flexible(input: String): String {
    val clean = input.trim().replace("-", "+").replace("_", "/")
    val padded =
      when (clean.length % 4) {
        2 -> "$clean=="
        3 -> "$clean="
        else -> clean
      }
    val decoded = padded.decodeBase64() ?: throw IllegalArgumentException("Invalid Base64 VMess payload")
    return decoded.utf8()
  }

  private fun stableId(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
    return digest.take(12).joinToString("") { "%02x".format(it) }
  }
}
