plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BNI"
    country = "ID"
    versionCode = 6
}

dependencies {
    implementation(project(":lib"))
}
