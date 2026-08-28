plugins {
    id("finbox.plugins.extension")
}

finbox {
    name = "Bank Jago"
    country = "ID"
    libVersion = "2.0"
    versionCode = 10
}

dependencies {
    implementation(project(":lib"))
}
