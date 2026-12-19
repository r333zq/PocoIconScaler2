package com.custom.pocoiconscaler;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * Отдаёт лаунчеру текущее значение ползунка (в процентах, 80..150).
 * URI: content://com.custom.pocoiconscaler.provider/scale
 * Только чтение. Любая ошибка -> возвращаем 100 (ничего не меняем).
 */
public class ScaleProvider extends ContentProvider {

    public static final String AUTHORITY = "com.custom.pocoiconscaler.provider";
    public static final String PREFS_NAME = "settings";
    public static final String KEY_SCALE_PERCENT = "scale_percent";
    public static final String COLUMN_PERCENT = "scale_percent";

    public static final int MIN_PERCENT = 80;
    public static final int MAX_PERCENT = 150;
    public static final int DEFAULT_PERCENT = 100;

    public static int clamp(int value) {
        return Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, value));
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        int percent = DEFAULT_PERCENT;
        try {
            Context ctx = getContext();
            if (ctx != null) {
                percent = clamp(ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .getInt(KEY_SCALE_PERCENT, DEFAULT_PERCENT));
            }
        } catch (Throwable ignored) {
            // оставляем значение по умолчанию
        }
        MatrixCursor cursor = new MatrixCursor(new String[]{COLUMN_PERCENT}, 1);
        cursor.addRow(new Object[]{percent});
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd.com.custom.pocoiconscaler.scale";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
