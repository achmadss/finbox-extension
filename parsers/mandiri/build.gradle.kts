plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank Mandiri"
    provider = "mandiri"
    versionCode = 3
}

dependencies {
    implementation(project(":lib"))
}
