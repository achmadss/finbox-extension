package dev.achmad.finbox.gradle

/**
 * DSL block for a finbox extension module:
 *
 * ```kotlin
 * finbox {
 *     name = "Bank BRI"
 *     country = "ID"
 *     libVersion = "2.0"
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

    /**
     * Which extension API this extension is built against.
     *
     * Per extension rather than one value for the repo, so an extension that
     * still works on an older API is not forced to be rebuilt every time the
     * API grows. Each version pins a finbox-android commit in
     * gradle.properties, and the plugin resolves that commit.
     *
     * Must be one of [VALID_LIB_VERSIONS], checked at configure time: a typo
     * would otherwise resolve nothing and fail as a missing dependency.
     */
    var libVersion: String = VALID_LIB_VERSIONS.last()

    var versionCode: Int = 1

    /**
     * `<libVersion>.<versionCode>`, e.g. 2.0.3. The app falls back to the part
     * before the last dot when an APK omits its `finbox.extension.lib` metadata,
     * so the two can never disagree.
     */
    fun versionName(libVersion: String): String = "$libVersion.$versionCode"

    companion object {
        /**
         * Every API version an extension may declare.
         *
         * The list the app checks against is FinboxConfig.SUPPORTED_LIB_VERSIONS,
         * and these two have to agree: building against a version the app does
         * not load produces an APK that installs and never runs.
         */
        val VALID_LIB_VERSIONS = listOf("2.0")
    }
}
