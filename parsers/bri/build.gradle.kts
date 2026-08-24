plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank BRI"
    provider = "bri"
    versionCode = 9
}

dependencies {
    implementation(project(":lib"))
}
