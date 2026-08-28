plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BNI"
    country = "ID"
    versionCode = 5
}

dependencies {
    implementation(project(":lib"))
}
