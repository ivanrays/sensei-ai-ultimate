import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

dependencies {
    implementation("androidx.webkit:webkit:1.16.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    testImplementation("junit:junit:4.13.2")
}

android {
    namespace = "com.sensei.aiultimate"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sensei.aiultimate"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "0.4.3"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}


// Optional original extension archive. When robot-source.zip is present at the
// repository root, package the original dashboard/content/page bridge as Android assets.
val robotSourceArchive = rootProject.file("robot-source.zip")
val robotGeneratedAssets = layout.buildDirectory.dir("generated/robot-dashboard-assets")
val prepareRobotDashboardAssets = tasks.register("prepareRobotDashboardAssets") {
    inputs.file(robotSourceArchive).optional()
    outputs.dir(robotGeneratedAssets)
    doLast {
        val outputRoot = robotGeneratedAssets.get().asFile
        outputRoot.deleteRecursively()
        outputRoot.mkdirs()
        if (!robotSourceArchive.isFile) {
            logger.lifecycle("SENSEI: robot-source.zip not present; using fallback collector.")
            return@doLast
        }
        val allowedRootFiles = setOf(
            "background.js", "content.css", "content.js", "dashboard.css", "dashboard.html",
            "dashboard.js", "favicon.ico", "holiday.css", "holiday.js", "i18n-bundled.js",
            "i18n.js", "icon128.png", "icon16.png", "icon256.png", "icon32.png",
            "icon48.png", "manifest.json", "page-bridge.js", "pocket-partners-client.js",
            "remote-control-card.png", "server-client.js", "vpn-required.css",
            "vpn-required.html", "vpn-required.js"
        )
        ZipFile(robotSourceArchive).use { archive ->
            val entries = archive.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val name = entry.name.trimStart('/')
                if (name.startsWith("ext/") || name.startsWith("../") || name.contains("/../")) continue
                if (name !in allowedRootFiles && !name.startsWith("branding/")) continue
                val destination = outputRoot.resolve("robot-dashboard").resolve(name).canonicalFile
                val canonicalRoot = outputRoot.canonicalFile
                if (!destination.toPath().startsWith(canonicalRoot.toPath())) continue
                destination.parentFile?.mkdirs()
                archive.getInputStream(entry).use { input ->
                    destination.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        val required = listOf("dashboard.html", "dashboard.js", "page-bridge.js", "content.js")
        val missing = required.filterNot { outputRoot.resolve("robot-dashboard/$it").isFile }
        if (missing.isNotEmpty()) {
            throw GradleException("robot-source.zip is incomplete; missing: ${missing.joinToString()}")
        }
        logger.lifecycle("SENSEI: original Robot dashboard, page bridge and content controller packaged.")
    }
}

android.sourceSets.getByName("main").assets.srcDir(robotGeneratedAssets)
tasks.named("preBuild").configure { dependsOn(prepareRobotDashboardAssets) }
