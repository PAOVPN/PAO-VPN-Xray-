package com.example

import com.example.data.model.VpnProtocol
import com.example.data.parser.ServersJsonParser
import com.example.data.parser.V2RayLinkParser
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V2RayParserTest {

  @Test
  fun `parses vless link and builds valid xray config`() {
    val uri =
      "vless://11111111-2222-3333-4444-555555555555@sg.example.com:443?type=ws&security=tls&sni=sg.example.com&path=%2Fws#SG-01"
    val parsed = V2RayLinkParser.parseUri(uri)
    assertNotNull(parsed)
    assertEquals(VpnProtocol.VLESS, parsed!!.protocol)
    assertEquals("SG-01", parsed.name)
    assertEquals("sg.example.com", parsed.address)
    assertEquals(443, parsed.port)
    assertEquals("ws", parsed.transport)
    assertEquals("tls", parsed.security)

    val config = JSONObject(V2RayLinkParser.buildXrayConfigJson(parsed))
    val outbounds = config.getJSONArray("outbounds")
    val proxy = outbounds.getJSONObject(0)
    assertEquals("vless", proxy.getString("protocol"))
    val stream = proxy.getJSONObject("streamSettings")
    assertEquals("ws", stream.getString("network"))
    assertEquals("tls", stream.getString("security"))
    assertEquals("/ws", stream.getJSONObject("wsSettings").getString("path"))
  }

  @Test
  fun `parses vmess base64 link and builds valid xray config`() {
    val vmessJson =
      JSONObject()
        .put("v", "2")
        .put("ps", "JP-Tokyo")
        .put("add", "jp.example.com")
        .put("port", "8443")
        .put("id", "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")
        .put("aid", "0")
        .put("net", "ws")
        .put("path", "/vmess")
        .put("host", "jp.example.com")
        .put("tls", "tls")
        .toString()
    val encoded = vmessJson.encodeUtf8().base64()
    val uri = "vmess://$encoded"

    val parsed = V2RayLinkParser.parseUri(uri)
    assertNotNull(parsed)
    assertEquals(VpnProtocol.VMESS, parsed!!.protocol)
    assertEquals("JP-Tokyo", parsed.name)
    assertEquals("jp.example.com", parsed.address)
    assertEquals(8443, parsed.port)

    val config = JSONObject(V2RayLinkParser.buildXrayConfigJson(parsed))
    val proxy = config.getJSONArray("outbounds").getJSONObject(0)
    assertEquals("vmess", proxy.getString("protocol"))
  }

  @Test
  fun `parses servers json wrapper and array payloads`() {
    val payload =
      """
      {
        "servers": [
          {
            "name": "Singapore Node",
            "country": "SG",
            "url": "vless://11111111-2222-3333-4444-555555555555@1.2.3.4:443?type=tcp&security=tls#ignored"
          }
        ]
      }
      """.trimIndent()
    val servers = ServersJsonParser.parse(payload)
    assertEquals(1, servers.size)
    assertEquals("Singapore Node", servers[0].name)
    assertEquals("SG", servers[0].countryCode)
    assertTrue(servers[0].rawUri.startsWith("vless://"))
  }
}
