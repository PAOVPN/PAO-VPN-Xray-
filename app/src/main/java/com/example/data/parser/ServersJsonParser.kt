package com.example.data.parser

import com.example.data.model.ServerConfig
import okio.ByteString.Companion.decodeBase64
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

object ServersJsonParser {

  /**
   * Parses remote server payloads from PAO-TM-VPN servers.json or compatible formats:
   * - JSON Array of server objects: [{"name": "...", "link"/"url"/"uri"/"config": "vless://...", "country": "..."}]
   * - JSON Object wrapping an array: {"servers": [...]} / {"data": [...]} / {"nodes": [...]} / {"list": [...]}
   * - JSON Array of raw strings: ["vless://...", "vmess://..."]
   * - Plain-text or Base64 subscription lists of vless:// / vmess:// lines
   */
  fun parse(rawPayload: String): List<ServerConfig> {
    val trimmed = rawPayload.trim()
    if (trimmed.isEmpty()) return emptyList()

    val parsedFromJson =
      runCatching {
        val token = JSONTokener(trimmed).nextValue()
        when (token) {
          is JSONArray -> parseJsonArray(token)
          is JSONObject -> parseJsonObject(token)
          else -> emptyList()
        }
      }.getOrDefault(emptyList())

    if (parsedFromJson.isNotEmpty()) {
      return parsedFromJson.distinctBy { it.id }
    }

    // Fallback: plain lines or base64-encoded subscription lines
    val lines = extractUriLines(trimmed)
    return lines
      .mapNotNull { line -> V2RayLinkParser.parseUri(line) }
      .distinctBy { it.id }
  }

  private fun parseJsonObject(obj: JSONObject): List<ServerConfig> {
    val candidateKeys = listOf("servers", "data", "nodes", "list", "items", "configs", "proxies")
    for (key in candidateKeys) {
      val arr = obj.optJSONArray(key)
      if (arr != null) {
        val result = parseJsonArray(arr)
        if (result.isNotEmpty()) return result
      }
    }
    // Single server object fallback
    val single = parseServerObject(obj)
    return if (single != null) listOf(single) else emptyList()
  }

  private fun parseJsonArray(array: JSONArray): List<ServerConfig> {
    val results = mutableListOf<ServerConfig>()
    for (i in 0 until array.length()) {
      val item = array.opt(i) ?: continue
      when (item) {
        is String -> {
          V2RayLinkParser.parseUri(item)?.let { results.add(it) }
        }
        is JSONObject -> {
          parseServerObject(item)?.let { results.add(it) }
        }
      }
    }
    return results
  }

  private fun parseServerObject(obj: JSONObject): ServerConfig? {
    val name =
      firstNonBlank(
        obj.optString("name"),
        obj.optString("title"),
        obj.optString("remark"),
        obj.optString("remarks"),
        obj.optString("ps"),
        obj.optString("serverName"),
        obj.optString("label"),
      )

    val country =
      firstNonBlank(
        obj.optString("country"),
        obj.optString("countryCode"),
        obj.optString("flag"),
        obj.optString("region"),
        obj.optString("code"),
        obj.optString("location"),
      )

    val uriCandidate =
      firstNonBlank(
        obj.optString("link"),
        obj.optString("url"),
        obj.optString("uri"),
        obj.optString("config"),
        obj.optString("vless"),
        obj.optString("vmess"),
        obj.optString("server_uri"),
        obj.optString("address_uri"),
        obj.optString("server").takeIf {
          it.startsWith("vless://", ignoreCase = true) ||
            it.startsWith("vmess://", ignoreCase = true)
        },
      )

    if (!uriCandidate.isNullOrBlank()) {
      return V2RayLinkParser.parseUri(
        rawUri = uriCandidate,
        overrideName = name,
        overrideCountry = country,
        isCustom = false,
      )
    }

    // Structured JSON fields fallback (protocol + address + port + uuid)
    val protocol = obj.optString("protocol").lowercase()
    val address = firstNonBlank(obj.optString("address"), obj.optString("host"), obj.optString("add")) ?: return null
    val port = obj.optInt("port", 0).takeIf { it in 1..65535 } ?: return null
    val uuid = firstNonBlank(obj.optString("uuid"), obj.optString("id")) ?: return null

    if (protocol == "vless" || protocol.isBlank()) {
      val type = firstNonBlank(obj.optString("network"), obj.optString("net"), obj.optString("type")) ?: "tcp"
      val security = firstNonBlank(obj.optString("security"), obj.optString("tls")) ?: "none"
      val sni = obj.optString("sni")
      val path = obj.optString("path")
      val wsHost = obj.optString("wsHost", obj.optString("hostHeader"))
      val fp = obj.optString("fp")
      val pbk = obj.optString("pbk")
      val sid = obj.optString("sid")
      val flow = obj.optString("flow")
      val queryParts = buildList {
        add("type=$type")
        add("security=$security")
        if (sni.isNotBlank()) add("sni=$sni")
        if (path.isNotBlank()) add("path=$path")
        if (wsHost.isNotBlank()) add("host=$wsHost")
        if (fp.isNotBlank()) add("fp=$fp")
        if (pbk.isNotBlank()) add("pbk=$pbk")
        if (sid.isNotBlank()) add("sid=$sid")
        if (flow.isNotBlank()) add("flow=$flow")
      }.joinToString("&")
      val builtUri = "vless://$uuid@$address:$port?$queryParts#${name ?: address}"
      return V2RayLinkParser.parseUri(
        rawUri = builtUri,
        overrideName = name,
        overrideCountry = country,
        isCustom = false,
      )
    }

    return null
  }

  private fun extractUriLines(payload: String): List<String> {
    val directLines =
      payload
        .lines()
        .map { it.trim() }
        .filter { it.startsWith("vless://", true) || it.startsWith("vmess://", true) }
    if (directLines.isNotEmpty()) return directLines

    return runCatching {
      val clean = payload.trim().replace("-", "+").replace("_", "/")
      val padded =
        when (clean.length % 4) {
          2 -> "$clean=="
          3 -> "$clean="
          else -> clean
        }
      val decoded = padded.decodeBase64()?.utf8() ?: return emptyList()
      decoded
        .lines()
        .map { it.trim() }
        .filter { it.startsWith("vless://", true) || it.startsWith("vmess://", true) }
    }.getOrDefault(emptyList())
  }

  private fun firstNonBlank(vararg values: String?): String? =
    values.firstOrNull { !it.isNullOrBlank() && it != "null" }?.trim()
}
