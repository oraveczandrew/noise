import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

group = "com.github.paramsen"

val libraryVersionName = "2.0.0"

version = libraryVersionName

android.apply {
    namespace = "com.paramsen.noise"

    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig.apply {
        aarMetadata.apply {
            minCompileSdk = 26
        }

        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndkVersion = "29.0.14206865"

        @Suppress("UnstableApiUsage")
        externalNativeBuild.apply {
            cmake.apply {
                arguments.addAll(listOf("-DANDROID_STL=none", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"))
            }
        }
    }

    externalNativeBuild.apply {
        cmake.apply {
            version = "4.1.2"
        }
    }

    lint.apply {
        targetSdk = 37
    }

    testOptions.apply {
        targetSdk = 37
    }

    buildTypes.apply {
        getByName("release") {
            isMinifyEnabled = false
            setProguardFiles(listOf(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"))
        }
    }

    externalNativeBuild.apply {
        cmake.apply {
            path = file("CMakeLists.txt")
        }
    }

    /* verify that kissfft is initialized */
    tasks.register<Task>("verifyKissfftInitialized") {
        group = "init"
        description = "Verify that kissfft is initialized"

        if (!(File(project.projectDir.absolutePath + "/src/main/native/kissfft/kiss_fft.c").exists())) {
            throw Exception("Initialize git submodules before building (read \"development\" section in readme)")
        }
    }

    compileOptions.apply {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    /* jitpack.io conf */
    /*tasks.register("sourcesJar", Jar) {
        from android.sourceSets.main.java.srcDirs
        classifier = "sources"
    }
    tasks.register("javadoc", Javadoc) {
        failOnError false
        source = android.sourceSets.main.java.sourceFiles
        classpath(+= project.files(android.getBootClasspath().join(File.pathSeparator)))
        classpath(+= configurations.compile)
    }
    tasks.register("javadocJar", Jar) {
        dependsOn javadoc
        classifier = "javadoc"
        from javadoc.destinationDir
    }
    artifacts {
        archives sourcesJar
        archives javadocJar
    }*/

    publishing.apply {
        singleVariant("release") {
            withSourcesJar()
            withJavadocJar()
        }
    }
}

dependencies.apply {
    androidTestRuntimeOnly(libs.androidx.test.runner)
}

kotlin.apply {
    compilerOptions.apply {
        jvmTarget.set(JvmTarget.JVM_11)
        freeCompilerArgs.add("-Xcompanion-blocks-and-extensions")
        freeCompilerArgs.add("-Xexplicit-api=strict")
    }
}