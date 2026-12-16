plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    // 設定の「ライセンス」に出す依存のライブラリの一覧を、ビルド時に依存の POM から res/raw/aboutlibraries.json に
    // 書き出す (ビルドの種類ごと)。読むのは data/licenses (AboutLibraries のランタイムのライブラリは使わない)
    alias(libs.plugins.aboutlibraries.android)
}

// OAuth の戻り先のスキーム (applicationId 由来の逆ドメイン。スキームに `_` は使えないので `-`)。
// debug / benchmark は applicationId が別なので、スキームも分けないと release と戻りを取り合う
val oauthRedirectScheme = "es.aria-on-the-planet.quasar"
fun com.android.build.api.dsl.VariantDimension.oauthRedirectScheme(scheme: String) {
    manifestPlaceholders["oauthRedirectScheme"] = scheme
    buildConfigField("String", "OAUTH_REDIRECT_SCHEME", "\"$scheme\"")
}

android {
    namespace = "es.aria_on_the_planet.quasar"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    // .so の strip (release / benchmark) に使う NDK。:llama と揃える (無いと AGP の既定の版を探し、無ければ strip せずに入れる)
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "es.aria_on_the_planet.quasar"
        minSdk = 33
        targetSdk = 37
        versionCode = 6
        versionName = "1.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        manifestPlaceholders["appLabel"] = "@string/app_name"
        oauthRedirectScheme(oauthRedirectScheme)
    }

    // リリース鍵は環境変数から読む (CI の release ワークフローが入れる)。無ければ release は未署名で作る。
    // 鍵・パスワードはリポジトリ・gradle.properties に置かない
    val releaseKeystore = providers.environmentVariable("QUASAR_KEYSTORE_PATH").orNull
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("QUASAR_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("QUASAR_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("QUASAR_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        // 開発用のビルドは release と別のアプリ (.debug) にして、release を入れた端末にも横に並べて入れられるようにする
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "@string/app_name_debug"
            oauthRedirectScheme("$oauthRedirectScheme.debug")
        }
        release {
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            optimization {
                enable = true
            }
        }
        // 性能の測定用 (release と同じ設定で、debug 鍵で署名する。applicationId は debug と同じなので入れ替えてもデータは残る)。
        // 測定にデバッグ用のギャラリーを使えるよう、ソースは debug と共有する (src/debug)
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "@string/app_name_debug"
            oauthRedirectScheme("$oauthRedirectScheme.debug")
        }
    }
    // 端末内の翻訳 (llama.cpp + PLaMo 3 Translate) を入れるか。full = 入れる (NDK・llama.cpp の submodule が要る)、
    // lite = 入れない。applicationId は同じなので、互いに上書きして入れ替えられる (lite は full の残したモデルを消す)
    flavorDimensions += "translation"
    productFlavors {
        create("full") {
            dimension = "translation"
            isDefault = true
            // 配布用の full は ABI ごとに分けて作る (CI の release が arm64-v8a・x86_64 で 1 回ずつ)。llama.cpp の .so は
            // x86_64 だけで約 10MB あり、端末 (arm64) 向けに入れると倍近くになるため。指定しなければ全部入り (開発・エミュレーター)
            providers.gradleProperty("quasar.fullAbi").orNull?.let { abi ->
                ndk { abiFilters += abi }
            }
        }
        create("lite") {
            dimension = "translation"
        }
    }
    sourceSets {
        getByName("benchmark").setRoot("src/debug")
        // ギャラリーの翻訳の画面 (full は :llama を直に使う、lite は無いと出すだけ)
        maybeCreate("fullBenchmark").setRoot("src/fullDebug")
        maybeCreate("liteBenchmark").setRoot("src/liteDebug")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // per-app language: res の values-xx から locales_config.xml を作り、manifest の localeConfig に入れる。
    // 既定の言語 (values/) は res/resources.properties の unqualifiedResLocale
    androidResources {
        generateLocaleConfig = true
    }
}

// Compose コンパイラのレポート (Composable ごとの skippable / restartable・引数の安定性)。
// `./gradlew :app:compileBenchmarkKotlin -PcomposeReports --rerun` で app/build/compose_compiler/ に出る
if (providers.gradleProperty("composeReports").isPresent) {
    composeCompiler {
        reportsDestination = layout.buildDirectory.dir("compose_compiler")
        metricsDestination = layout.buildDirectory.dir("compose_compiler")
    }
}

// オンデバイス翻訳 (:llama) の .so をファイルとして展開する。llama.cpp は CPU の機能ごとのバックエンド
// (libggml-cpu-*.so) を nativeLibraryDir から探して読むため (APK の中のままでは見つからない)。
// CPU の版は llama.cpp が全部作る (arm64 7 つ・x86_64 14 個) が、NPU が無いときの予備なので APK には次だけを入れる
// (無い版は探す対象にならず、その CPU で動く残りのうち最も良いものが選ばれる):
//   arm64: armv8.0 (NEON) / armv8.2_2 (dotprod + FP16) / armv8.6 (i8mm)。SVE2・SME の版の CPU は armv8.6 で動く
//   x86_64: sse42 / haswell (AVX2)。Android の x86_64 は SSE4.2 が必須なので x64 は要らない。AVX2 の無いエミュレーター
//   (ゲストに見えるのが AVX・F16C まで) は sse42 になる
// llama.cpp を上げて版が増えたら、ここと release のワークフローの確認 (CPU の版の一覧) を見直す
val droppedCpuVariants = listOf(
    "android_armv8.2_1", "android_armv9.0_1", "android_armv9.2_1", "android_armv9.2_2",
    "x64", "sandybridge", "ivybridge", "piledriver", "alderlake",
    "skylakex", "cannonlake", "cascadelake", "icelake", "cooperlake", "zen4", "sapphirerapids",
)
androidComponents {
    onVariants(selector().withFlavor("translation" to "full")) { variant ->
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
        variant.packaging.jniLibs.excludes.addAll(droppedCpuVariants.map { "**/libggml-cpu-$it.so" })
    }
}

// Room のスキーマ (版ごとの JSON)。キャッシュなので移行は書かず作り直すが、変更の履歴として残す
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // 予測型「戻る」(NavigationBackHandler)
    implementation(libs.androidx.navigationevent.compose)
    // 画面遷移 (Activity は 1 つで、画面の行き来は Navigation 3)。ViewModel は画面 (エントリ) ごと
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    // 設定の保存
    implementation(libs.androidx.datastore.preferences)
    // 通知の定期的な確認 (ui/pullnotification/)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.exifinterface)
    // 編集履歴の版どうしの差分 (domain/model/VersionDiff.kt)
    implementation(libs.java.diff.utils)
    // API の結果のキャッシュ (ポスト・アカウント等。data/cache/)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    // OAuth のログイン画面を開く (Custom Tabs)
    implementation(libs.androidx.browser)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    // Material 3 の Custom colors (harmonize / ColorRoles) に使う
    implementation(libs.material.components)
    implementation(libs.coil.network.okhttp)
    // 添付する動画 (端末内) のサムネイル
    implementation(libs.coil.video)
    // アニメーション画像 (GIF / Motion WebP は coil-gif = Android の ImageDecoder、APNG は LINE の apng-drawable)
    implementation(libs.coil.gif)
    implementation(libs.apng.drawable)
    // 投稿画面に埋め込む Photo Picker (Android 14 + SDK 拡張 15 以上。それ以外は OS 標準の Photo Picker)
    implementation(libs.androidx.photopicker.embedded.compose)
    // クイック投稿バーの背景ブラー (後ろの一覧をぼかす)
    implementation(libs.haze.blur)
    // メディアの再生 (インライン / メディアビューア)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.ui.compose)
    implementation(libs.androidx.media3.ui.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // オンデバイス翻訳 (llama.cpp)。full のフレーバーだけ
    "fullImplementation"(project(":llama"))
    // アプリが前面か (裏に回ったら翻訳のモデルを解放する)
    implementation(libs.androidx.lifecycle.process)
    // 性能の測定: Perfetto のトレースに Composable 単位の区間を出す (composition tracing)
    "benchmarkImplementation"(libs.androidx.compose.runtime.tracing)
    "benchmarkImplementation"(libs.androidx.tracing.perfetto.binary)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
