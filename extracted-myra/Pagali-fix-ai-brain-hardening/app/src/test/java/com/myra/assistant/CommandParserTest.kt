package com.myra.assistant

import com.myra.assistant.ai.CommandParser
import com.myra.assistant.model.AppCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CommandParserTest {

    @Test
    fun `parses open app in hinglish and english`() {
        val c1 = CommandParser.parse("YouTube kholo")
        assertNotNull(c1)
        assertEquals(AppCommand.OPEN_APP, c1?.type)
        assertEquals("YouTube", c1?.params?.get("app_name"))

        val c2 = CommandParser.parse("open Spotify")
        assertEquals(AppCommand.OPEN_APP, c2?.type)
        assertEquals("Spotify", c2?.params?.get("app_name"))
    }

    @Test
    fun `parses close app and navigation commands`() {
        assertEquals(AppCommand.CLOSE_APP, CommandParser.parse("WhatsApp band karo")?.type)
        assertEquals(AppCommand.CLOSE_APP, CommandParser.parse("close Instagram")?.type)
        assertEquals(AppCommand.GO_BACK, CommandParser.parse("go back")?.type)
        assertEquals(AppCommand.SCROLL_DOWN, CommandParser.parse("scroll down")?.type)
    }

    @Test
    fun `strips mixed script MYRA wake phrases before parsing commands`() {
        assertEquals(AppCommand.FLASHLIGHT_ON, CommandParser.parse("Hey मायरा, टॉर्च चालू करो")?.type)
        assertEquals(AppCommand.FLASHLIGHT_OFF, CommandParser.parse("हे MYRA टॉर्च बंद करो")?.type)
        assertEquals(AppCommand.VOLUME_UP, CommandParser.parse("Hi मायरा आवाज़ बढ़ाओ")?.type)
    }

    @Test
    fun `parses calls sms whatsapp and prime contacts`() {
        val prime0 = CommandParser.parse("mere close friend ko call karo")
        assertEquals(AppCommand.PRIME_CALL, prime0?.type)
        assertEquals("0", prime0?.params?.get("index"))

        val prime1 = CommandParser.parse("call my second contact")
        assertEquals(AppCommand.PRIME_CALL, prime1?.type)
        assertEquals("1", prime1?.params?.get("index"))

        val loveMsg = CommandParser.parse("meri jaan ko msg karo")
        assertEquals(AppCommand.PRIME_MSG, loveMsg?.type)

        val call = CommandParser.parse("Rahul ko call karo")
        assertEquals(AppCommand.CALL, call?.type)
        assertEquals("Rahul", call?.params?.get("target"))


        val whatsappCall1 = CommandParser.parse("WhatsApp par papa ko call karo")
        assertEquals(AppCommand.WHATSAPP_CALL, whatsappCall1?.type)
        assertEquals("papa", whatsappCall1?.params?.get("target"))

        val whatsappCall2 = CommandParser.parse("papa ko WhatsApp par voice call karo")
        assertEquals(AppCommand.WHATSAPP_CALL, whatsappCall2?.type)
        assertEquals("papa", whatsappCall2?.params?.get("target"))

        val hindiSimCall = CommandParser.parse("पापा को कॉल करो")
        assertEquals(AppCommand.CALL, hindiSimCall?.type)
        assertEquals("पापा", hindiSimCall?.params?.get("target"))

        val romanHindiSimCall = CommandParser.parse("Hey MYRA, papa ko phone lagao")
        assertEquals(AppCommand.CALL, romanHindiSimCall?.type)
        assertEquals("papa", romanHindiSimCall?.params?.get("target"))

        val myraPrefixCall = CommandParser.parse("मायरा कॉल ज्योति")
        assertEquals(AppCommand.CALL, myraPrefixCall?.type)
        assertEquals("ज्योति", myraPrefixCall?.params?.get("target"))

        val myraRomanPrefixCall = CommandParser.parse("Myra call Jyoti")
        assertEquals(AppCommand.CALL, myraRomanPrefixCall?.type)
        assertEquals("Jyoti", myraRomanPrefixCall?.params?.get("target"))

        val homeContactCall = CommandParser.parse("Myra call home")
        assertEquals(AppCommand.CALL, homeContactCall?.type)
        assertEquals("home", homeContactCall?.params?.get("target"))

        val nitishContactCall = CommandParser.parse("मायरा कॉल नितिश")
        assertEquals(AppCommand.CALL, nitishContactCall?.type)
        assertEquals("नितिश", nitishContactCall?.params?.get("target"))

        val honorificCall = CommandParser.parse("Shambhu bhaiya ko call karo")
        assertEquals(AppCommand.CALL, honorificCall?.type)
        assertEquals("Shambhu bhaiya", honorificCall?.params?.get("target"))

        val hindiSms = CommandParser.parse("ज्योति को मैसेज करो")
        assertEquals(AppCommand.SMS, hindiSms?.type)
        assertEquals("ज्योति", hindiSms?.params?.get("target"))
        assertEquals("", hindiSms?.params?.get("message"))

        val hindiSmsReverse = CommandParser.parse("मैसेज करो ज्योति को")
        assertEquals(AppCommand.SMS, hindiSmsReverse?.type)
        assertEquals("ज्योति", hindiSmsReverse?.params?.get("target"))

        val sms = CommandParser.parse("SMS bhejo Aman ko Hello bhai")
        assertEquals(AppCommand.SMS, sms?.type)
        assertEquals("Aman", sms?.params?.get("target"))

        val wa = CommandParser.parse("WhatsApp karo Neha ko Hi")
        assertEquals(AppCommand.WHATSAPP_MSG, wa?.type)
        assertEquals("Neha", wa?.params?.get("target"))

        val hindiWhatsApp = CommandParser.parse("पापा को WhatsApp पर मैसेज भेजो कि मैं घर पहुँच गया हूँ")
        assertEquals(AppCommand.WHATSAPP_MSG, hindiWhatsApp?.type)
        assertEquals("पापा", hindiWhatsApp?.params?.get("target"))
        assertEquals("मैं घर पहुँच गया हूँ", hindiWhatsApp?.params?.get("message"))

        val romanWhatsApp = CommandParser.parse("Hey MYRA, papa ko WhatsApp par message bhejo ki main ghar pahunch gaya")
        assertEquals(AppCommand.WHATSAPP_MSG, romanWhatsApp?.type)
        assertEquals("papa", romanWhatsApp?.params?.get("target"))
        assertEquals("main ghar pahunch gaya", romanWhatsApp?.params?.get("message"))

        val englishWhatsApp = CommandParser.parse("send WhatsApp message to Neha saying I will be late")
        assertEquals(AppCommand.WHATSAPP_MSG, englishWhatsApp?.type)
        assertEquals("Neha", englishWhatsApp?.params?.get("target"))
        assertEquals("I will be late", englishWhatsApp?.params?.get("message"))
    }

    @Test
    fun `parses YouTube play requests before generic app launch`() {
        val hinglish = CommandParser.parse("Hey MYRA open YouTube play romantic songs")
        assertEquals(AppCommand.YOUTUBE_SEARCH_PLAY, hinglish?.type)
        assertEquals("romantic songs", hinglish?.params?.get("query"))

        val english = CommandParser.parse("play Arijit Singh songs on YouTube")
        assertEquals(AppCommand.YOUTUBE_SEARCH_PLAY, english?.type)
        assertEquals("Arijit Singh songs", english?.params?.get("query"))

        val hindi = CommandParser.parse("यूट्यूब पर रोमांटिक गाने चलाओ")
        assertEquals(AppCommand.YOUTUBE_SEARCH_PLAY, hindi?.type)
        assertEquals("रोमांटिक गाने", hindi?.params?.get("query"))

        assertEquals(AppCommand.OPEN_APP, CommandParser.parse("open YouTube")?.type)
    }

    @Test
    fun `parses visible social screen read requests`() {
        assertEquals(AppCommand.SOCIAL_READ_SCREEN, CommandParser.parse("read social screen")?.type)
        assertEquals(AppCommand.SOCIAL_READ_SCREEN, CommandParser.parse("इंस्टाग्राम स्क्रीन पढ़ो")?.type)
    }

    @Test
    fun `parses guarded social post Like requests in Hindi and English`() {
        assertEquals(AppCommand.SOCIAL_LIKE_POST, CommandParser.parse("like this post")?.type)
        assertEquals(AppCommand.SOCIAL_LIKE_POST, CommandParser.parse("post like karo")?.type)
        assertEquals(AppCommand.SOCIAL_LIKE_POST, CommandParser.parse("इस पोस्ट को लाइक करो")?.type)
    }

    @Test
    fun `parses guarded Instagram and Facebook direct messages`() {
        val english = CommandParser.parse("send instagram message to Neha saying I will call you")
        assertEquals(AppCommand.SOCIAL_SEND_MESSAGE, english?.type)
        assertEquals("Neha", english?.params?.get("target"))
        assertEquals("I will call you", english?.params?.get("message"))

        val romanHindi = CommandParser.parse("Neha ko instagram par message bhejo ki main aa raha hoon")
        assertEquals(AppCommand.SOCIAL_SEND_MESSAGE, romanHindi?.type)
        assertEquals("Neha", romanHindi?.params?.get("target"))
        assertEquals("main aa raha hoon", romanHindi?.params?.get("message"))

        val hindi = CommandParser.parse("नेहा को इंस्टाग्राम पर मैसेज भेजो कि मैं आ रही हूँ")
        assertEquals(AppCommand.SOCIAL_SEND_MESSAGE, hindi?.type)
        assertEquals("नेहा", hindi?.params?.get("target"))
        assertEquals("मैं आ रही हूँ", hindi?.params?.get("message"))
    }

    @Test
    fun `parses device controls maps parking and scanner`() {
        assertEquals(AppCommand.FLASHLIGHT_ON, CommandParser.parse("torch on karo")?.type)
        assertEquals(AppCommand.FLASHLIGHT_OFF, CommandParser.parse("flashlight off")?.type)
        assertEquals(AppCommand.VOLUME_UP, CommandParser.parse("volume badhao")?.type)
        assertEquals(AppCommand.VOLUME_DOWN, CommandParser.parse("volume down")?.type)
        assertEquals(AppCommand.SET_DEVICE_SETTING, CommandParser.parse("WiFi on karo")?.type)
        assertEquals("wifi", CommandParser.parse("WiFi on karo")?.params?.get("setting"))
        assertEquals("true", CommandParser.parse("WiFi on karo")?.params?.get("enabled"))
        assertEquals(AppCommand.SET_DEVICE_SETTING, CommandParser.parse("Bluetooth off kar do")?.type)
        assertEquals("false", CommandParser.parse("Bluetooth off kar do")?.params?.get("enabled"))
        assertEquals(AppCommand.WIFI_SETTINGS, CommandParser.parse("WiFi settings kholo")?.type)
        assertEquals(AppCommand.BLUETOOTH_SETTINGS, CommandParser.parse("Bluetooth settings kholo")?.type)

        val nav = CommandParser.parse("navigate to India Gate")
        assertEquals(AppCommand.NAVIGATE_MAPS, nav?.type)
        assertEquals("India Gate", nav?.params?.get("destination"))

        assertEquals(AppCommand.SAVE_PARKING, CommandParser.parse("parking save karo")?.type)
        assertEquals(AppCommand.FIND_PARKING, CommandParser.parse("find my car")?.type)
        assertEquals(AppCommand.SCAN_BARCODE, CommandParser.parse("barcode scan karo")?.type)
        assertEquals(AppCommand.CAMERA_VISION, CommandParser.parse("camera kholo")?.type)
        assertEquals(AppCommand.CAMERA_VISION, CommandParser.parse("take photo")?.type)

        // Native Hindi commands must reach the same structured actions.
        assertEquals(AppCommand.FLASHLIGHT_ON, CommandParser.parse("टॉर्च चालू करो")?.type)
        assertEquals(AppCommand.FLASHLIGHT_OFF, CommandParser.parse("टॉर्च बंद करो")?.type)
        assertEquals(AppCommand.VOLUME_UP, CommandParser.parse("आवाज़ बढ़ाओ")?.type)
        assertEquals(AppCommand.VOLUME_DOWN, CommandParser.parse("आवाज़ कम करो")?.type)
        assertEquals(AppCommand.WIFI_SETTINGS, CommandParser.parse("वाई-फाई सेटिंग खोलो")?.type)
        assertEquals(AppCommand.BLUETOOTH_SETTINGS, CommandParser.parse("ब्लूटूथ सेटिंग खोलो")?.type)
        assertEquals(AppCommand.SET_DEVICE_SETTING, CommandParser.parse("वाई-फाई चालू करो")?.type)
        assertEquals("true", CommandParser.parse("वाई-फाई चालू करो")?.params?.get("enabled"))
        assertEquals(AppCommand.SET_DEVICE_SETTING, CommandParser.parse("ब्लूटूथ बंद कर दो")?.type)
        assertEquals("false", CommandParser.parse("ब्लूटूथ बंद कर दो")?.params?.get("enabled"))
        assertEquals(AppCommand.SET_DEVICE_SETTING, CommandParser.parse("Location on")?.type)
        assertEquals("location", CommandParser.parse("Location on")?.params?.get("setting"))
        assertEquals(AppCommand.CAMERA_VISION, CommandParser.parse("कैमरा खोलो")?.type)
        assertEquals(AppCommand.SCAN_BARCODE, CommandParser.parse("क्यूआर कोड स्कैन करो")?.type)
        val hindiRoute = CommandParser.parse("इंडिया गेट का रास्ता बताओ")
        assertEquals(AppCommand.NAVIGATE_MAPS, hindiRoute?.type)
        assertEquals("इंडिया गेट", hindiRoute?.params?.get("destination"))
    }


    @Test
    fun `parses app settings open and verified switch toggle requests`() {
        val open = CommandParser.parse("Instagram ki settings kholo")
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, open?.type)
        assertEquals("open_settings", open?.params?.get("action"))
        assertEquals("Instagram", open?.params?.get("target_app"))

        val toggle = CommandParser.parse("Instagram ki settings mein notifications off karo")
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, toggle?.type)
        assertEquals("toggle", toggle?.params?.get("action"))
        assertEquals("Instagram", toggle?.params?.get("target_app"))
        assertEquals("notifications", toggle?.params?.get("label"))
        assertEquals("false", toggle?.params?.get("enabled"))

        val appLocation = CommandParser.parse("Instagram ki settings mein location off karo")
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, appLocation?.type)
        assertEquals("Instagram", appLocation?.params?.get("target_app"))
        assertEquals("location", appLocation?.params?.get("label"))
        assertEquals("false", appLocation?.params?.get("enabled"))


        val reverseEnglish = CommandParser.parse("turn autoplay off in Spotify")
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, reverseEnglish?.type)
        assertEquals("Spotify", reverseEnglish?.params?.get("target_app"))
        assertEquals("autoplay", reverseEnglish?.params?.get("label"))
        assertEquals("false", reverseEnglish?.params?.get("enabled"))

        val english = CommandParser.parse("open Spotify and turn autoplay off")
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, english?.type)
        assertEquals("Spotify", english?.params?.get("target_app"))
        assertEquals("autoplay", english?.params?.get("label"))
        assertEquals("false", english?.params?.get("enabled"))
    }

    @Test
    fun `returns null for normal conversation`() {
        assertNull(CommandParser.parse("Aaj mausam kaisa hai MYRA?"))
        assertNull(CommandParser.parse("Tell me a motivational quote"))
    }

    @Test
    fun `parses app settings and app switch commands in Hindi and Hinglish`() {
        val open = CommandParser.parse("Instagram ki settings kholo")
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, open?.type)
        assertEquals("open_settings", open?.params?.get("action"))
        assertEquals("Instagram", open?.params?.get("target_app"))

        val toggle = CommandParser.parse("Instagram ki settings mein Notifications band karo")
        assertEquals(AppCommand.AUTOMATE_APP_SCREEN, toggle?.type)
        assertEquals("toggle", toggle?.params?.get("action"))
        assertEquals("Instagram", toggle?.params?.get("target_app"))
        assertEquals("Notifications", toggle?.params?.get("label"))
        assertEquals("false", toggle?.params?.get("enabled"))
    }

}
