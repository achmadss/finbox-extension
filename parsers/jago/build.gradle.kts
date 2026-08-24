plugins {
    id("finbox.plugins.parser")
}

finbox {
    name = "Bank Jago"
    provider = "jago"
    versionCode = 9
}

dependencies {
    implementation(project(":lib"))
}
