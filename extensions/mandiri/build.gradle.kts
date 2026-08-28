plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Mandiri"
    country = "ID"
    versionCode = 6
}

dependencies {
    implementation(project(":lib"))
}
