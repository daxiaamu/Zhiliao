package com.shatyuka.zhiliao.hooks;

import android.app.Activity;
import android.app.Application;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import com.shatyuka.zhiliao.CompatibilityRegistry;
import com.shatyuka.zhiliao.DexResolver;
import com.shatyuka.zhiliao.Helper;
import com.shatyuka.zhiliao.xposed.XC_MethodHook;
import com.shatyuka.zhiliao.xposed.XposedBridge;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public class LaunchAd implements IHook {
    private static final String AD_INTERFACE = "com.zhihu.android.ad.LaunchAdInterface";
    private static final String LAUNCH_IMPL = "com.zhihu.android.launch.impl.LaunchImpl";
    private static final String LAUNCH_FRAGMENT = "com.zhihu.android.app.ui.fragment.ad.LaunchFragment";
    private static final String ADVERT = "com.zhihu.android.adbase.model.Advert";
    private static final String ACTIVITY_PREFIX = "com.zhihu.android.app.ui.activity.";
    private static final String TRACKING = "com.zhihu.android.adbase.tracking.";
    private static final String SDK = "com.zhihu.android.sdk.launchad.";
    private static final String AD_UPDATE_JOB = SDK + "job.AdLaunchUpdateService";
    private static final String AD_TRACK_JOB = TRACKING + "oldtrack.TrackPushService";
    private static final String AD_TRACK_V2_JOB = TRACKING + "newtrack.AdTrackPushService";
    private static final String[] VISIBILITY_OWNERS = {
            "com.zhihu.android.app.util.dk", "com.zhihu.android.app.util.ld", "com.zhihu.android.app.util.nd",
            "com.zhihu.android.app.util.od", "com.zhihu.android.app.util.l7",
            "com.zhihu.android.app.util.o7", "com.zhihu.android.app.util.q7"
    };
    private Method visibility;
    private Flow flow;

    @Override
    public String getName() {
        return "移除启动广告并加速启动";
    }

    private static boolean enabled() {
        var prefs = Helper.prefs;
        return prefs != null && prefs.getBoolean("switch_mainswitch", false)
                && prefs.getBoolean("switch_launchad", true);
    }

    /** Install exact startup targets without a package-wide scan before Application.onCreate. */
    public static void hookStartupWork(ClassLoader loader) {
        if (!enabled() || !CompatibilityRegistry.isFeatureEnabled("LaunchAd")) return;
        Class<?> contract = load(loader, AD_INTERFACE);
        for (String owner : candidates("launchAdVisibilityOwners", VISIBILITY_OWNERS)) {
            Class<?> type = load(loader, owner);
            if (type == null || contract == null || !contract.isAssignableFrom(type)) continue;
            suppress(loader, owner, "onStart", void.class, null, Context.class);
            suppress(loader, owner, "showLaunchAd", void.class, null, String.class);
        }
        // Gate the dedicated launch SDK, not the encompassing T_AdInit task: that task
        // also registers LaunchAdInterface and configures non-launch ad surfaces.
        Class<?> domesticProduct = load(loader, SDK + "l");
        if (domesticProduct != null && domesticProduct.isEnum()) {
            suppress(loader, SDK + "n", "e", void.class, null,
                    Context.class, domesticProduct, String.class, String.class);
            suppress(loader, SDK + "utils.l", "f", void.class, null, Context.class);
            suppress(loader, SDK + "r$b", "run", void.class, null);
        }
        Class<?> playProduct = load(loader, SDK + "g");
        if (playProduct != null && playProduct.isEnum()) {
            suppress(loader, SDK + "i", "e", void.class, null,
                    Context.class, playProduct, String.class, String.class);
            suppress(loader, SDK + "n$b", "run", void.class, null);
            // In all three supported Play builds this task method only initializes Tanx.
            // Gate that caller instead of the changing, package-obfuscated SDK owner.
            if (List.of("play-10.95.0-29522", "play-11.5.0-40530", "play-11.13.0-41312")
                    .contains(CompatibilityRegistry.getActiveProfileId()))
                suppress(loader, "com.zhihu.android.app.ad.T_AdInit", "u", void.class, null,
                        Application.class);
        }
        Class<?> minorProduct = load(loader, SDK + "d");
        if (minorProduct != null && minorProduct.isEnum()
                && "domestic-11.8.0-40811".equals(CompatibilityRegistry.getActiveProfileId())) {
            suppress(loader, SDK + "f", "a", void.class, null,
                    Context.class, minorProduct, String.class, String.class);
            suppress(loader, SDK + "utils.i", "a", void.class, null, Context.class);
            suppress(loader, SDK + "j$2", "run", void.class, null);
        }

        suppress(loader, TRACKING + "oldtrack.TrackUtils", "startTrackTimerTask", void.class, null);
        suppress(loader, TRACKING + "oldtrack.TrackUtils", "startTrackService", void.class, null,
                JobScheduler.class, Context.class);
        suppress(loader, TRACKING + "newtrack.AdBaseTrackUtils", "startTrackService", void.class, null,
                JobScheduler.class, Context.class);
        blockAdJobScheduling();
        // Existing scheduled jobs can still be delivered by Android; returning false
        // completes them immediately without starting the ad payload or a retry.
        for (String owner : List.of(AD_UPDATE_JOB, AD_TRACK_JOB, AD_TRACK_V2_JOB))
            suppress(loader, owner, "onStartJob", boolean.class, false, JobParameters.class);
        suppress(loader, SDK + "LaunchImageDownloadService", "onHandleIntent", void.class, null,
                Intent.class);
    }

    private static void blockAdJobScheduling() {
        try {
            JobScheduler scheduler = Helper.context.getSystemService(JobScheduler.class);
            if (scheduler == null) return;
            Method schedule = scheduler.getClass().getMethod("schedule", JobInfo.class);
            if (schedule.getReturnType() != int.class || Modifier.isAbstract(schedule.getModifiers()))
                return;
            XposedBridge.hookMethod(schedule, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled() || !(param.args[0] instanceof JobInfo job)) return;
                    ComponentName service = job.getService();
                    if (service != null && isAdJob(service.getPackageName(), service.getClassName()))
                        param.setResult(JobScheduler.RESULT_FAILURE);
                }
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log("[Zhiliao] Cannot intercept ad job scheduling: " + error);
        }
    }

    static boolean isAdJob(String pkg, String owner) {
        return Helper.hookPackage.equals(pkg) && (AD_UPDATE_JOB.equals(owner)
                || AD_TRACK_JOB.equals(owner) || AD_TRACK_V2_JOB.equals(owner));
    }

    @Override
    public void init(ClassLoader loader) {
        visibility = null;
        Class<?> contract = load(loader, AD_INTERFACE);
        if (contract != null) {
            for (String owner : candidates("launchAdVisibilityOwners", VISIBILITY_OWNERS)) {
                Class<?> type = load(loader, owner);
                if (type != null && contract.isAssignableFrom(type)) {
                    visibility = declared(type, "isShowLaunchAd", boolean.class);
                    if (visibility != null) break;
                }
            }
            if (visibility == null)
                visibility = DexResolver.findMethod("launch_ad_visibility", "com.zhihu.android.app.util",
                        contract, "isShowLaunchAd", boolean.class);
        }
        flow = resolveFlow(loader);
    }

    static Flow resolveFlow(ClassLoader loader) {
        Class<?> impl = load(loader, LAUNCH_IMPL);
        Class<?> launchApi = load(loader, "com.zhihu.android.launch.api.call.LaunchApi");
        if (impl == null || launchApi == null || !launchApi.isAssignableFrom(impl)) return null;
        try {
            Flow result = null;
            for (Method request : launchApi.getDeclaredMethods()) {
                if (!"requestAd".equals(request.getName()) || request.getReturnType() != void.class)
                    continue;
                Class<?>[] args = request.getParameterTypes();
                if (args.length != 3 || args[0] != String.class || !args[1].isInterface()
                        || args[2] != View.class) continue;
                Method completion = resolveCompletion(args[1], load(loader, ADVERT));
                Method concrete = declared(impl, "requestAd", void.class, args);
                if (completion == null || concrete == null) continue;
                if (result != null) return null;
                result = new Flow(concrete, completion);
            }
            return result;
        } catch (LinkageError | RuntimeException ignored) {
            return null;
        }
    }

    static Method resolveCompletion(Class<?> type, Class<?> advert) {
        if (advert == null || !type.isInterface() || type.getDeclaredMethods().length != 4) return null;
        // These signatures have been checked against LaunchImpl's no-ad branch. Do
        // not infer completion from a lone no-argument method: the other one logs ads.
        if (declared(type, "a", void.class) != null
                && declared(type, "c", void.class, advert, View.class) != null
                && declared(type, "d", void.class, advert) != null)
            return declared(type, "b", void.class);
        if (declared(type, "a", void.class, advert, View.class) != null
                && declared(type, "b", void.class) != null
                && declared(type, "c", void.class, advert) != null)
            return declared(type, "d", void.class);
        if ("com.zhihu.android.launch.api.a.b".equals(type.getName())
                && declared(type, "a", void.class, advert, View.class) != null
                && declared(type, "a", void.class, advert) != null
                && declared(type, "b", void.class) != null)
            return declared(type, "a", void.class);
        return null;
    }

    record Flow(Method request, Method complete) {}

    @Override
    public void hook() {
        hookResult(visibility, false);
        if (flow != null) {
            XposedBridge.hookMethod(flow.request(), new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    if (!enabled()) return;
                    Object callback = param.args[1];
                    // Only take over callbacks owned by the audited splash fragment.
                    if (callback == null || !callback.getClass().getName().startsWith(LAUNCH_FRAGMENT + "$"))
                        return;
                    flow.complete().invoke(callback);
                    param.setResult(null);
                }
            });
        }
        registerLifecycleFallback();
    }

    private static void registerLifecycleFallback() {
        if (!(Helper.context instanceof Application application)) return;
        List<String> closeIds = candidates("launchAdCloseViewIds", "btn_skip", "tv_ad_close");
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private final Map<Activity, Runnable> pending = new WeakHashMap<>();

            @Override public void onActivityResumed(Activity activity) {
                String name = activity.getClass().getName();
                if (!enabled() || !(name.equals(ACTIVITY_PREFIX + "LauncherActivity")
                        || name.equals(ACTIVITY_PREFIX + "LaunchAdActivity"))) return;
                cancel(activity);
                View decor = activity.getWindow().getDecorView();
                Runnable tryClose = new Runnable() {
                    private int attempt;
                    @Override public void run() {
                        if (!enabled() || activity.isFinishing() || activity.isDestroyed()
                                || clickClose(activity, decor, closeIds) || ++attempt >= 11) {
                            pending.remove(activity);
                            return;
                        }
                        decor.postDelayed(this, 250L);
                    }
                };
                pending.put(activity, tryClose);
                decor.post(tryClose);
            }

            private void cancel(Activity activity) {
                Runnable runnable = pending.remove(activity);
                if (runnable != null) activity.getWindow().getDecorView().removeCallbacks(runnable);
            }

            @Override public void onActivityCreated(Activity activity, Bundle state) {}
            @Override public void onActivityStarted(Activity activity) {}
            @Override public void onActivityPaused(Activity activity) { cancel(activity); }
            @Override public void onActivityStopped(Activity activity) {}
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
            @Override public void onActivityDestroyed(Activity activity) { cancel(activity); }
        });
    }

    private static boolean clickClose(Activity activity, View root, List<String> ids) {
        for (String name : ids) {
            int id = root.getResources().getIdentifier(name, "id", activity.getPackageName());
            View close = id == 0 ? null : root.findViewById(id);
            if (close != null && close.isShown() && close.isEnabled() && close.isClickable())
                return close.performClick();
        }
        return false;
    }

    private static List<String> candidates(String key, String... builtIn) {
        var names = new LinkedHashSet<>(CompatibilityRegistry.getSymbolCandidates(key));
        names.addAll(List.of(builtIn));
        return new ArrayList<>(names);
    }

    private static Class<?> load(ClassLoader loader, String name) {
        try {
            return loader.loadClass(name);
        } catch (ClassNotFoundException | LinkageError ignored) {
            return null;
        }
    }

    private static Method declared(Class<?> type, String name, Class<?> returns, Class<?>... args) {
        if (type == null) return null;
        try {
            Method method = type.getDeclaredMethod(name, args);
            return method.getReturnType() == returns && (type.isInterface()
                    || !Modifier.isAbstract(method.getModifiers())) ? method : null;
        } catch (NoSuchMethodException | LinkageError ignored) {
            return null;
        }
    }

    private static void suppress(ClassLoader loader, String owner, String name, Class<?> returns,
                                 Object result, Class<?>... args) {
        try {
            hookResult(declared(load(loader, owner), name, returns, args), result);
        } catch (RuntimeException | LinkageError error) {
            XposedBridge.log("[Zhiliao] Startup target skipped: " + owner + "." + name + ": " + error);
        }
    }

    private static void hookResult(Method method, Object result) {
        if (method == null) return;
        XposedBridge.hookMethod(method, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (enabled()) param.setResult(result);
            }
        });
    }
}
