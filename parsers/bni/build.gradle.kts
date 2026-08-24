plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank BNI"
    provider = "bni"
    versionCode = 3
}

dependencies {
    implementation(project(":lib"))
}
