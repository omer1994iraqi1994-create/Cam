package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.MotionDetector
import com.example.core.media.QrCodeUtils
import com.example.core.network.OnvifDiscoveryEngine
import com.example.core.network.OnvifPtzClient
import com.example.core.notifications.AlertNotificationManager
import com.example.core.security.InputValidator
import com.example.core.security.KeystoreCryptoManager
import com.example.data.local.CameraBrand
import com.example.data.local.VendorTemplates
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmartCamCoreRobolectricTest {

    @Test
    fun localizedStringsResolveInEnglishAndArabic() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Smart Cam Pro", base.getString(R.string.app_name))

        val arConfig = Configuration(base.resources.configuration).apply {
            setLocale(Locale("ar"))
        }
        val arContext = base.createConfigurationContext(arConfig)
        assertEquals("Smart Cam Pro", arContext.getString(R.string.app_name))
        assertEquals("الرئيسية", arContext.getString(R.string.nav_dashboard))
    }

    @Test
    fun cryptoEncryptsSecretsAndHashesPasscodesSecurely() {
        val crypto = KeystoreCryptoManager("test_alias_v1")
        val secret = "CamP@ssw0rd!2026"
        val enc1 = crypto.encryptSecret(secret)
        val enc2 = crypto.encryptSecret(secret)
        assertTrue(enc1.startsWith("v1:"))
        assertNotEquals("Randomized IV must produce unique ciphertexts", enc1, enc2)
        assertEquals(secret, crypto.decryptSecret(enc1))
        assertEquals("", crypto.decryptSecret("v1:invalid:tampered"))

        val hash = crypto.hashPasscode("123456", iterations = 10_000)
        assertTrue(crypto.verifyPasscode("123456", hash))
        assertFalse(crypto.verifyPasscode("654321", hash))

        val backup = crypto.encryptWithPassphrase("""{"app":"SmartCamPro"}""", "StrongPass!99")
        assertTrue(backup.startsWith("scpro-enc-v1:"))
        assertEquals("""{"app":"SmartCamPro"}""", crypto.decryptWithPassphrase(backup, "StrongPass!99").getOrThrow())
        assertTrue(crypto.decryptWithPassphrase(backup, "WrongPass!").isFailure)
    }

    @Test
    fun inputValidatorParsesQrBlocksMetadataAndOmitsPasswordsInShareQr() {
        assertTrue(InputValidator.isValidHost("192.168.1.50"))
        assertTrue(InputValidator.isLoopbackOrMetadataHost("169.254.169.254"))
        assertFalse(InputValidator.isValidStreamUrl("javascript:alert(1)"))
        assertEquals("&lt;tag&gt;&amp;&quot;", InputValidator.escapeXml("<tag>&\""))

        val redacted = InputValidator.redactUrlCredentials("rtsp://admin:supersecret@192.168.1.50:554/stream1")
        assertFalse(redacted.contains("supersecret"))
        assertTrue(redacted.contains("admin:****@"))

        val parsedUri = InputValidator.parseCameraQrPayload(
            "rtsp://admin:pass@192.168.1.64:554/Streaming/Channels/101"
        ).getOrThrow()
        assertEquals("192.168.1.64", parsedUri.host)
        assertEquals(554, parsedUri.port)
        assertEquals("HIKVISION", parsedUri.brand)

        val sharePayload = InputValidator.buildShareQrPayload(
            name = "Front Gate",
            brand = "DAHUA",
            host = "192.168.1.77",
            port = 554,
            onvifPort = 80,
            protocol = "ONVIF",
            streamPath = "/cam/realmonitor?channel=1&subtype=0",
            subStreamPath = "/cam/realmonitor?channel=1&subtype=1",
            username = "viewer",
            channel = 1,
            shareToken = "tok_123",
            role = "VIEWER"
        )
        assertFalse("Share QR must not leak raw password field", sharePayload.contains("\"password\""))

        val bmp = QrCodeUtils.generateQrBitmap(sharePayload, 320)
        assertNotNull(bmp)
        val decoded = QrCodeUtils.decodeBitmap(bmp!!)
        assertEquals(sharePayload, decoded)
    }

    @Test
    fun onvifDiscoveryParsesProbeMatchAndEscapesWsSecurity() {
        val sampleMatch = """
            <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                        xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery">
              <s:Body>
                <d:ProbeMatches>
                  <d:ProbeMatch>
                    <d:XAddrs>http://192.168.1.88:8000/onvif/device_service</d:XAddrs>
                    <d:Scopes>onvif://www.onvif.org/name/Reolink%20RLC-823A onvif://www.onvif.org/Profile/Streaming onvif://www.onvif.org/type/ptz</d:Scopes>
                  </d:ProbeMatch>
                </d:ProbeMatches>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val device = OnvifDiscoveryEngine.parseProbeMatch(sampleMatch, "192.168.1.88")
        assertNotNull(device)
        assertEquals("REOLINK", device!!.brand)
        assertEquals(8000, device.onvifPort)
        assertTrue(device.supportsPtz)
        assertEquals("Reolink RLC-823A", device.name)

        val wsHeader = OnvifPtzClient().buildWsSecurityHeader("admin<test>", "secret")
        assertTrue(wsHeader.contains("admin&lt;test&gt;"))
        assertTrue(wsHeader.contains("PasswordDigest"))
    }

    @Test
    fun motionDetectorFiltersNoiseAndGlobalExposureSwitches() {
        val detector = MotionDetector(gridCols = 4, gridRows = 4)
        val base = FloatArray(16) { 100f }

        // 1. Steady scene
        val steady = detector.compareLumaGrids(base, base.copyOf(), 70, 5_000L, true, 10_000L)
        assertFalse(steady.motionDetected)

        // 2. Micro-noise (1 block) filtered as false alarm
        val noise = base.copyOf().also { it[0] = 200f }
        val noiseRes = detector.compareLumaGrids(base, noise, 70, 5_000L, true, 11_000L)
        assertFalse(noiseRes.motionDetected)
        assertTrue(noiseRes.suppressedAsFalseAlarm)

        // 3. Global IR switch (all blocks jump) filtered as false alarm
        val irSwitch = FloatArray(16) { 210f }
        val irRes = detector.compareLumaGrids(base, irSwitch, 70, 5_000L, true, 12_000L)
        assertFalse(irRes.motionDetected)
        assertTrue(irRes.suppressedAsFalseAlarm)

        // 4. Genuine localized motion (5 blocks)
        val moving = base.copyOf().apply { for (i in 0..4) this[i] = 180f }
        val motionRes = detector.compareLumaGrids(base, moving, 70, 5_000L, true, 20_000L)
        assertTrue(motionRes.motionDetected)

        // 5. Cooldown suppresses rapid duplicate
        val dupRes = detector.compareLumaGrids(base, moving, 70, 5_000L, true, 21_000L)
        assertFalse(dupRes.motionDetected)
        assertTrue(dupRes.suppressedAsFalseAlarm)
    }

    @Test
    fun vendorTemplatesAndOvernightNotificationScheduleAreAccurate() {
        val hik = VendorTemplates.forBrand(CameraBrand.HIKVISION, channel = 3)
        assertEquals("/Streaming/Channels/301", hik.mainStreamPath)
        assertEquals("/Streaming/Channels/302", hik.subStreamPath)

        val dahua = VendorTemplates.forBrand(CameraBrand.DAHUA, channel = 2)
        assertEquals("/cam/realmonitor?channel=2&subtype=0", dahua.mainStreamPath)

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val notif = AlertNotificationManager(ctx)
        val calLate = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 23) }.timeInMillis
        val calEarly = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 5) }.timeInMillis
        val calNoon = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 13) }.timeInMillis
        assertTrue(notif.isWithinSchedule(true, 22, 7, 0b1111111, calLate))
        assertTrue(notif.isWithinSchedule(true, 22, 7, 0b1111111, calEarly))
        assertFalse(notif.isWithinSchedule(true, 22, 7, 0b1111111, calNoon))
    }
}
