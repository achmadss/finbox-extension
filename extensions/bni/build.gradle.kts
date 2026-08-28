plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BNI"
    provider = "bni"
    versionCode = 5
}

dependencies {
    implementation(project(":lib"))
}
