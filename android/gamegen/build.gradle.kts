// A játék beépítése a stúdióba: a játék forrásának átírása élő számokra (lásd src/main/kotlin/gamegen/GameGen.kt).
// A stúdió motorjának tiszta Kotlin részét (számkereső, katalógus, repó-ZIP) közvetlenül az app forrásából fordítja, hogy a
// literál-azonosítók biztosan ugyanazok legyenek, mint amit az app a repó ZIP-jéből számol.
plugins { id("org.jetbrains.kotlin.jvm") }

kotlin {
    jvmToolchain(17)
    sourceSets["main"].kotlin.apply {
        srcDir("../app/src/main/java")
        // az app forrásából csak a stúdió motorja (az Android nélküli rész)
        include("gamegen/**", "hu/gamestudio/app/studio/**")
        exclude("**/StudioStore.kt")
    }
}

tasks.register<JavaExec>("generate") {
    group = "build"
    description = "A játék forrásának beépítése a stúdióba (app/build/generated/game)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("gamegen.GameGenKt")
    val gameDir = System.getenv("GAME_DIR")?.takeIf { it.isNotBlank() } ?: rootProject.file("../game").path
    args(gameDir, rootProject.file("app/build/generated/game").path, file("exclude.txt").path)
    jvmArgs("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8")
    // mindig fut: a játék-mappa a Gradle-en kívül változik
    outputs.upToDateWhen { false }
}
