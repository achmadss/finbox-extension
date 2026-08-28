plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Jago"
    country = "ID"
    versionCode = 9
}

dependencies {
    implementation(project(":lib"))
}
