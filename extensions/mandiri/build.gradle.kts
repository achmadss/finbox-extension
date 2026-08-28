plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Mandiri"
    versionCode = 5
}

dependencies {
    implementation(project(":lib"))
}
