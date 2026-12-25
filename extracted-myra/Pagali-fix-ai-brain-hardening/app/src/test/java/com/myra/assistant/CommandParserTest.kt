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
    fun `parses common Chrome and Wikipedia open requests`() {
        val chromeAlias = CommandParser.parse("crom kholo")
        assertEquals(AppCommand.OPEN_APP, chromeAlias?.type)
        assertEquals("crom", chromeAlias?.params?.get("app_name"))

        val chromeEnglish = CommandParser.parse("open Google Chrome")
        assertEquals(AppCommand.OPEN_APP, chromeEnglish?.type)
        assertEquals("Google Chrome", chromeEnglish?.params?.get("app_name"))

        val wikipediaHindi = CommandParser.parse("Wikipedia kholo")
        assertEquals(AppCommand.OPEN_APP, wikipediaHindi?.type)
        assertEquals("Wikipedia", wikipediaHindi?.params?.get("app_name"))
    }

    @Test
    fun `parses general Chrome searches in Hindi Hinglish and English`() {
        val hinglish = CommandParser.parse("Chrome par Taj Mahal search karo")
        assertEquals(AppCommand.WEB_SEARCH, hinglish?.type)
        assertEquals("Taj Mahal", hinglish?.params?.get("query"))
        assertEquals("true", hinglish?.params?.get("open_in_chrome"))

        val english = CommandParser.parse("search latest space news on Chrome")
        assertEquals(AppCommand.WEB_SEARCH, english?.type)
        assertEquals("latest space news", english?.params?.get("query"))
        assertEquals("true", english?.params?.get("open_in_chrome"))

        val hindi = CommandParser.parse("क्रोम पर भारत का संविधान सर्च करो")
        assertEquals(AppCommand.WEB_SEARCH, hindi?.type)
        assertEquals("भारत का संविधान", hindi?.params?.get("query"))

        val tellMe = CommandParser.parse("Chrome pe aaj ki technology news search karke batao")
        assertEquals(AppCommand.WEB_SEARCH, tellMe?.type)
        assertEquals("aaj ki technology news", tellMe?.params?.get("query"))
        assertEquals("true", tellMe?.params?.get("open_in_chrome"))

        val openAndSearch = CommandParser.parse("open Chrome and search weather tomorrow")
        assertEquals(AppCommand.WEB_SEARCH, openAndSearch?.type)
        assertEquals("weather tomorrow", openAndSearch?.params?.get("query"))
    }


    @Test
    fun `parses Google search requests in Hindi Hinglish and English`() {
        val hinglish = CommandParser.parse("Google par Taj Mahal search karo")
        assertEquals(AppCommand.WEB_SEARCH, hinglish?.type)
        assertEquals("Taj Mahal", hinglish?.params?.get("query"))
        assertEquals("true", hinglish?.params?.get("open_in_chrome"))
        assertEquals("google", hinglish?.params?.get("search_provider"))

        val hindi = CommandParser.parse("गूगल पर भारत का संविधान खोजो")
        assertEquals(AppCommand.WEB_SEARCH, hindi?.type)
        assertEquals("भारत का संविधान", hindi?.params?.get("query"))

        val english = CommandParser.parse("search latest space news on Google")
        assertEquals(AppCommand.WEB_SEARCH, english?.type)
        assertEquals("latest space news", english?.params?.get("query"))
    }

    @Test
    fun `parses expanded Google voice search phrasings`() {
        val inGoogle = CommandParser.parse("Google me search latest space news karo")
        assertEquals(AppCommand.WEB_SEARCH, inGoogle?.type)
        assertEquals("latest space news", inGoogle?.params?.get("query"))
        assertEquals("google", inGoogle?.params?.get("search_provider"))

        val searchFirst = CommandParser.parse("Google par search karo Taj Mahal")
        assertEquals(AppCommand.WEB_SEARCH, searchFirst?.type)
        assertEquals("Taj Mahal", searchFirst?.params?.get("query"))

        val natural = CommandParser.parse("Google pe weather tomorrow search karna hai")
        assertEquals(AppCommand.WEB_SEARCH, natural?.type)
        assertEquals("weather tomorrow", natural?.params?.get("query"))
    }

    @Test
    fun `parses app specific Android settings requests`() {
        val hinglish = CommandParser.parse("WhatsApp ki settings kholo")
        assertEquals(AppCommand.OPEN_APP_SETTINGS, hinglish?.type)
        assertEquals("WhatsApp", hinglish?.params?.get("app_name"))

        val english = CommandParser.parse("open settings for Instagram")
        assertEquals(AppCommand.OPEN_APP_SETTINGS, english?.type)
        assertEquals("Instagram", english?.params?.get("app_name"))

        val hindi = CommandParser.parse("Chrome की सेटिंग्स खोलो")
        assertEquals(AppCommand.OPEN_APP_SETTINGS, hindi?.type)
        assertEquals("Chrome", hindi?.params?.get("app_name"))
    }

    @Test
    fun `parses close app and navigation commands`() {
        assertEquals(AppCommand.CLOSE_APP, CommandParser.parse("WhatsApp band karo")?.type)
        assertEquals(AppCommand.CLOSE_APP, CommandParser.parse("close Instagram")?.type)
        assertEquals(AppCommand.GO_BACK, CommandParser.parse("go back")?.type)
        assertEquals(AppCommand.SCROLL_DOWN, CommandParser.parse("scroll down")?.type)
        assertEquals(AppCommand.SCROLL_UP, CommandParser.parse("upar scroll")?.type)
        assertEquals(AppCommand.SWIPE_LEFT, CommandParser.parse("swipe left")?.type)
        assertEquals(AppCommand.SWIPE_LEFT, CommandParser.parse("left swipe")?.type)
        assertEquals(AppCommand.SWIPE_LEFT, CommandParser.parse("बाएं स्वाइप")?.type)
        assertEquals(AppCommand.SWIPE_RIGHT, CommandParser.parse("swipe right")?.type)
        assertEquals(AppCommand.SWIPE_RIGHT, CommandParser.parse("दाएं स्वाइप")?.type)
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
        assertEquals(AppCommand.BLUETOOTH_SETTINGS, CommandParser.parse("Bluetooth settings kholo")?.type)
        assertEquals(AppCommand.SET_DEVICE_SETTING, CommandParser.parse("Bluetooth band karo")?.type)
        assertEquals("false", CommandParser.parse("Bluetooth band karo")?.params?.get("enabled"))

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
        assertEquals(AppCommand.SET_DEVICE_SETTING, CommandParser.parse("वाई-फाई चालू करो")?.type)
        assertEquals("true", CommandParser.parse("वाई-फाई चालू करो")?.params?.get("enabled"))
        assertEquals(AppCommand.BLUETOOTH_SETTINGS, CommandParser.parse("ब्लूटूथ सेटिंग खोलो")?.type)
        assertEquals(AppCommand.SET_DEVICE_SETTING, CommandParser.parse("ब्लूटूथ बंद करो")?.type)
        assertEquals("false", CommandParser.parse("ब्लूटूथ बंद करो")?.params?.get("enabled"))
        assertEquals(AppCommand.CAMERA_VISION, CommandParser.parse("कैमरा खोलो")?.type)
        assertEquals(AppCommand.SCAN_BARCODE, CommandParser.parse("क्यूआर कोड स्कैन करो")?.type)
        val hindiRoute = CommandParser.parse("इंडिया गेट का रास्ता बताओ")
        assertEquals(AppCommand.NAVIGATE_MAPS, hindiRoute?.type)
        assertEquals("इंडिया गेट", hindiRoute?.params?.get("destination"))
    }

    @Test
    fun `returns null for normal conversation`() {
        assertNull(CommandParser.parse("Aaj mausam kaisa hai MYRA?"))
        assertNull(CommandParser.parse("Tell me a motivational quote"))
    }
}
