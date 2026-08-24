plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank BRI"
    provider = "bri"
    versionCode = 10
}

dependencies {
    implementation(project(":lib"))
}
