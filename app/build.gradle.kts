plugins {
    id("com.android.application") version "8.9.1"
    id("org.jetbrains.kotlin.android") version "2.1.20"
    id("com.google.devtools.ksp") version "2.1.20-2.0.1"
}

android {
    namespace = "br.fabricaafiliados.autonomo"
    compileSdk = 34
    providers.gradleProperty("androidCompileSdkExtension").orNull?.toIntOrNull()?.let {
        compileSdkExtension = it
    }
    providers.gradleProperty("androidBuildTools").orNull?.takeIf(String::isNotBlank)?.let {
        buildToolsVersion = it
    }
    defaultConfig {
        applicationId = "br.fabricaafiliados.autonomo"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += setOf("arm64-v8a", "x86_64")
        }
        // BuildConfig.DEBUG é usado para restringir o gatilho de teste
        // automatizado do painel, que de outro modo permitiria a qualquer app
        // instalado iniciar uma execução real da macro da Shopee.
        buildFeatures {
            buildConfig = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets.getByName("main").assets.srcDir(rootProject.file("vendor/kokoro/assets"))
    androidResources { noCompress += listOf("onnx", "bin") }
}
kotlin {
    jvmToolchain(17)
    // JNI do sherpa 1.12.15 procura invoke(float[]): Integer por reflexão.
    compilerOptions { freeCompilerArgs.add("-Xlambdas=class") }
}
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
dependencies {
    implementation(files(rootProject.file("vendor/sherpa-onnx/sherpa-onnx-1.12.15.aar")))
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-full:6.0.3")
    runtimeOnly("com.arthenica:smart-exception-java:0.2.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
}

tasks.register("verificarKokoro") {
    doLast {
        check(rootProject.file("vendor/sherpa-onnx/sherpa-onnx-1.12.15.aar").isFile &&
            rootProject.file("vendor/kokoro/assets/kokoro/manifest.json").isFile) {
            "Prepare as vozes offline: python3 scripts/preparar_kokoro.py"
        }
    }
}
tasks.named("preBuild") { dependsOn("verificarKokoro") }
