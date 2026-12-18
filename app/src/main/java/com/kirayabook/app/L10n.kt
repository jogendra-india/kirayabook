package com.kirayabook.app

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** A context whose strings follow the app's own language (for workers and PDFs). */
fun Context.localized(lang: String): Context {
    if (lang.isBlank()) return this
    val cfg = Configuration(resources.configuration)
    cfg.setLocale(Locale.forLanguageTag(lang))
    return createConfigurationContext(cfg)
}
