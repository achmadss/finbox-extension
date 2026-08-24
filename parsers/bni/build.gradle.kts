plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank BNI"
    provider = "bni"
    versionCode = 5
}

dependencies {
    implementation(project(":lib"))
}
