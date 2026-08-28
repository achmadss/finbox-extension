plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BNI"
    versionCode = 5
}

dependencies {
    implementation(project(":lib"))
}
