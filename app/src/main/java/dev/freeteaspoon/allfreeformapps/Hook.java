package dev.freeteaspoon.allfreeformapps;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * HyperOS 4 hardcodes {@code MiuiMultiWindowUtils.isForceResizeable()} to false. Security
 * Center's sidebar picker ({@code DockAppEditActivity}) builds Available apps from
 * {@code getFreeformSuggestionList}, which then drops any package whose launcher activity
 * is not resizeable. Revolut is the example: it can already open as a tall freeform window,
 * it just never appears in that list.
 *
 * This module forces the resizeable flag, empties the freeform blacklist, and merges every
 * launcher package into the suggestion list. In {@code system_server} it also marks tasks
 * resizeable so those apps launch as a normal freeform window instead of the tall fallback.
 */
public class Hook implements IXposedHookLoadPackage {
    private static final String TAG = "AllFreeformApps";

    /** Same MATCH_* mask Xiaomi uses in {@code MiuiMultiWindowUtils.pkgHasIcon}. */
    private static final int LAUNCHER_QUERY_FLAGS = 786496;

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        hookFramework(lpparam.classLoader, lpparam.processName);
        if ("android".equals(lpparam.packageName) || "system_server".equals(lpparam.processName)) {
            hookSystemServer(lpparam);
        }
        XposedBridge.log(TAG + ": hooked " + lpparam.packageName + " / " + lpparam.processName);
    }

    private static void hookFramework(ClassLoader cl, String processName) {
        Class<?> utils = XposedHelpers.findClassIfExists("android.util.MiuiMultiWindowUtils", cl);
        if (utils == null) {
            Log.w(TAG, "MiuiMultiWindowUtils missing in " + processName);
            return;
        }

        hookReturnTrue(utils, "isForceResizeable");
        hookReturnTrue(utils, "supportFreeform");
        hookReturnTrue(utils, "packageSupportFreeform");
        hookReturnTrue(utils, "isPkgMainActivityResizeable");
        hookReturnTrue(utils, "isPkgActivityResizeable");
        hookEmptyList(utils, "getFreeformBlackList");
        hookSuggestionList(utils);

        Class<?> adapter = XposedHelpers.findClassIfExists("android.util.MiuiMultiWindowAdapter", cl);
        if (adapter != null) {
            hookEmptyList(adapter, "getFreeformBlackList");
            hookAllByName(adapter, "calFreeformSuggestionList", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    clearMapField(adapter, "sFreeformPackageNotSupport");
                    clearMapField(adapter, "noIconPkg");
                }
            });
        }

        Class<?> am = XposedHelpers.findClassIfExists("android.app.ActivityManager", cl);
        if (am != null) {
            hookEmptyList(am, "getFreeformBlackList");
        }
    }

    private static void hookSystemServer(LoadPackageParam lpparam) {
        Class<?> task = XposedHelpers.findClassIfExists("com.android.server.wm.Task", lpparam.classLoader);
        if (task != null) {
            hookReturnTrue(task, "isResizeable");
        }

        XC_MethodHook enableDev = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    XposedHelpers.setBooleanField(
                            param.thisObject, "mDevEnableNonResizableMultiWindow", true);
                } catch (Throwable t) {
                    Log.w(TAG, "mDevEnableNonResizableMultiWindow: " + t.getMessage());
                }
            }
        };

        Class<?> atm = XposedHelpers.findClassIfExists(
                "com.android.server.wm.ActivityTaskManagerService", lpparam.classLoader);
        if (atm != null) {
            hookAllByName(atm, "retrieveSettings", enableDev);
        }

        Class<?> observer = XposedHelpers.findClassIfExists(
                "com.android.server.wm.WindowManagerService$SettingsObserver", lpparam.classLoader);
        if (observer != null) {
            XC_MethodHook fromObserver = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object wm = XposedHelpers.getObjectField(param.thisObject, "this$0");
                        Object mAtmService = XposedHelpers.getObjectField(wm, "mAtmService");
                        XposedHelpers.setBooleanField(
                                mAtmService, "mDevEnableNonResizableMultiWindow", true);
                    } catch (Throwable t) {
                        Log.w(TAG, "SettingsObserver: " + t.getMessage());
                    }
                }
            };
            hookAllByName(observer, "updateDevEnableNonResizableMultiWindow", fromObserver);
            hookAllByName(observer, "onChange", fromObserver);
        }
    }

    private static void hookSuggestionList(Class<?> utils) {
        hookAllByName(utils, "getFreeformSuggestionList", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                ClassLoader cl = utils.getClassLoader();
                Class<?> adapter = XposedHelpers.findClassIfExists(
                        "android.util.MiuiMultiWindowAdapter", cl);
                if (adapter == null) return;
                clearMapField(adapter, "sFreeformPackageNotSupport");
                clearMapField(adapter, "noIconPkg");
            }

            @Override
            @SuppressWarnings("unchecked")
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Context)) {
                    return;
                }
                Context context = (Context) param.args[0];
                ArrayList<String> list = new ArrayList<>();
                Object result = param.getResult();
                if (result instanceof List) {
                    list.addAll((List<String>) result);
                }
                LinkedHashSet<String> seen = new LinkedHashSet<>(list);
                int added = 0;
                try {
                    Intent intent = new Intent(Intent.ACTION_MAIN);
                    intent.addCategory(Intent.CATEGORY_LAUNCHER);
                    List<ResolveInfo> infos = context.getPackageManager()
                            .queryIntentActivities(intent, LAUNCHER_QUERY_FLAGS);
                    for (ResolveInfo info : infos) {
                        if (info.activityInfo == null || info.activityInfo.packageName == null) {
                            continue;
                        }
                        if (seen.add(info.activityInfo.packageName)) {
                            list.add(info.activityInfo.packageName);
                            added++;
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "query launcher apps: " + t);
                }
                param.setResult(list);
                Log.i(TAG, "getFreeformSuggestionList size=" + list.size() + " added=" + added);
            }
        });
    }

    private static void hookReturnTrue(Class<?> clazz, String name) {
        hookAllByName(clazz, name, XC_MethodReplacement.returnConstant(true));
    }

    private static void hookEmptyList(Class<?> clazz, String name) {
        hookAllByName(clazz, name, new XC_MethodReplacement() {
            @Override
            protected Object replaceHookedMethod(MethodHookParam param) {
                return new ArrayList<>();
            }
        });
    }

    private static void clearMapField(Class<?> clazz, String name) {
        try {
            Object map = XposedHelpers.getStaticObjectField(clazz, name);
            if (map instanceof Map) {
                ((Map<?, ?>) map).clear();
            }
        } catch (Throwable t) {
            Log.w(TAG, "clear " + name + ": " + t.getMessage());
        }
    }

    private static void hookAllByName(Class<?> clazz, String name, XC_MethodHook hook) {
        int n = 0;
        for (Method m : clazz.getDeclaredMethods()) {
            if (!name.equals(m.getName())) continue;
            XposedBridge.hookMethod(m, hook);
            n++;
        }
        if (n == 0) {
            Log.w(TAG, "no " + clazz.getName() + "." + name);
        } else {
            Log.i(TAG, "hooked " + clazz.getName() + "." + name + " x" + n);
        }
    }
}
