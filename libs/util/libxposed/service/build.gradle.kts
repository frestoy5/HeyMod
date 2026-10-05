import org.gradle.api.tasks.compile.JavaCompile

plugins {
    id("com.android.library")
    id("com.android.base")
    kotlin("android")
}

// aidl.exe 会在生成的 .java 头部注释里写入完整命令行（含 aidl 源码目录绝对路径）。
// 当仓库路径包含 "\util" 这类片段时，JLS §3.3 的 Unicode 转义预处理会在注释里
// 命中 "\u" 并报 "illegal unicode escape"，导致 javac 直接编译失败。
// 这里在 javac 执行前把这段自动生成的头注释剥掉（对 javac 而言注释内容无意义）。
tasks.withType<JavaCompile>().configureEach {
    doFirst {
        val generatedRoot = project.layout.buildDirectory.dir("generated").get().asFile
        if (generatedRoot.isDirectory) {
            generatedRoot.walkTopDown()
                .filter { it.isFile && it.extension == "java" && it.path.contains("aidl_source_output_dir") }
                .forEach { file ->
                    val original = file.readText(Charsets.UTF_8)
                    val stripped = original.replace(Regex("(?s)/\\*.*?DO NOT MODIFY\\..*?\\*/\\s*"), "")
                    if (stripped != original) file.writeText(stripped, Charsets.UTF_8)
                }
        }
    }
}

private fun findBuildToolsVersion(): String {
    val defaultBuildToolsVersion = "34.0.0" // AGP 8.2.0 need Build Tools 34.0.0
    return File(System.getenv("ANDROID_HOME"), "build-tools").listFiles()?.filter { it.isDirectory }?.maxOfOrNull { it.name }
        ?.also { println("Using build tools version $it") }
        ?: defaultBuildToolsVersion
}

android {
    compileSdk = 34
    namespace = "io.github.libxposed.service"
    sourceSets {
        val main by getting
        main.apply {
            manifest.srcFile("service/service/src/main/AndroidManifest.xml")
            java.setSrcDirs(listOf("service/service/src/main/java"))
            aidl.setSrcDirs(listOf("service/interface/src/main/aidl"))
        }
    }

    defaultConfig {
        minSdk = 24
        targetSdk = 34
        buildToolsVersion = findBuildToolsVersion()
    }
    // Java 17 is required by libxposed-service
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
        resValues = false
        aidl = true
    }

    dependencies {
        compileOnly(libs.androidx.annotation)
    }

}

// I don't know why but this is required to make the AGP use JDK 17 to compile the source code.
// On my machine, even if I set the sourceCompatibility and targetCompatibility to JavaVersion.VERSION_17,
// and run Gradle with JDK 17, the AGP still uses JDK 11 to compile the source code.
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}
