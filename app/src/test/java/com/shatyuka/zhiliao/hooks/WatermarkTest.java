package com.shatyuka.zhiliao.hooks;

import android.content.SharedPreferences;

import com.shatyuka.zhiliao.Helper;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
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
    public void viewerReplacesOnlyMatchingVariantsAndKeepsOrder() {
        ViewerImageSources sources = new ViewerImageSources();
        String id = "v2-0123456789abcdef0123456789abcdef";
        String image = "https://pic1.zhimg.com/" + id + ".jpg?a=1";
        String resized = "https://picx.zhimg.com/80/" + id + "_1440w.jpg?source=feed";
        String original = "https://pic2.zhimg.com/v2-abcdef0123456789abcdef0123456789.jpg?size=large";
        ArrayList<Object> input = new ArrayList<>(Arrays.asList(null, MARKED, resized, image, 42));
        assertSame(input, sources.replace(input));
        sources.remember(Arrays.asList(null, image), original);
        assertEquals(Arrays.asList(null, MARKED, original, original, 42), sources.replace(input));
        assertEquals(resized, input.get(2));
        assertEquals(image, input.get(3));
    }

    @Test
    public void viewerIgnoresMissingOriginalUnrelatedHostsAndLookalikes() {
        ViewerImageSources sources = new ViewerImageSources();
        String image = "https://pic1.zhimg.com/v2-0123456789abcdef0123456789abcdef.jpg";
        String original = "https://picx.zhimg.com/v2-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.jpg";
        sources.remember(Arrays.asList(image), null);
        sources.remember(Arrays.asList(image), "not a url");
        ArrayList<String> input = new ArrayList<>(Arrays.asList(image));
        assertSame(input, sources.replace(input));
        sources.remember(input, original);
        ArrayList<String> unrelated = new ArrayList<>(Arrays.asList(
                image.replace("zhimg.com", "zhimg.com.invalid"), image.replace(".jpg", "0.jpg"), original));
        assertSame(unrelated, sources.replace(unrelated));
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
