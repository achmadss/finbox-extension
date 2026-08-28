plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BRI"
    provider = "bri"
    versionCode = 11
}

dependencies {
    implementation(project(":lib"))
}
