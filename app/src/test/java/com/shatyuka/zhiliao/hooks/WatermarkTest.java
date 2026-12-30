package com.shatyuka.zhiliao.hooks;

import android.content.SharedPreferences;

import com.shatyuka.zhiliao.Helper;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;

import static org.junit.Assert.*;

public class WatermarkTest {
    private static final String ORIGINAL = "https://pic.zhimg.com/original.jpg?size=large";
    private static final String MARKED = "https://pic.zhimg.com/marked.jpg";

    static class Pin {
        String originalUrl;
        String watermarkUrl = MARKED;
        boolean isWatermark = true;
    }

    @Test
    public void masterOffSkipsWebViewHooksEvenWithSavedOptions() throws Throwable {
        SharedPreferences previous = Helper.prefs;
        try {
            Helper.prefs = (SharedPreferences) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                        assertEquals("getBoolean", method.getName());
                        return !"switch_mainswitch".equals(args[0]);
                    });
            // Registration would throw here because the JVM has no Xposed module.
            new WebView().hook();
        } finally {
            Helper.prefs = previous;
        }
    }

    @Test
    public void webOptionsAreIndependent() {
        assertEquals("", WebView.getScript(false, false));
        assertEquals(WebView.script_hide_water_mark, WebView.getScript(true, false));
        String subscribe = WebView.getScript(false, true);
        assertTrue(subscribe.contains(WebView.script_hide_subscribe));
        assertFalse(subscribe.contains(WebView.script_hide_water_mark));
        assertEquals(WebView.script_hide_water_mark + subscribe, WebView.getScript(true, true));
    }

    @Test
    public void articleUsesFirstValidOriginalOrKeepsDefault() {
        assertNull(ImageSource.firstUrl(null));
        assertNull(ImageSource.firstUrl(Arrays.asList(null, "", "  ", 42, "file:///local", "https://")));
        assertEquals(ORIGINAL, ImageSource.firstUrl(Arrays.asList("invalid", ORIGINAL, MARKED)));
    }

    @Test
    public void pinOnlyClearsWatermarkWhenOriginalIsUsable() throws Exception {
        ImageSource.PinContent_originalUrl = ImageSource.fieldOfType(Pin.class, "originalUrl", String.class);
        ImageSource.PinContent_isWatermark = ImageSource.fieldOfType(Pin.class, "isWatermark", boolean.class);
        ImageSource.PinContent_watermarkUrl = ImageSource.fieldOfType(Pin.class, "watermarkUrl", String.class);
        try {
            ImageSource.usePinOriginal(null);
            ImageSource.usePinOriginal(new Object());
            Pin pin = new Pin();
            for (String url : new String[]{null, "", " ", "/relative", "https://", "data:image/png,abc"}) {
                pin.originalUrl = url;
                ImageSource.usePinOriginal(pin);
                assertTrue(pin.isWatermark);
                assertEquals(MARKED, pin.watermarkUrl);
            }
            pin.originalUrl = ORIGINAL;
            ImageSource.usePinOriginal(pin);
            assertFalse(pin.isWatermark);
            assertNull(pin.watermarkUrl);
            assertEquals(ORIGINAL, pin.originalUrl);
        } finally {
            ImageSource.PinContent_originalUrl = null;
            ImageSource.PinContent_isWatermark = null;
            ImageSource.PinContent_watermarkUrl = null;
        }
    }
}
