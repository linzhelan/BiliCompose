compose 资源文件夹, 会跟随打包, 可使用 System.getProperty("compose.application.resources.dir") 访问.

See <https://github.com/JetBrains/compose-multiplatform/blob/master/tutorials/Native_distributions_and_local_execution/README.md#packaging-resources>

### Versions

#### Libvlc

- macos-arm64: 3.0.20
- macos-x64: 3.0.18
- windows-x64: 3.0.20

#### KCEF / JCEF

桌面端打包时会自动执行 `prepareKcefArchive`：选择当前系统（Windows、Linux、macOS）及 x64/aarch64 的 [JBR JCEF 21.0.13.1（b1163.136）官方归档](https://github.com/JetBrains/JetBrainsRuntime/releases/tag/jbr-release-21.0.13.1b1163.136)，下载失败会重试，使用固定 SHA-512 校验。归档保存在 `app/desktop/build/kcef/`，不需要提交大文件。

- 打包：在对应操作系统运行 `./gradlew :app:desktop:packageDistributionForCurrentOS`（Windows 用 `gradlew.bat`）；也可运行 `packageExe`、`packageMsi`、`packageDmg`、`packageDeb` 或 `createDistributable`。
- 网络不稳定时，先下载对应的官方 tar.gz 文件，再指定 `-PkcefArchive=/绝对路径/文件.tar.gz`；校验仍会执行。归档已缓存后可使用 `--offline`，其他 Gradle 依赖仍需已缓存。
- 原有 appResources 和 VLC 不受影响。Compose 的 `prepareAppResources` 将归档放进安装包和 Gradle `run` 使用的资源目录下的 `kcef-runtime/`。
- 第一次启动时 KCEF 直接读取包内归档并解压至 `~/.bilicompose/kcef/<归档名称>/`。后续复用 `install.lock` 对应的安装，不会联网下载 Chromium。浏览器缓存和日志也在该用户目录内。资源目录存在但缺少归档时会明确报错；不经过 Gradle/Compose 资源处理的直接 IDE 启动仍保留 KCEF 的开发下载方式。
- 离线验证：运行 `createDistributable` 后确认安装镜像内存在 `kcef-runtime/jbr_jcef-*.tar.gz`。使用未启动过应用的新系统用户或临时用户目录，断开网络，然后运行镜像中的可执行文件。首次应显示读取/解包内置浏览器组件而不是下载；初始化后应能创建 WebView（验证码网页本身需要正常联网）。再次启动应复用已解包的组件。调试时可查看 `~/.bilicompose/kcef/debug.log`。
- 升级 JBR 时请同时更新 `app/desktop/kcef-packaging.gradle.kts` 的版本、构建号和对应的 6 个官方校验值，并在各目标操作系统验证 WebView。固定版本是为了可复现，不能无限期不升级 Chromium。

实现依据：[KCEF 安装源码](https://github.com/DatL4g/KCEF/tree/v2024.04.20.4)、[Compose 原生分发资源文档](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html)。原生安装包中包含 JCEF 归档，因此文件体积会增大；裸 JVM uber JAR 不在此离线安装支持范围内。
