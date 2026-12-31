package com.shatyuka.zhiliao.hooks;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Match Zhihu's resized viewer URLs to original URLs supplied on the same rich-text bean. */
final class ViewerImageSources {
    private static final Pattern IMAGE = Pattern.compile("(v2-[0-9a-f]{32})(?:_[0-9]+w)?\\.[a-zA-Z0-9]+");
    private final Map<String, String> originals = new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 64;
        }
    };

    private static String imageId(Object value) {
        if (!(value instanceof String url))
            return null;
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || !host.endsWith(".zhimg.com"))
                return null;
            String path = uri.getRawPath();
            Matcher matcher = IMAGE.matcher(path.substring(path.lastIndexOf('/') + 1));
            return matcher.matches() ? matcher.group(1) : null;
        } catch (URISyntaxException ignored) {
            return null;
        }
    }

    synchronized void remember(Object variants, String original) {
        if (!(variants instanceof List<?> urls) || imageId(original) == null)
            return;
        for (Object url : urls) {
            String id = imageId(url);
            if (id != null && !original.equals(url))
                originals.put(id, original);
        }
    }

    // Never mutate the host's list: the viewer reuses it to resolve the current page.
    synchronized ArrayList<?> replace(ArrayList<?> urls) {
        if (originals.isEmpty())
            return urls;
        ArrayList<Object> result = null;
        for (int i = 0; i < urls.size(); i++) {
            String original = originals.get(imageId(urls.get(i)));
            if (original == null)
                continue;
            if (result == null)
                result = new ArrayList<>(urls);
            result.set(i, original);
        }
        return result == null ? urls : result;
    }
}
