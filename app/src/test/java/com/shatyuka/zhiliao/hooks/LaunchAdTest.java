package com.shatyuka.zhiliao.hooks;

import android.view.View;

import org.junit.Test;

import static org.junit.Assert.*;

public class LaunchAdTest {
    interface NewCallback {
        void a();
        void b();
        void c(String ad, View view);
        void d(String ad);
    }

    interface OldCallback {
        void a(String ad, View view);
        void b();
        void c(String ad);
        void d();
    }

    interface ChangedCallback {
        void a();
        void b();
        void c(String ad, View view);
        void d(String ad);
        void e();
    }

    @Test
    public void completionIsResolvedByVerifiedContractNotCallbackClassName() {
        assertEquals("b", LaunchAd.resolveCompletion(NewCallback.class, String.class).getName());
        assertEquals("d", LaunchAd.resolveCompletion(OldCallback.class, String.class).getName());
        assertNull(LaunchAd.resolveCompletion(NewCallback.class, Object.class));
        assertNull(LaunchAd.resolveCompletion(ChangedCallback.class, String.class));
    }

    @Test
    public void onlyExactZhihuAdJobComponentsAreBlocked() {
        String update = "com.zhihu.android.sdk.launchad.job.AdLaunchUpdateService";
        assertTrue(LaunchAd.isAdJob("com.zhihu.android", update));
        assertTrue(LaunchAd.isAdJob("com.zhihu.android",
                "com.zhihu.android.adbase.tracking.newtrack.AdTrackPushService"));
        assertFalse(LaunchAd.isAdJob("other.package", update));
        assertFalse(LaunchAd.isAdJob("com.zhihu.android", "com.zhihu.android.push.PushJobService"));
        assertFalse(LaunchAd.isAdJob("com.zhihu.android", update + "2"));
    }
}
