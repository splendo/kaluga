// No version: both builds that include this module already have the Kotlin plugin on their classpath, at the
// different versions each brings. A const-only module needs nothing else.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

// Only the Kaluga build resolves kotlinter for every module; the `plugins` build applies it per project, so it is
// not on the classpath there.
if (rootProject.name != "kaluga-plugins") {
    apply(plugin = "org.jmailen.kotlinter")
}
