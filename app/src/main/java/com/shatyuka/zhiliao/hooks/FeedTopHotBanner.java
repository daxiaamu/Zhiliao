package com.shatyuka.zhiliao.hooks;

import com.shatyuka.zhiliao.Helper;
import com.shatyuka.zhiliao.xposed.XC_MethodHook;
import com.shatyuka.zhiliao.xposed.XposedBridge;

import java.lang.reflect.Field;
import java.util.List;

public class FeedTopHotBanner implements IHook {
    private Class<?> topHot;
    private Class<?> pagingFragment;
    private Class<?> feedList;
    private Field data;
    private ReflectiveOperationException unavailable;

    @Override
    public String getName() {
        return "隐藏推荐页置顶热门";
    }

    @Override
    public void init(ClassLoader loader) {
        unavailable = null;
        try {
            topHot = loader.loadClass("com.zhihu.android.api.model.FeedTopHot");
            pagingFragment = loader.loadClass("com.zhihu.android.app.ui.fragment.paging.BasePagingFragment");
            feedList = loader.loadClass("com.zhihu.android.api.model.FeedList");
            data = feedList.getField("data");
        } catch (ClassNotFoundException | NoSuchFieldException e) {
            unavailable = e;
        }
    }

    @Override
    public void hook() throws Throwable {
        if (unavailable != null) throw unavailable;
        if (XposedBridge.hookAllMethods(pagingFragment, "postRefreshSucceed", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length == 0 || param.args[0] == null) return;
                if (!Helper.prefs.getBoolean("switch_mainswitch", false)
                        || !Helper.prefs.getBoolean("switch_feedtophot", false)) return;
                // 等列表解析完再移除首项，避免在反序列化时提前返回。
                filter(param.args[0], feedList, data, topHot);
            }
        }).isEmpty()) throw new NoSuchMethodException("BasePagingFragment.postRefreshSucceed");
    }

    static void filter(Object response, Class<?> feedType, Field field, Class<?> hotType) {
        if (!feedType.isInstance(response)) return;
        try {
            Object value = field.get(response);
            if (value instanceof List<?> list && !list.isEmpty() && hotType.isInstance(list.get(0))) {
                list.remove(0);
            }
        } catch (IllegalAccessException | UnsupportedOperationException | IndexOutOfBoundsException ignored) {
            // 列表只读或刷新期间发生变化时，保留原来的刷新流程。
        }
    }
}
