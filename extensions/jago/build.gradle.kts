plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Jago"
    country = "ID"
    versionCode = 10
}

dependencies {
    implementation(project(":lib"))
}
