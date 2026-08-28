plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BRI"
    versionCode = 11
}

dependencies {
    implementation(project(":lib"))
}
