# JustEnoughCharacters (通用拼音搜索)

> 说明：受仓库历史默认分支限制，当前 `1.18` 分支仅用作项目主页（存放说明、分支索引、模组支持列表与通用 CI 编排）。原 Minecraft 1.18 源码已归档至 `1.18-archive` 分支。

## 简介

**JustEnoughCharacters (JECh)** 为 Minecraft 原版及常见模组的搜索框提供中文拼音搜索支持，覆盖物品栏、JEI / EMI / REI、存储与物流终端、模组手册、配置界面等。

- 支持简体与繁体中文，支持原文、全拼、首字母缩写及混合输入；
- 支持全拼、内置与自定义双拼方案、大千注音、模糊音与自定义单字/多字词典；
- 5.1.0+ 提供统一游戏内 OreUI 配置界面，并新增**全版本通用的数据驱动模组兼容 API**（零编译依赖）。

## 分支说明

| 分支 | 对应版本 | 状态 | 说明 |
| :--- | :--- | :--- | :--- |
| `1.21.9+` | MC 1.21.10 / 1.21.11 / 26.1.2 / 26.2 / 26.3 | **活跃维护** | NeoForge & Fabric 新版本分支 |
| `1.21.1` | MC 1.21.1 – 1.21.8 | **活跃维护** | NeoForge & Fabric 1.21.1 分支 |
| `multiple-version` | MC 1.16.5 / 1.18.2 / 1.19.2 / 1.20.1 | **活跃维护** | Forge & Fabric 多版本统一分支 |
| `1.12.0` | MC 1.12.2 | **活跃维护** | 1.12.2 长期维护分支 |
| `jech-ui-core` / `jech-config-core` | 跨版本共享库 | **活跃维护** | 纯 Java 8 OreUI 配置界面与 SPI 配置核心 |
| `compat-harness` | 兼容测试 | **活跃维护** | 多版本模组兼容测试工具与用例 |
| `1.21.4` | MC 1.21.4 | 已废弃 | 停止维护 |
| `1.20` | MC 1.20.x | 已废弃 | 停止维护（已迁至 `multiple-version`） |
| `1.19` / `fabric-1.19` | MC 1.19.x | 已废弃 | 停止维护（已迁至 `multiple-version`） |
| `1.18-archive` / `fabric-1.18` | MC 1.18.x | 已废弃 | 原 1.18 源码归档，停止维护 |
| `1.16` | MC 1.16.x | 已废弃 | 停止维护（已迁至 `multiple-version`） |

## 模组支持列表

<!-- COMPAT-MATRIX-SUMMARY:START -->
当前共收录 **207** 项，完整列表见 **[COMPATIBILITY.md](./COMPATIBILITY.md)**（自动更新）。

| MC 版本 | 分支 | 支持 (`Y`) | 已自动测试 | 暂不支持 (`N`) | 待确认 (`?`) |
| :--- | :--- | :---: | :---: | :---: | :---: |
| **26.3** | `1.21.9+` | 54 | 0 | 3 | 1 |
| **26.2** | `1.21.9+` | 56 | 0 | 0 | 1 |
| **26.1.2** | `1.21.9+` | 85 | 0 | 1 | 1 |
| **1.21.11** | `1.21.9+` | 54 | 0 | 5 | 0 |
| **1.21.1** | `1.21.1` | 129 | 125 | 0 | 1 |
| **1.20.1** | `multiple-version` | 3 | 0 | 5 | 109 |
| **1.19.2** | `multiple-version` | 4 | 0 | 0 | 79 |
| **1.18.2** | `multiple-version` | 4 | 0 | 0 | 67 |
| **1.16.5** | `multiple-version` | 4 | 0 | 0 | 56 |
| **1.12.2** | `1.12.0` | 89 | 0 | 0 | 11 |
<!-- COMPAT-MATRIX-SUMMARY:END -->

---

## 面向模组作者：数据驱动兼容 API（JECh 5.1.0+）

从 **JECh 5.1.0** 起，第三方模组只需在自己的 JAR 内放置 `META-INF/jecharacters.json`（或通过 `META-INF/jecharacters/**/*.json`、`fabric.mod.json`、`mods.toml` / `neoforge.mods.toml` 声明），即可主动为自己的搜索框启用拼音搜索，**无需引入任何 JECh 编译依赖，也无需等待 JECh 更新**。

- **支持范围**：Minecraft **1.16.5 – 26.3** 全平台通用（**Fabric / Forge / NeoForge**）；
- **合并优先级**：JECh 内置规则 → 模组数据驱动声明 → 玩家本地 `config/jecharacters-extra.json`；
- **完整规范与全部示例**：请参阅 **[docs/compat-api.md](./docs/compat-api.md)**（涵盖目录扫描、元数据声明、`conditions`/`entries` 条件分组、方法签名规范、内嵌 `lucene` 规则、`removals` 与日志调试）。

### 快速上手示例（`META-INF/jecharacters.json`）

```json
{
  "schemaVersion": 1,
  "contains": [
    "com.example.mymod.client.SearchScreen:matchesFilter(Ljava/lang/String;Ljava/lang/String;)Z"
  ],
  "startsWith": [
    "com.example.mymod.client.QuickFinder:matchesPrefix(Ljava/lang/String;Ljava/lang/String;)Z"
  ],
  "regExp": [
    "com.example.mymod.client.RegexBox:testPattern(Ljava/lang/String;Ljava/lang/String;)Z"
  ]
}
```

> 启动游戏后在 `latest.log` 搜索 `[JechCompat]` 即可确认规则加载状态；玩家/整合包也可通过 `config/jecharacters-extra.json` 追加或覆盖规则。

---

## 反馈模组兼容问题

如果某个模组的搜索框还不支持拼音，或更新后失效：

1. 在 Issues 选择 **Mod 兼容反馈 / Mod Compatibility Request** 模板，填写模组链接、Minecraft 版本与加载器；
   - **MC 1.21.1 – 26.3（NeoForge / Fabric）**：CI 会自动在约 20 秒内构建专属 **自测探针 `.jar`** 并提供直链下载，放入 `mods/` 测试后点击聊天栏「一键上传」贴回链接，CI 即可自动生成合并 PR；
   - **旧版本（1.12.2 / 1.16.5 – 1.20.1 / Forge）**：CI 会自动检查现有配置并进行字节码静态分诊；
2. 如果你是模组作者，欢迎直接使用上方的 **数据驱动兼容 API**，或向对应版本分支提交 PR。

## 致谢

- 原作者：Towdium
- 后续版本维护与贡献：yzl210、vfyjxf、Death-123 及所有贡献者
- 拼音词库：rime-terra-pinyin（地球拼音）、pinyin-data
