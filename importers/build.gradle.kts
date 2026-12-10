plugins { id("org.jetbrains.kotlin.jvm") }
// 纯 JVM 模块，仅依赖 :core 的模型与端口；可单独复用。
kotlin { jvmToolchain(17) }
dependencies {
    api(project(":core"))
    testImplementation("junit:junit:4.13.2")
}
