plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.monitor"
    compileSdk = 35

    defaultConfig {
        minSdk = 21
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }

    // 打包源码 jar
    val sourcesJar by tasks.registering(Jar::class) {
        archiveClassifier.set("sources")
        from(android.sourceSets["main"].java.srcDirs)
    }

    // 发布配置
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.1.0")
}

// SDK 发布配置 — 生成 AAR 包到 outputs/sdk/ 目录
val sdkAssembleDir = layout.buildDirectory.dir("outputs/sdk")

tasks.register<Copy>("assembleSdk") {
    group = "sdk"
    description = "收集 AAR + sources jar + proguard 规则到 outputs/sdk/"

    dependsOn("assembleRelease")

    from(layout.buildDirectory.dir("outputs/aar")) {
        include("**/*-release.aar")
        rename { "message-monitor-sdk.aar" }
    }
    from(tasks.named("sourcesJar"))
    from(file("consumer-rules.pro"))

    into(sdkAssembleDir)
}

tasks.register<Zip>("packageSdk") {
    group = "sdk"
    description = "打包完整 SDK 发布包（AAR + sources + proguard + 使用说明）"

    dependsOn("assembleSdk")

    from(sdkAssembleDir)
    archiveFileName.set("message-monitor-sdk-${android.defaultConfig.versionName}.zip")
    destinationDirectory.set(layout.buildDirectory.dir("outputs/sdk"))
}
