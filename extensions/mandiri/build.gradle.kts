plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Mandiri"
    provider = "mandiri"
    versionCode = 5
}

dependencies {
    implementation(project(":lib"))
}
