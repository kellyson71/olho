import java.util.Properties

plugins { id("com.android.application") }

// Dados da câmera de casa: só na compilação pessoal, nunca na pública (-Ppublico).
val camera = Properties().apply { rootProject.file("camera.properties").takeIf { it.exists() && !project.hasProperty("publico") }?.reader()?.use(::load) }
val versao = file("../versao.txt").readText().trim()

android {
    namespace = "br.kr.olho"
    compileSdk = 37
    defaultConfig {
        applicationId = "br.kr.olho"
        minSdk = 31
        targetSdk = 36
        versionName = versao
        versionCode = versao.split('.').map { it.toInt() }.let { it[0] * 10000 + it[1] * 100 + (it.getOrNull(2) ?: 0) }
        ndk { abiFilters += "arm64-v8a" }
        val dados = if (camera.isEmpty) "" else listOf("usuario", "senha", "ip").joinToString("\n") { camera.getProperty(it) }
        buildConfigField("String", "CAMERA", "\"" + dados.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"")
        buildConfigField("String", "REPO", "\"kellyson71/olho\"")
    }
    buildFeatures { buildConfig = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
