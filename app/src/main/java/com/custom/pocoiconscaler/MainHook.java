package com.custom.pocoiconscaler;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.SystemClock;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[PocoIconScaler] ";
    private static final String TARGET_PACKAGE = "com.mi.android.globallauncher";
    private static final String ICON_CONFIG_CLASS = "com.miui.home.launcher.GridConfig$IconConfig";
    private static final Uri SCALE_URI =
            Uri.parse("content://com.custom.pocoiconscaler.provider/scale");

    private static final int MIN_PERCENT = 80;
    private static final int MAX_PERCENT = 150;
    private static final int DEFAULT_PERCENT = 100;
    private static final long REFRESH_INTERVAL_MS = 3000L;
    private static final int MAX_ERROR_LOGS = 5;

    private static volatile int sPercent = DEFAULT_PERCENT;
    private static volatile boolean sLoadedOnce = false;
    private static volatile long sLastRefresh = 0L;
    private static final AtomicBoolean sRefreshing = new AtomicBoolean(false);
    private static final AtomicInteger sErrorLogs = new AtomicInteger(0);

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            if (!TARGET_PACKAGE.equals(lpparam.packageName)) {
                return;
            }
            XposedBridge.log(TAG + "loaded in process " + lpparam.processName);
            hookIconConfig(lpparam.classLoader);
        } catch (Throwable t) {
            // Никогда не пробрасываем исключение наружу, иначе лаунчер может падать при старте
            XposedBridge.log(TAG + "handleLoadPackage failed");
            XposedBridge.log(t);
        }
    }

    private static void hookIconConfig(ClassLoader classLoader) {
        final Class<?> iconConfig;
        try {
            iconConfig = XposedHelpers.findClass(ICON_CONFIG_CLASS, classLoader);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "class not found: " + ICON_CONFIG_CLASS);
            XposedBridge.log(t);
            return;
        }

        // float getScale()
        hookSafely(iconConfig, "getScale", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    int p = percentFor(param.thisObject);
                    Float orig = toFloat(param.getResult());
                    if (p != DEFAULT_PERCENT && orig != null) {
                        param.setResult(orig * (p / 100f));
                    }
                } catch (Throwable t) {
                    logError("getScale hook failed", t);
                }
            }
        });

        // float getMaxIconScale() — расширяем верхнюю границу, чтобы лаунчер не обрезал значение
        hookSafely(iconConfig, "getMaxIconScale", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    int p = percentFor(param.thisObject);
                    Float orig = toFloat(param.getResult());
                    if (p != DEFAULT_PERCENT && orig != null) {
                        param.setResult(orig * Math.max(1f, p / 100f));
                    }
                } catch (Throwable t) {
                    logError("getMaxIconScale hook failed", t);
                }
            }
        });

        // float getMinIconScale() — расширяем нижнюю границу
        hookSafely(iconConfig, "getMinIconScale", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    int p = percentFor(param.thisObject);
                    Float orig = toFloat(param.getResult());
                    if (p != DEFAULT_PERCENT && orig != null) {
                        param.setResult(orig * Math.min(1f, p / 100f));
                    }
                } catch (Throwable t) {
                    logError("getMinIconScale hook failed", t);
                }
            }
        });

        // int getIconSize() — внутри берёт scale напрямую из IconScaleProvider,
        // поэтому хука на getScale() для него недостаточно
        hookSafely(iconConfig, "getIconSize", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    int p = percentFor(param.thisObject);
                    Integer orig = toInt(param.getResult());
                    if (p != DEFAULT_PERCENT && orig != null) {
                        param.setResult((int) (orig * (p / 100f)));
                    }
                } catch (Throwable t) {
                    logError("getIconSize hook failed", t);
                }
            }
        });
    }

    private static void hookSafely(Class<?> clazz, String method, XC_MethodHook callback) {
        try {
            XposedHelpers.findAndHookMethod(clazz, method, callback);
            XposedBridge.log(TAG + "hooked " + method + "()");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "cannot hook " + method + "(): " + t);
        }
    }

    // ---------- чтение значения из ContentProvider ----------

    private static int percentFor(Object iconConfig) {
        return currentPercent(resolveContext(iconConfig));
    }

    private static int currentPercent(Context ctx) {
        try {
            long now = SystemClock.elapsedRealtime();
            if (!sLoadedOnce) {
                // Первое чтение — синхронно, чтобы стартовая раскладка сразу была верной
                if (ctx != null) {
                    sLoadedOnce = true;
                    sLastRefresh = now;
                    fetchPercent(ctx);
                }
            } else if (ctx != null
                    && now - sLastRefresh > REFRESH_INTERVAL_MS
                    && sRefreshing.compareAndSet(false, true)) {
                // Дальше обновляем в фоне, чтобы не блокировать главный поток лаунчера
                sLastRefresh = now;
                final Context appCtx = ctx;
                Thread thread = new Thread(() -> {
                    try {
                        fetchPercent(appCtx);
                    } finally {
                        sRefreshing.set(false);
                    }
                }, "PocoIconScaler-refresh");
                thread.setDaemon(true);
                thread.start();
            }
        } catch (Throwable t) {
            logError("currentPercent failed", t);
        }
        return sPercent;
    }

    private static void fetchPercent(Context ctx) {
        Cursor cursor = null;
        try {
            cursor = ctx.getContentResolver().query(SCALE_URI, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int value = cursor.getInt(0);
                sPercent = Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, value));
            } else {
                logError("provider returned no data (is the module app installed?)", null);
            }
        } catch (Throwable t) {
            logError("provider query failed", t);
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static Context resolveContext(Object iconConfig) {
        try {
            Object c = XposedHelpers.getObjectField(iconConfig, "mContext");
            if (c instanceof Context) {
                return (Context) c;
            }
        } catch (Throwable ignored) {
        }
        try {
            Object app = XposedHelpers.callStaticMethod(
                    XposedHelpers.findClass("android.app.ActivityThread", null),
                    "currentApplication");
            if (app instanceof Context) {
                return (Context) app;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ---------- мелкие помощники ----------

    private static Float toFloat(Object o) {
        return (o instanceof Float) ? (Float) o : null;
    }

    private static Integer toInt(Object o) {
        return (o instanceof Integer) ? (Integer) o : null;
    }

    private static void logError(String message, Throwable t) {
        // Не больше нескольких записей, чтобы не засорять лог
        if (sErrorLogs.getAndIncrement() < MAX_ERROR_LOGS) {
            XposedBridge.log(TAG + message);
            if (t != null) {
                XposedBridge.log(t);
            }
        }
    }
}
