package com.doyunigaza.debts;

import androidx.core.content.FileProvider;

/** مزوّد ملفات مستقل لتثبيت التحديث، حتى لا يتعارض مع مزوّد Capacitor الافتراضي. */
public class UpdateFileProvider extends FileProvider {}
