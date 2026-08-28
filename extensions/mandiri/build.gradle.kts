plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Mandiri"
    country = "ID"
    versionCode = 5
}

dependencies {
    implementation(project(":lib"))
}
