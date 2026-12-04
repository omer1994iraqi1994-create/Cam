package com.example.data.local

data class VendorStreamTemplate(
    val brand: CameraBrand,
    val defaultRtspPort: Int,
    val defaultOnvifPort: Int,
    val onvifPtzPath: String,
    val mainStreamPath: String,
    val subStreamPath: String,
    val defaultProfileToken: String,
    val noteEn: String,
    val noteAr: String
)

/**
 * Industry-standard RTSP & ONVIF stream path templates for popular IP cameras,
 * DVRs, and NVRs (Hikvision, Dahua, Reolink, Uniview, Axis, TP-Link Tapo, Generic).
 */
object VendorTemplates {

    fun forBrand(brand: CameraBrand, channel: Int = 1): VendorStreamTemplate {
        val ch = channel.coerceIn(1, 64)
        val chPadded = ch.toString().padStart(2, '0')
        return when (brand) {
            CameraBrand.HIKVISION -> VendorStreamTemplate(
                brand = brand,
                defaultRtspPort = 554,
                defaultOnvifPort = 80,
                onvifPtzPath = "/onvif/PTZ",
                mainStreamPath = "/Streaming/Channels/${ch}01",
                subStreamPath = "/Streaming/Channels/${ch}02",
                defaultProfileToken = "Profile_$ch",
                noteEn = "Enable ONVIF & RTSP in Hikvision Web UI → Network → Advanced → Integration Protocol.",
                noteAr = "فعّل ONVIF وRTSP من واجهة Hikvision: الشبكة ← متقدم ← بروتوكول التكامل."
            )
            CameraBrand.DAHUA -> VendorStreamTemplate(
                brand = brand,
                defaultRtspPort = 554,
                defaultOnvifPort = 80,
                onvifPtzPath = "/onvif/ptz_service",
                mainStreamPath = "/cam/realmonitor?channel=$ch&subtype=0",
                subStreamPath = "/cam/realmonitor?channel=$ch&subtype=1",
                defaultProfileToken = "MediaProfile000",
                noteEn = "Works with Dahua IP cameras, XVR/DVR & NVR. subtype=0 is main, subtype=1 is sub.",
                noteAr = "متوافق مع كاميرات وأجهزة Dahua DVR/XVR/NVR. subtype=0 رئيسي و1 فرعي."
            )
            CameraBrand.REOLINK -> VendorStreamTemplate(
                brand = brand,
                defaultRtspPort = 554,
                defaultOnvifPort = 8000,
                onvifPtzPath = "/onvif/ptz_service",
                mainStreamPath = "/h264Preview_${chPadded}_main",
                subStreamPath = "/h264Preview_${chPadded}_sub",
                defaultProfileToken = "000",
                noteEn = "Enable RTSP (554) and ONVIF (8000) in Reolink client → Network → Server Settings.",
                noteAr = "فعّل RTSP (554) وONVIF (8000) من تطبيق Reolink ← الشبكة ← إعدادات الخادم."
            )
            CameraBrand.UNIVIEW -> VendorStreamTemplate(
                brand = brand,
                defaultRtspPort = 554,
                defaultOnvifPort = 80,
                onvifPtzPath = "/onvif/ptz_service",
                mainStreamPath = "/unicast/c$ch/s0/live",
                subStreamPath = "/unicast/c$ch/s1/live",
                defaultProfileToken = "Profile_$ch",
                noteEn = "Supports Uniview IP cameras and NVR channels (s0 = main, s1 = sub).",
                noteAr = "يدعم كاميرات وأجهزة Uniview NVR (s0 البث الرئيسي وs1 البث الفرعي)."
            )
            CameraBrand.AXIS -> VendorStreamTemplate(
                brand = brand,
                defaultRtspPort = 554,
                defaultOnvifPort = 80,
                onvifPtzPath = "/onvif/services",
                mainStreamPath = "/axis-media/media.amp?camera=$ch",
                subStreamPath = "/axis-media/media.amp?camera=$ch&resolution=640x360",
                defaultProfileToken = "profile_${ch}_h264",
                noteEn = "Create an ONVIF operator/admin account inside Axis device settings.",
                noteAr = "أنشئ حساب ONVIF من إعدادات كاميرا Axis."
            )
            CameraBrand.TAPO -> VendorStreamTemplate(
                brand = brand,
                defaultRtspPort = 554,
                defaultOnvifPort = 2020,
                onvifPtzPath = "/onvif/service",
                mainStreamPath = "/stream1",
                subStreamPath = "/stream2",
                defaultProfileToken = "profile_1",
                noteEn = "Create a local Camera Account in Tapo app → Advanced Settings → Camera Account.",
                noteAr = "أنشئ حساب كاميرا محلي من تطبيق Tapo ← الإعدادات المتقدمة ← حساب الكاميرا."
            )
            CameraBrand.GENERIC -> VendorStreamTemplate(
                brand = brand,
                defaultRtspPort = 554,
                defaultOnvifPort = 80,
                onvifPtzPath = "/onvif/ptz_service",
                mainStreamPath = "/stream1",
                subStreamPath = "/stream2",
                defaultProfileToken = "Profile_1",
                noteEn = "Standard ONVIF Profile S/T or custom RTSP/RTSPS/MJPEG stream path.",
                noteAr = "بروتوكول ONVIF القياسي أو مسار RTSP/RTSPS/MJPEG مخصص."
            )
        }
    }
}
