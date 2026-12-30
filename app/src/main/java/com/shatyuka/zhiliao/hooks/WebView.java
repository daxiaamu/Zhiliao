package com.shatyuka.zhiliao.hooks;

import android.graphics.Bitmap;

import com.shatyuka.zhiliao.Helper;

import com.shatyuka.zhiliao.xposed.XC_MethodHook;
import com.shatyuka.zhiliao.xposed.XC_MethodReplacement;
import com.shatyuka.zhiliao.xposed.XposedBridge;
import com.shatyuka.zhiliao.xposed.XposedHelpers;

import java.lang.reflect.Method;

public class WebView implements IHook {
    /**
     * 水印由服务端页面 CSS 提供, 注入时 document 可能尚未就绪或即将被替换, 故立即执行 + DOMContentLoaded 兜底 + MutationObserver 重复应用
     */
    static final String script_hide_water_mark = "(function () {\n" +
            "    if (window.zhiliaoHideWaterMark) return;\n" +
            "    window.zhiliaoHideWaterMark = true;\n" +
            "    var css = '.App,html,body{background-image:none!important}' +\n" +
            "            '[class*=watermark],[class*=Watermark],[class*=waterMark],[class*=water-mark],[id*=watermark],[id*=Watermark],[id*=waterMark],[id*=water-mark]{background-image:none!important;background:none!important}';\n" +
            "    var apply = function () {\n" +
            "        var style = document.getElementById('zhiliaoHideWaterMark');\n" +
            "        if (!style) {\n" +
            "            style = document.createElement('style');\n" +
            "            style.id = 'zhiliaoHideWaterMark';\n" +
            "            style.textContent = css;\n" +
            "        }\n" +
            "        var parent = document.body || document.head || document.documentElement;\n" +
            "        if (parent && style.parentNode !== parent) parent.appendChild(style);\n" +
            "    };\n" +
            "    var observe = function () {\n" +
            "        if (!document.body) return;\n" +
            "        apply();\n" +
            "        new MutationObserver(apply).observe(document.body, {childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'style']});\n" +
            "    };\n" +
            "    if (document.body) observe();\n" +
            "    else document.addEventListener('DOMContentLoaded', observe);\n" +
            "})();";

    /**
     * todo: 抽成文件
     */
    static final String script_hide_subscribe = "let subscribe = document.getElementsByClassName('Toolbar-functionButtons')[0].lastChild;\n" +
            "if (subscribe) {\n" +
            "    for (let i = 0; i < subscribe.children.length; i++) {\n" +
            "        if (subscribe.children[i].classList.contains('Avatar')) {\n" +
            "            let styleSubscribe = document.createElement('style');\n" +
            "            styleSubscribe.innerHTML = '.' + subscribe.className + '{display:none!important}';\n" +
            "            document.body.append(styleSubscribe);\n" +
            "            break\n" +
            "        }\n" +
            "    };\n" +
            "}\n" +
            "let subscribe2 = document.getElementsByClassName('UserLine AuthorCard')[0].lastChild\n" +
            "if (subscribe2) {\n" +
            "    if (subscribe2.tagName === 'BUTTON') {\n" +
            "        let styleSubscribe = document.createElement('style');\n" +
            "        styleSubscribe.innerHTML = '.' + subscribe2.className + '{display:none!important}';\n" +
            "        document.body.append(styleSubscribe);\n" +
            "    }\n" +
            "}";

    static Class<?> answerAppView;
    static Method onPageCommitVisible;

    @Override
    public String getName() {
        return "WebView修改";
    }

    @Override
    public void init(ClassLoader classLoader) throws Throwable {
        answerAppView = classLoader.loadClass("com.zhihu.android.answer.module.content.appview.AnswerAppView");
        onPageCommitVisible = getDeclaredMethodOrNull(Helper.WebViewClientWrapper, "onPageCommitVisible",
                android.webkit.WebView.class, String.class);
    }

    static Method getDeclaredMethodOrNull(Class<?> clazz, String name, Class<?>... parameterTypes) {
        if (clazz == null)
            return null;
        try {
            Method method = clazz.getDeclaredMethod(name, parameterTypes);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    @Override
    public void hook() throws Throwable {
        if (!enabled())
            return;
        boolean hideWaterMark = Helper.prefs.getBoolean("switch_watermark", false);
        boolean hideSubscribe = Helper.prefs.getBoolean("switch_subscribe", false);
        if (hideWaterMark || hideSubscribe) {
            // 禁用, 使用pre render时, js会失效
            XposedBridge.hookAllMethods(answerAppView, "canPreRender", XC_MethodReplacement.returnConstant(false));
        }

        XposedBridge.hookAllConstructors(android.webkit.WebView.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (enabled() && Helper.prefs.getBoolean("switch_webview_debug", false)) {
                    XposedHelpers.callStaticMethod(android.webkit.WebView.class, "setWebContentsDebuggingEnabled", true);
                }
            }
        });

        if (Helper.WebViewClientWrapper != null) {
            XposedHelpers.findAndHookMethod(Helper.WebViewClientWrapper, "onPageStarted", android.webkit.WebView.class, String.class, Bitmap.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    injectScript(param.args[0]);
                }
            });

            if (onPageCommitVisible != null) {
                XposedBridge.hookMethod(onPageCommitVisible, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        injectScript(param.args[0]);
                    }
                });
            }

            XposedHelpers.findAndHookMethod(Helper.WebViewClientWrapper, "onPageFinished", android.webkit.WebView.class, String.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    injectScript(param.args[0]);
                    if (!enabled() || !(param.args[0] instanceof android.webkit.WebView))
                        return;
                    android.webkit.WebView webview = (android.webkit.WebView) param.args[0];
                    String js = Helper.prefs.getString("edit_js", null);
                    if (js != null) {
                        webview.evaluateJavascript(js, null);
                    }
                }
            });
        }
    }

    private static boolean enabled() {
        return Helper.prefs.getBoolean("switch_mainswitch", false);
    }

    static void injectScript(Object webview) {
        if (!enabled() || !(webview instanceof android.webkit.WebView))
            return;
        String script = getScript(Helper.prefs.getBoolean("switch_watermark", false),
                Helper.prefs.getBoolean("switch_subscribe", false));
        if (script.isEmpty())
            return;
        try {
            ((android.webkit.WebView) webview).evaluateJavascript(script, null);
        } catch (Throwable e) {
            XposedBridge.log("[Zhiliao] 注入水印去除脚本失败: " + e);
        }
    }

    static String getScript(boolean hideWaterMark, boolean hideSubscribe) {
        StringBuilder sb = new StringBuilder();
        if (hideWaterMark) {
            sb.append(script_hide_water_mark);
        }
        if (hideSubscribe) {
            sb.append("document.addEventListener('DOMContentLoaded',(event)=>{");
            sb.append(script_hide_subscribe);
            sb.append("});");
        }
        return sb.toString();
    }
}
