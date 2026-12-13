# JECh Compatibility Harness (`compat-harness` branch)

独立维护的 Just Enough Characters (JECh 5.0.0+) 自动化无头（Headless）兼容性测试框架与回归套件，当前覆盖 Minecraft **1.21.1**：

- **NeoForge 1.21.1** (`suites/mods/*.yaml`): **109 / 109 PASS**（含全部业务模组与 4 大配置库；`anvilcraft.yaml` 标记为 `status: incompatible`）
- **Fabric 1.21.1** (`suites/fabric/*.yaml`): **15 / 15 PASS**（覆盖 Fabric 专有模组、Intermediary 钩子与独立移植模组）

## 跨分支工具传递与组装架构

`compat-harness` 作为主仓库 `Towdium/JustEnoughCharacters` 内的**独立孤儿分支（orphan branch）**维护，与各 MC 版本源码分支解耦，共享同一仓库的 GitHub Actions、Secrets（`CF_API_KEY`）与 Issue 触发能力。

`.github/workflows/compat-reusable.yml` 支持 **3 种 JECh JAR 传递/组装方式**：

1. **Artifact 传递模式（推荐，PR / CI 默认）**
   - 代码分支（如 `1.21.1`）的 `build-jech` job 编译 `:neoforge:build` / `:fabric:build` 并上传 `jech-built-jars-*` Artifact；
   - 通过 `uses: Towdium/JustEnoughCharacters/.github/workflows/compat-reusable.yml@compat-harness` 调用本分支工作流，传入 `jech_artifact_name`，自动检出 `compat-harness` + 下载 Artifact + 注入 `-PjechJar=...` 运行测试。
2. **双 Checkout 现场编译模式（手动 `workflow_dispatch`）**
   - 不传 `jech_artifact_name` 与 `jech_jar_url` 时，runner 自动双检出 `compat-harness`（到 `harness/`）与目标 `jech_ref`（到 `jech-src/`），现场构建目标 Loader 的 JAR 并装配进 harness。
3. **直链 URL 模式（验证已发布 Release / 外部构建）**
   - 传入 `jech_jar_url`，跳过源码编译直接下载 JAR 注入测试。

## 接入主分支（Workflow + Issue 自动扫描）

GitHub 要求 Issue Form 模板与 `issues` / `pull_request` 触发入口位于默认分支 / 目标代码分支。`templates/main-branch/.github/` 已准备好可直接拷贝的薄封装文件：

- `.github/ISSUE_TEMPLATE/mod-compat.yml` + `config.yml`：结构化收集模组名、Modrinth/CurseForge 链接、MC 版本、Loader 与复现步骤；
- `.github/workflows/compat-check.yml`：PR 改动 `generate.yaml` 或源码时自动编译 JECh 并调用 `@compat-harness` 跑 smoke/指定套件；
- `.github/workflows/issue-compat-triage.yml`：新开兼容 Issue 时自动调用 `issue-compat-scan.yml@compat-harness` 运行 `scripts/scan-compat-issue.py`，扫描 `generate.yaml` 与 `suites/`，自动打标签并回复诊断摘要。

## 本地运行示例

```bash
# 校验全部 YAML 规范
./gradlew validateCompatSpecs

# 运行单个 NeoForge 套件
./gradlew runCompatSuite \
  -PcompatLoader=neoforge \
  -PcompatSuite=suites/mods/jei.yaml \
  -PjechJar=/path/to/jecharacters-1.21.1-neoforge-5.0.0.jar

# 并行运行全部 Fabric 套件
./gradlew runCompatMatrix \
  -PcompatLoader=fabric \
  -PcompatSuites="$(ls suites/fabric/*.yaml | paste -sd, -)" \
  -PcompatMode=parallel \
  -PcompatConcurrency=4 \
  -PjechJar=/path/to/jecharacters-1.21.1-fabric-5.0.0.jar
```
