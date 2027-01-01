import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipFile

plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.compose)
}

val iconAssetsSource by configurations.creating { isTransitive = false }
val usedSymbols = listOf(
    "house", "square.grid.2x2.fill", "square.grid.3x3", "music.note", "music.note.list", "mic", "square.stack",
    "magnifyingglass", "ellipsis", "chevron.left", "chevron.right",
    "play.fill", "pause.fill", "forward.end.fill", "backward.end.fill",
    "shuffle", "repeat", "repeat.1", "infinity", "line.3.horizontal",
    "star", "star.fill", "quote.bubble", "quote.bubble.fill", "list.bullet",
    "speaker.fill", "speaker.wave.3.fill", "airplay.audio", "headphones",
    "plus", "checkmark", "plus.circle.fill", "square.and.arrow.up", "text.badge.plus", "badge.plus.radiowaves.right",
    "info.circle", "hand.thumbsdown", "hand.thumbsdown.slash", "star.slash", "pencil", "chevron.down", "circle", "checkmark.circle.fill", "arrow.clockwise", "info",
)
val generatedIconAssets = layout.buildDirectory.dir("generated/usedIconAssets")
abstract class GenerateUsedIconAssets : DefaultTask() {
    @get:InputFiles abstract val sourceAar: ConfigurableFileCollection
    @get:Input abstract val symbols: ListProperty<String>
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction fun generate() {
        val destination = outputDirectory.get().asFile.resolve("glasmio/sfcompose")
        destination.mkdirs()
        ZipFile(sourceAar.singleFile).use { zip ->
            val prefix = "assets/glasmio/sfcompose/"
            fun entry(name: String) = zip.getInputStream(requireNotNull(zip.getEntry(prefix + name)))
            val index = GZIPInputStream(entry("index.sfc")).bufferedReader().readLines()
            check(index.first() == "GSFC1")
            val names = GZIPInputStream(entry("names.sfc")).bufferedReader().readLines()
                .filter { it.substringBefore('\t') in symbols.get() }
            check(names.map { it.substringBefore('\t') }.toSet().containsAll(symbols.get())) {
                "A requested Glasmio symbol name is missing from the complete catalog"
            }
            val paths = names.map { "symbols/${it.substringAfter('\t', it)}.json" }.toSet() + setOf(
                "symbols/index.json", "symbols/resource-selection.json.sfgz",
                "symbols/fill-images/index.json", "symbols/fill-images/highlegibility-0.png",
                "symbols/fill-images/highlegibility-1.png",
            )
            val rows = index.drop(1).map { it.split('\t') }.filter { it[0] in paths }
            check(rows.map { it[0] }.toSet() == paths) { "A required Glasmio symbol is missing" }
            val outputIndex = mutableListOf("GSFC1")
            val shards = mutableMapOf<String, ByteArray>()
            destination.resolve("0.sfc").outputStream().buffered().use { out ->
                var offset = 0
                rows.forEach { row ->
                    val shard = shards.getOrPut(row[1]) { entry("${row[1]}.sfc").use { it.readBytes() } }
                    val start = row[2].toInt()
                    val length = row[3].toInt()
                    out.write(shard, start, length)
                    outputIndex += "${row[0]}\t0\t$offset\t$length"
                    offset += length
                }
            }
            GZIPOutputStream(destination.resolve("index.sfc").outputStream()).bufferedWriter().use {
                it.write(outputIndex.joinToString("\n", postfix = "\n"))
            }
            GZIPOutputStream(destination.resolve("names.sfc").outputStream()).bufferedWriter().use {
                it.write(names.joinToString("\n", postfix = "\n"))
            }
        }
    }
}
val generateUsedIconAssets = tasks.register<GenerateUsedIconAssets>("generateUsedIconAssets") {
    sourceAar.from(iconAssetsSource)
    symbols.set(usedSymbols)
    outputDirectory.set(generatedIconAssets)
}

android {
    namespace = "io.github.neoruaa.glasmio.icons"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 31 }
    buildFeatures { compose = true }
    sourceSets.getByName("main").assets.srcDir("build/generated/usedIconAssets")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

tasks.named("preBuild").configure { dependsOn(generateUsedIconAssets) }

dependencies {
    iconAssetsSource("io.github.neoruaa.glasmio:glasmio-icons:0.1.6@aar")
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.github.nevodev:sfcompose:0.1.2")
    testImplementation(libs.junit)
}
