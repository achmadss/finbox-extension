plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank BNI"
    provider = "bni"
    versionCode = 4
}

dependencies {
    implementation(project(":lib"))
}
