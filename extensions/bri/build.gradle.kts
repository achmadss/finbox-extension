plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank BRI"
    country = "ID"
    libVersion = "2.0"
    versionCode = 12
}

dependencies {
    implementation(project(":lib"))
}
