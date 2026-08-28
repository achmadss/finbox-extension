plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Mandiri"
    country = "ID"
    libVersion = "2.0"
    versionCode = 6
}

dependencies {
    implementation(project(":lib"))
}
