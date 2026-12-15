# JECh Compatibility Harness (`compat-harness` branch)

独立维护的 Just Enough Characters (JECh) 多版本自动化无头（Headless）兼容性测试框架与回归套件。

## 仓库分支维护状态

| 分支 | 目标 MC 版本 | 状态 | 说明 |
|---|---|---|---|
| `1.21.1` / `multi-version` | MC 1.21.1 (NeoForge / Fabric) | **活跃主线** | JECh 5.0+ 主力维护分支 |
| `1.21.9+` | MC 1.21.10 / 1.21.11 / 26.1.2 / 26.2 / 26.3 | **活跃主线** | 新版本多目标分支（含 26.x 去混淆 / Java 25） |
| `1.12.2` | MC 1.12.2 | **活跃维护** | 经典版本活跃维护分支 |
| `1.21.4` | MC 1.21.4 | 维护分支 | 按需维护 |
| `1.20` | MC 1.20.x | 维护分支 | 1.20 系列分支 |
| `1.19` / `fabric-1.19` | MC 1.19.x | 维护分支 | 1.19 Forge / Fabric 分支 |
| `1.16` | MC 1.16.x | **废弃分支** | 已停止维护 |

## 多版本 Runtime 与 Suite 目录结构

按 `suites/<mc_version>/<loader>/` 隔离各 MC 版本套件（`suites/scenes/` 存放公共场景预设），并通过 `settings.gradle` 懒加载按需激活单个目标版本 runtime：

- **MC 1.16.5** (`runtime-1.16.5-{forge,fabric}`, Java 8, ForgeGradle 7 + Fabric Loom, 生产 SRG / Intermediary 启动)
- **MC 1.18.2 / 1.19.2 / 1.20.1** (`runtime-1.{18.2,19.2,20.1}-{forge,fabric}`, Java 17, MDG Legacy + Fabric Loom, 生产 SRG / Intermediary 启动)
- **MC 1.21.1** (`runtime-1.21.1-{neoforge,fabric}`, Java 21):
  - `suites/1.21.1/neoforge/`: 109 PASS + 1 `incompatible` (`anvilcraft.yaml`)
  - `suites/1.21.1/fabric/`: 15 PASS
- **MC 1.21.10** (`runtime-1.21.10-{neoforge,fabric}`, Java 21, `ResourceLocation` / `level.GameRules`)
- **MC 1.21.11** (`runtime-1.21.11-{neoforge,fabric}`, Java 21, `Identifier` / `gamerules.GameRules`)
- **MC 26.1.2 / 26.2 / 26.3** (`runtime-26.*-{neoforge,fabric}`, Java 25, 去混淆 / Loom 1.17 / `GuiGraphicsExtractor` / `Gui#screen()`)

各版本源码共享架构：
- `runtime-shared/legacy-core`：1.16.5–1.20.1 Java 8 共享纯逻辑、虚拟输入与 JECh L2 探针（覆盖 Mojang / Intermediary / SRG 方法名，编译期零 JECh JAR 依赖）。
- `runtime-shared/legacy-mojang{,-fabric,-forge}` + `legacy-gui-1.18-1.19` / `legacy-gui-1.20` + `runtime-shared/{1.18.2,1.19.2,1.20.1}`：1.18.2–1.20.1 跨版本共享运行时与 `LegacyMcCompat` 适配层。
- `buildSrc`：`ForgeGradleProxyPlugin` / `MavenizerProxyAgent`（解决 FG7 代理与超时问题）+ `ForgeClientProvisioner`（通过官方 Forge Installer 缓存生产 SRG 客户端并导出 `compat-launch-spec.json`）。
- `runtime-shared/1.21.9plus/{common,neoforge,fabric}`：1.21.9+ 跨版本共享核心引擎与探针（全部 JECh 探针使用 `@Pseudo @Mixin(targets = ...)`，编译期零 JECh JAR 依赖）。
- `runtime-shared/gui-1.21.9` vs `runtime-shared/gui-26.2`：隔离 `GuiGraphics` 与 26.2+ `GuiGraphicsExtractor` 渲染捕获层。
- `runtime-shared/{1.21.10,1.21.11,26.2}`：`McVersionCompat` 版本适配桥接层。

## 跨分支组装与工作流

- `.github/workflows/compat-reusable.yml`：支持 `mc_version`（`1.21.1` / `1.21.10` / `1.21.11` / `26.1.2` / `26.2` / `26.3`）与 `loader`，自动切换 JDK 21 / JDK 25 并映射 `1.21.9+` 各子模块（`:neoforge-1.21.11`、`:fabric-1.21.11`、`:neoforge-26.2`、`:fabric-26.2` 等）。
- `.github/workflows/mod-update-compat.yml`：按 `mc_version` 隔离每日模组更新巡检、PR 分支（`chore/compat-mod-updates-<mc_version>`）与回归汇总（仅输出到 Workflow Summary，不自动建 Issue）。
- `templates/main-branch/.github/workflows/daily-mod-update-check.yml`：每日调度入口，默认覆盖 `1.21.1`、`1.21.11`、`26.2`、`26.3`。

## 本地运行示例（fish / bash）

```fish
# 校验全部多版本 YAML 规范（跳过 runtime 加载，2 秒完成）
./gradlew :core:test validateCompatSpecs -PskipRuntime=true

# 编译指定 MC 版本的 runtime
./gradlew :runtime-1.21.11-neoforge:compileJava -PcompatMcVersion=1.21.11 -PcompatLoader=neoforge
./gradlew :runtime-26.2-fabric:compileJava -PcompatMcVersion=26.2 -PcompatLoader=fabric

# 运行指定版本的单个套件
./gradlew runCompatSuite \
  -PcompatMcVersion=1.21.11 \
  -PcompatLoader=neoforge \
  -PcompatSuite=suites/1.21.11/neoforge/jei.yaml \
  -PjechJar=/path/to/jecharacters-1.21.11-neoforge-4.6.9.jar

# 并行运行指定版本的全部套件
./gradlew runCompatMatrix \
  -PcompatMcVersion=26.2 \
  -PcompatLoader=fabric \
  -PcompatSuites=all \
  -PcompatMode=parallel \
  -PcompatConcurrency=2 \
  -PjechJar=/path/to/jecharacters-26.2-fabric-4.6.9.jar
```
