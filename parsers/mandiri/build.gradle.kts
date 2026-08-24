plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank Mandiri"
    provider = "mandiri"
    versionCode = 4
}

dependencies {
    implementation(project(":lib"))
}
