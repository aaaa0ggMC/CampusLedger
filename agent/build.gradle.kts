plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}
// 纯 JVM 模块，仅依赖 :core 的模型与端口；AI Agent 循环基于 JetBrains Koog。
kotlin { jvmToolchain(17) }
dependencies {
    api(project(":core"))
    val koogVersion = "1.4.0"
    val ktorVersion = "3.3.3"
    implementation("ai.koog:agents-core:$koogVersion")
    implementation("ai.koog:agents-tools:$koogVersion")
    implementation("ai.koog:prompt-executor-clients:$koogVersion")
    implementation("ai.koog:prompt-executor-openai-client:$koogVersion")
    implementation("ai.koog:prompt-executor-anthropic-client:$koogVersion")
    implementation("ai.koog:prompt-executor-google-client:${koogVersion}-beta")
    implementation("ai.koog:http-client-ktor:$koogVersion")
    implementation("io.ktor:ktor-client-okhttp:$ktorVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("io.ktor:ktor-client-mock:$ktorVersion")
}
