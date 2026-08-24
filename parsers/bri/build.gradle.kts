plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank BRI"
    provider = "bri"
    versionCode = 11
}

dependencies {
    implementation(project(":lib"))
}
