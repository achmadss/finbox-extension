package dev.achmad.finbox.gradle

/**
 * DSL block for a finbox extension module:
 *
 * ```kotlin
 * finbox {
 *     name = "Bank BRI"
 *     country = "ID"
 *     versionCode = 1
 * }
 * ```
 *
 * The extension class is not named here: annotate it with `@Extension` and the
 * `:compiler` KSP processor generates the entry point the manifest points at.
 */
open class FinboxExtension {
    /** What the user reads, e.g. "Bank BRI". */
    var name: String = ""

    /**
     * Where this extension's provider operates, ISO 3166-1 alpha-2.
     *
     * Nothing reads it yet — the filter that will is a later stage. It is
     * declared now because a metadata key added after extensions are published
     * needs every one of them rebuilt to carry it, and this rebuild is
     * happening anyway.
     */
    var country: String = ""
    var versionCode: Int = 1

    /**
     * `<libVersion>.<versionCode>`, e.g. 1.0.3. The app falls back to the part
     * before the last dot when an APK omits its `finbox.extension.lib` metadata,
     * so the two can never disagree.
     */
    fun versionName(libVersion: String): String = "$libVersion.$versionCode"
}
