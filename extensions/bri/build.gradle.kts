plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BRI"
    country = "ID"
    versionCode = 12
}

dependencies {
    implementation(project(":lib"))
}
