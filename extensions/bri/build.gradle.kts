plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BRI"
    country = "ID"
    versionCode = 11
}

dependencies {
    implementation(project(":lib"))
}
