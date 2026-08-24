plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank Jago"
    provider = "jago"
    versionCode = 7
}

dependencies {
    implementation(project(":lib"))
}
