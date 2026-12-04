package com.example

import com.example.core.ai.MotionDetector
import com.example.core.network.OnvifDiscoveryEngine
import com.example.core.security.BarcodeParseResult
import com.example.core.security.InputValidator
import com.example.data.local.CameraBrand
import com.example.data.local.VendorTemplates
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SmartCamUnitTest {

    @Test
    fun inputValidatorValidatesHostsUrlsAndEscapesXml() {
        assertTrue(InputValidator.isValidHost("192.168.1.50"))
        assertTrue(InputValidator.isValidHost("cam-office.local"))
        assertFalse(InputValidator.isValidHost("192.168.1.50/evil"))
        assertFalse(InputValidator.isValidHost("bad..host"))
        assertTrue(InputValidator.isLoopbackOrMetadataHost("169.254.169.254"))
        assertTrue(InputValidator.isLocalPrivateHost("192.168.10.2"))
        assertTrue(InputValidator.isLocalPrivateHost("10.0.0.5"))
        assertTrue(InputValidator.isLocalPrivateHost("172.16.4.9"))
        assertFalse(InputValidator.isLocalPrivateHost("8.8.8.8"))

        assertTrue(InputValidator.isValidStreamUrl("rtsp://192.168.1.10:554/stream1"))
        assertTrue(InputValidator.isValidStreamUrl("rtsps://relay.example.com:322/cam1"))
        assertFalse(InputValidator.isValidStreamUrl("javascript:alert(1)"))
        assertFalse(InputValidator.isValidStreamUrl("file:///etc/passwd"))

        assertEquals("&lt;user&gt;&amp;&quot;&apos;", InputValidator.escapeXml("<user>&\"'"))

        val redacted = InputValidator.redactUrlCredentials("rtsp://admin:MySecret123@192.168.1.50:554/stream1")
        assertFalse(redacted.contains("MySecret123"))
        assertTrue(redacted.contains("admin:****@"))
    }

    @Test
    fun inputValidatorConfinesFilesToBaseDirectory() {
        val base = File(System.getProperty("java.io.tmpdir"), "smartcam_base")
        val inside = File(base, "snap_01.jpg")
        val traversal = File(base, "../escape.jpg")
        assertTrue(InputValidator.isFileConfinedToDir(inside, base))
        assertFalse(InputValidator.isFileConfinedToDir(traversal, base))
    }

    @Test
    fun qrPayloadParserHandlesRtspUriAndKeyValueAndRejectsUnsupported() {
        val parsedUri = InputValidator.parseCameraQrPayload(
            "rtsp://admin:pass@192.168.1.64:554/Streaming/Channels/101"
        ).getOrThrow()
        assertEquals("192.168.1.64", parsedUri.host)
        assertEquals(554, parsedUri.port)
        assertEquals("HIKVISION", parsedUri.brand)
        assertEquals("/Streaming/Channels/101", parsedUri.streamPath)

        val parsedKv = InputValidator.parseCameraQrPayload(
            "IP=192.168.1.70;PORT=554;BRAND=DAHUA;USER=viewer;CH=4"
        ).getOrThrow()
        assertEquals("192.168.1.70", parsedKv.host)
        assertEquals("DAHUA", parsedKv.brand)
        assertEquals(4, parsedKv.channel)

        assertTrue(InputValidator.parseCameraQrPayload("rtsp://169.254.169.254:554/latest").isFailure)
        assertTrue(InputValidator.parseCameraQrPayload("SN-CLOUD-ONLY-999").isFailure)
    }

    @Test
    fun onvifDiscoveryProbeAndMatchParsingWorkCorrectly() {
        val probe = OnvifDiscoveryEngine.buildWsDiscoveryProbeXml("test-uuid-123")
        assertTrue(probe.contains("uuid:test-uuid-123"))
        assertTrue(probe.contains("dn:NetworkVideoTransmitter"))

        val xml = """
            <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                        xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery">
              <s:Body>
                <d:ProbeMatches>
                  <d:ProbeMatch>
                    <d:XAddrs>http://192.168.1.88:8000/onvif/device_service</d:XAddrs>
                    <d:Scopes>onvif://www.onvif.org/name/Reolink%20RLC-823A onvif://www.onvif.org/type/ptz</d:Scopes>
                  </d:ProbeMatch>
                </d:ProbeMatches>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val dev = OnvifDiscoveryEngine.parseProbeMatch(xml, "192.168.1.88")
        assertNotNull(dev)
        assertEquals("REOLINK", dev!!.brand)
        assertEquals(8000, dev.onvifPort)
        assertTrue(dev.supportsPtz)
        assertEquals("Reolink RLC-823A", dev.name)
    }

    @Test
    fun motionDetectorDetectsRealMovementAndRejectsFalseAlarms() {
        val detector = MotionDetector(gridCols = 4, gridRows = 4)
        val base = FloatArray(16) { 100f }

        assertFalse(detector.compareLumaGrids(base, base.copyOf(), 70, 5_000L, true, 10_000L).motionDetected)

        val singleBlockNoise = base.copyOf().also { it[0] = 200f }
        val noiseRes = detector.compareLumaGrids(base, singleBlockNoise, 70, 5_000L, true, 11_000L)
        assertFalse(noiseRes.motionDetected)
        assertTrue(noiseRes.suppressedAsFalseAlarm)

        val irSwitch = FloatArray(16) { 215f }
        val irRes = detector.compareLumaGrids(base, irSwitch, 70, 5_000L, true, 12_000L)
        assertFalse(irRes.motionDetected)
        assertTrue(irRes.suppressedAsFalseAlarm)

        val realMotion = base.copyOf().apply { for (i in 0..4) this[i] = 185f }
        assertTrue(detector.compareLumaGrids(base, realMotion, 70, 5_000L, true, 20_000L).motionDetected)

        val cooldownDup = detector.compareLumaGrids(base, realMotion, 70, 5_000L, true, 22_000L)
        assertFalse(cooldownDup.motionDetected)
        assertTrue(cooldownDup.suppressedAsFalseAlarm)
    }

    @Test
    fun vendorTemplatesGenerateAccurateRtspPathsForDvrNvrChannels() {
        val hik = VendorTemplates.forBrand(CameraBrand.HIKVISION, channel = 4)
        assertEquals("/Streaming/Channels/401", hik.mainStreamPath)
        assertEquals("/Streaming/Channels/402", hik.subStreamPath)

        val dahua = VendorTemplates.forBrand(CameraBrand.DAHUA, channel = 2)
        assertEquals("/cam/realmonitor?channel=2&subtype=0", dahua.mainStreamPath)
        assertEquals("/cam/realmonitor?channel=2&subtype=1", dahua.subStreamPath)

        val reolink = VendorTemplates.forBrand(CameraBrand.REOLINK, channel = 1)
        assertEquals(8000, reolink.defaultOnvifPort)
        assertEquals("/h264Preview_01_main", reolink.mainStreamPath)
    }

    @Test
    fun parseAnyBarcodeHandlesVendorStickers1dSerialsAndEncryptedEnvelopes() {
        // Hikvision / EZVIZ multi-line sticker
        val hikRaw = "C12345678\nABCDEF\nDS-2CD2143G2-I"
        val hik = InputValidator.parseAnyBarcode(hikRaw, "QR_CODE").getOrThrow()
        assertTrue(hik is BarcodeParseResult.HardwareSticker)
        val hikSticker = (hik as BarcodeParseResult.HardwareSticker).sticker
        assertEquals("HIKVISION", hikSticker.brand)
        assertEquals("DS-2CD2143G2-I", hikSticker.model)
        assertEquals("C12345678", hikSticker.serialNumber)
        assertEquals("ABCDEF", hikSticker.verificationCode)

        // Dahua / Imou sticker with NVR model inference
        val dahuaRaw = "{SN:8J01234PAZ12345,DT:XVR5104HS-I3,SC:L29X88}"
        val dahua = InputValidator.parseAnyBarcode(dahuaRaw, "QR_CODE").getOrThrow()
        assertTrue(dahua is BarcodeParseResult.HardwareSticker)
        val dahuaSticker = (dahua as BarcodeParseResult.HardwareSticker).sticker
        assertEquals("DAHUA", dahuaSticker.brand)
        assertEquals("8J01234PAZ12345", dahuaSticker.serialNumber)
        assertEquals("XVR5104HS-I3", dahuaSticker.model)
        assertEquals("L29X88", dahuaSticker.verificationCode)
        assertEquals("DVR", dahuaSticker.suggestedDeviceType)

        // Reolink 16-char UID
        val reolink = InputValidator.parseAnyBarcode("95270001A2B3C4D5", "QR_CODE").getOrThrow()
        assertTrue(reolink is BarcodeParseResult.HardwareSticker)
        assertEquals("REOLINK", (reolink as BarcodeParseResult.HardwareSticker).sticker.brand)

        // Plain 1D linear CODE_128 serial barcode
        val linear = InputValidator.parseAnyBarcode("SN20260498123", "CODE_128").getOrThrow()
        assertTrue(linear is BarcodeParseResult.HardwareSticker)
        val linearSticker = (linear as BarcodeParseResult.HardwareSticker).sticker
        assertEquals("SN20260498123", linearSticker.serialNumber)
        assertEquals("CODE_128", linearSticker.barcodeFormat)

        // Encrypted pairing bundle prefix
        val enc = InputValidator.parseAnyBarcode("scpro-enc-v1:120000:c2FsdA==:aXY=:Y2lwaGVy", "QR_CODE").getOrThrow()
        assertTrue(enc is BarcodeParseResult.EncryptedBundle)

        // Direct RTSP URI and metadata host rejection
        val direct = InputValidator.parseAnyBarcode("rtsp://admin:secret@192.168.1.55:554/cam/realmonitor?channel=1&subtype=0", "QR_CODE").getOrThrow()
        assertTrue(direct is BarcodeParseResult.SingleCamera)
        assertEquals("DAHUA", (direct as BarcodeParseResult.SingleCamera).camera.brand)

        assertTrue(InputValidator.parseAnyBarcode("rtsp://169.254.169.254:554/latest/meta-data", "QR_CODE").isFailure)
        assertTrue(InputValidator.parseAnyBarcode("   ", "QR_CODE").isFailure)
    }
}
