plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank Mandiri"
    provider = "mandiri"
    versionCode = 5
}

dependencies {
    implementation(project(":lib"))
}
