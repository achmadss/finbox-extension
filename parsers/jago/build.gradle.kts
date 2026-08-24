plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank Jago"
    provider = "jago"
    versionCode = 8
}

dependencies {
    implementation(project(":lib"))
}
