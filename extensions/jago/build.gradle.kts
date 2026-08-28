plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Jago"
    versionCode = 9
}

dependencies {
    implementation(project(":lib"))
}
