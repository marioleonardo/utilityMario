plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

abstract class CargoBuild @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    @get:Internal abstract val crate: DirectoryProperty
    @get:Internal abstract val target: DirectoryProperty
    @get:Internal abstract val ndk: DirectoryProperty
    @get:Input abstract val api: Property<Int>
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun build() {
        val triple = "aarch64-linux-android"
        val host = ndk.get().dir("toolchains/llvm/prebuilt").asFile.listFiles()!!.first()
        exec.exec {
            workingDir(crate)
            environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", "$host/bin/$triple${api.get()}-clang")
            environment("CARGO_TARGET_DIR", target.get().asFile.path)
            commandLine("cargo", "build", "--release", "--locked", "--target", triple)
        }
        target.file("$triple/release/libutilitymario.so").get().asFile
            .copyTo(output.file("arm64-v8a/libutilitymario.so").get().asFile, overwrite = true)
    }
}

android {
    namespace = "io.github.marioleonardo.utilitymario"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "io.github.marioleonardo.utilitymario"
        minSdk = 30
        targetSdk = 37
        versionCode = 3
        versionName = "0.0.3"
        ndk { abiFilters += "arm64-v8a" }
    }

    buildFeatures { compose = true }

    buildTypes {
        release {
            // Per ora senza chiave nostra: basta per installarla a mano.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}

val cargoBuild = tasks.register<CargoBuild>("cargoBuild") {
    crate = rootProject.layout.projectDirectory.dir("native")
    sources.from(fileTree(crate) { exclude("target") })
    target = layout.buildDirectory.dir("cargo")
    ndk = androidComponents.sdkComponents.ndkDirectory
    api = 30
}

androidComponents.onVariants { variant ->
    variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoBuild, CargoBuild::output)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
