plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Jago"
    provider = "jago"
    versionCode = 9
}

dependencies {
    implementation(project(":lib"))
}
