import java.io.File
import java.net.URI
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.cysarnujon.baixar"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cysarnujon.baixar"
        minSdk = 24
        targetSdk = 34
        versionCode = 19
        versionName = "2.7"

        ndk {
            // Celulares do Fernando sao arm64. Sem armeabi-v7a, o APK nao
            // carrega outra copia inteira do Python/yt-dlp/FFmpeg.
            abiFilters += listOf("arm64-v8a")
        }
    }

    // Assinatura fixa do Baixar: a mesma chave em todo build, para o APK novo
    // instalar por cima do antigo sem desinstalar. Antes o assembleDebug usava
    // a chave debug gerada na hora em cada maquina do GitHub Actions, que muda
    // a cada build e obrigava desinstalar/instalar de novo.
    // A chave fica embutida em base64 porque o app e de uso pessoal (fora de
    // loja) e assim nenhum passo manual e necessario. Se um dia for para a
    // loja, mover para os Secrets do GitHub.
    signingConfigs {
        create("baixar") {
            val arquivoChave = layout.buildDirectory.file("baixar-assinatura.jks").get().asFile
            if (!arquivoChave.exists()) {
                arquivoChave.parentFile.mkdirs()
                val base64 =
        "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"
                arquivoChave.writeBytes(Base64.getDecoder().decode(base64))
            }
            storeFile = arquivoChave
            storePassword = "baixarpro"
            keyAlias = "baixar"
            keyPassword = "baixarpro"
        }
    }

    // shrinkResources DESLIGADO (1.9.1): com as 8 fontes embutidas o app
    // passou a fechar ao abrir no aparelho (recurso removido em runtime).
    // O minify continua ligado; o tamanho extra e pequeno perto do motor.
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("baixar")
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("baixar")
        }
    }

    packaging {
        jniLibs {
            keepDebugSymbols.clear()
        }
        resources {
            excludes += listOf(
                "META-INF/*.version",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module",
                "META-INF/com/android/build/gradle/*",
                "kotlin/**",
                "DebugProbesKt.bin"
            )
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

dependencies {
    // 2.5 menor: appcompat e lifecycle sairam (o tema virou o do
    // proprio Android e o codigo so usa o core).
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}

// Fontes embutidas no APK (8 familias livres, OFL, para escolher nas
// configuracoes): os arquivos .ttf sao binarios e nao sobem pelo conector
// do GitHub (so texto), entao o build baixa os pesos oficiais do Google
// Fonts para res/font antes de compilar os recursos. No aparelho as fontes
// vao dentro do APK e funcionam sem internet. Bebas Neue so tem um peso;
// Space Grotesk vai ate 700.
val baixarFontes = tasks.register("baixarFontes") {
    val fontes = mapOf(
        "manrope_400.ttf" to "https://fonts.gstatic.com/s/manrope/v23/xn7_YHE41ni1AdIRqAuZuw1Bx9mbZk79FO_F.ttf",
        "manrope_500.ttf" to "https://fonts.gstatic.com/s/manrope/v23/xn7_YHE41ni1AdIRqAuZuw1Bx9mbZk7PFO_F.ttf",
        "manrope_600.ttf" to "https://fonts.gstatic.com/s/manrope/v23/xn7_YHE41ni1AdIRqAuZuw1Bx9mbZk4jE-_F.ttf",
        "manrope_700.ttf" to "https://fonts.gstatic.com/s/manrope/v23/xn7_YHE41ni1AdIRqAuZuw1Bx9mbZk4aE-_F.ttf",
        "manrope_800.ttf" to "https://fonts.gstatic.com/s/manrope/v23/xn7_YHE41ni1AdIRqAuZuw1Bx9mbZk59E-_F.ttf",
        "spacegrotesk_400.ttf" to "https://fonts.gstatic.com/s/spacegrotesk/v22/V8mQoQDjQSkFtoMM3T6r8E7mF71Q-gOoraIAEj7oUUsj.ttf",
        "spacegrotesk_500.ttf" to "https://fonts.gstatic.com/s/spacegrotesk/v22/V8mQoQDjQSkFtoMM3T6r8E7mF71Q-gOoraIAEj7aUUsj.ttf",
        "spacegrotesk_600.ttf" to "https://fonts.gstatic.com/s/spacegrotesk/v22/V8mQoQDjQSkFtoMM3T6r8E7mF71Q-gOoraIAEj42Vksj.ttf",
        "spacegrotesk_700.ttf" to "https://fonts.gstatic.com/s/spacegrotesk/v22/V8mQoQDjQSkFtoMM3T6r8E7mF71Q-gOoraIAEj4PVksj.ttf",
        "sora_400.ttf" to "https://fonts.gstatic.com/s/sora/v17/xMQOuFFYT72X5wkB_18qmnndmSdSnn-K.ttf",
        "sora_500.ttf" to "https://fonts.gstatic.com/s/sora/v17/xMQOuFFYT72X5wkB_18qmnndmSdgnn-K.ttf",
        "sora_600.ttf" to "https://fonts.gstatic.com/s/sora/v17/xMQOuFFYT72X5wkB_18qmnndmSeMmX-K.ttf",
        "sora_700.ttf" to "https://fonts.gstatic.com/s/sora/v17/xMQOuFFYT72X5wkB_18qmnndmSe1mX-K.ttf",
        "sora_800.ttf" to "https://fonts.gstatic.com/s/sora/v17/xMQOuFFYT72X5wkB_18qmnndmSfSmX-K.ttf",
        "bricolage_400.ttf" to "https://fonts.gstatic.com/s/bricolagegrotesque/v10/3y9U6as8bTXq_nANBjzKo3IeZx8z6up5BeSl5jBNz_19PpbpMXuECpwUxJBOm_OJWiaaD30YfKfjZZoLvRviyM0.ttf",
        "bricolage_500.ttf" to "https://fonts.gstatic.com/s/bricolagegrotesque/v10/3y9U6as8bTXq_nANBjzKo3IeZx8z6up5BeSl5jBNz_19PpbpMXuECpwUxJBOm_OJWiaaD30YfKfjZZoLvSniyM0.ttf",
        "bricolage_600.ttf" to "https://fonts.gstatic.com/s/bricolagegrotesque/v10/3y9U6as8bTXq_nANBjzKo3IeZx8z6up5BeSl5jBNz_19PpbpMXuECpwUxJBOm_OJWiaaD30YfKfjZZoLvcXlyM0.ttf",
        "bricolage_700.ttf" to "https://fonts.gstatic.com/s/bricolagegrotesque/v10/3y9U6as8bTXq_nANBjzKo3IeZx8z6up5BeSl5jBNz_19PpbpMXuECpwUxJBOm_OJWiaaD30YfKfjZZoLvfzlyM0.ttf",
        "bricolage_800.ttf" to "https://fonts.gstatic.com/s/bricolagegrotesque/v10/3y9U6as8bTXq_nANBjzKo3IeZx8z6up5BeSl5jBNz_19PpbpMXuECpwUxJBOm_OJWiaaD30YfKfjZZoLvZvlyM0.ttf",
        "playfair_400.ttf" to "https://fonts.gstatic.com/s/playfairdisplay/v40/nuFvD-vYSZviVYUb_rj3ij__anPXJzDwcbmjWBN2PKdFvUDQ.ttf",
        "playfair_500.ttf" to "https://fonts.gstatic.com/s/playfairdisplay/v40/nuFvD-vYSZviVYUb_rj3ij__anPXJzDwcbmjWBN2PKd3vUDQ.ttf",
        "playfair_600.ttf" to "https://fonts.gstatic.com/s/playfairdisplay/v40/nuFvD-vYSZviVYUb_rj3ij__anPXJzDwcbmjWBN2PKebukDQ.ttf",
        "playfair_700.ttf" to "https://fonts.gstatic.com/s/playfairdisplay/v40/nuFvD-vYSZviVYUb_rj3ij__anPXJzDwcbmjWBN2PKeiukDQ.ttf",
        "playfair_800.ttf" to "https://fonts.gstatic.com/s/playfairdisplay/v40/nuFvD-vYSZviVYUb_rj3ij__anPXJzDwcbmjWBN2PKfFukDQ.ttf",
        "jetbrainsmono_400.ttf" to "https://fonts.gstatic.com/s/jetbrainsmono/v24/tDbY2o-flEEny0FZhsfKu5WU4zr3E_BX0PnT8RD8yKxjPQ.ttf",
        "jetbrainsmono_500.ttf" to "https://fonts.gstatic.com/s/jetbrainsmono/v24/tDbY2o-flEEny0FZhsfKu5WU4zr3E_BX0PnT8RD8-qxjPQ.ttf",
        "jetbrainsmono_600.ttf" to "https://fonts.gstatic.com/s/jetbrainsmono/v24/tDbY2o-flEEny0FZhsfKu5WU4zr3E_BX0PnT8RD8FqtjPQ.ttf",
        "jetbrainsmono_700.ttf" to "https://fonts.gstatic.com/s/jetbrainsmono/v24/tDbY2o-flEEny0FZhsfKu5WU4zr3E_BX0PnT8RD8L6tjPQ.ttf",
        "jetbrainsmono_800.ttf" to "https://fonts.gstatic.com/s/jetbrainsmono/v24/tDbY2o-flEEny0FZhsfKu5WU4zr3E_BX0PnT8RD8SKtjPQ.ttf",
        "baloo2_400.ttf" to "https://fonts.gstatic.com/s/baloo2/v23/wXK0E3kTposypRydzVT08TS3JnAmtdgazapv.ttf",
        "baloo2_500.ttf" to "https://fonts.gstatic.com/s/baloo2/v23/wXK0E3kTposypRydzVT08TS3JnAmtdgozapv.ttf",
        "baloo2_600.ttf" to "https://fonts.gstatic.com/s/baloo2/v23/wXK0E3kTposypRydzVT08TS3JnAmtdjEyqpv.ttf",
        "baloo2_700.ttf" to "https://fonts.gstatic.com/s/baloo2/v23/wXK0E3kTposypRydzVT08TS3JnAmtdj9yqpv.ttf",
        "baloo2_800.ttf" to "https://fonts.gstatic.com/s/baloo2/v23/wXK0E3kTposypRydzVT08TS3JnAmtdiayqpv.ttf",
        "bebasneue_400.ttf" to "https://fonts.gstatic.com/s/bebasneue/v16/JTUSjIg69CK48gW7PXooxW4.ttf"
    )
    doLast {
        val pasta = layout.projectDirectory.dir("src/main/res/font").asFile
        pasta.mkdirs()
        fontes.forEach { (nome, url) ->
            val destino = File(pasta, nome)
            if (!destino.exists() || destino.length() < 20_000) {
                URI(url).toURL().openStream().use { entrada ->
                    destino.outputStream().use { saida -> entrada.copyTo(saida) }
                }
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(baixarFontes) }
