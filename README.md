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
| **26.3** | `1.21.9+` | 52 | 0 | 3 | 1 |
| **26.2** | `1.21.9+` | 56 | 0 | 0 | 1 |
| **26.1.2** | `1.21.9+` | 85 | 0 | 1 | 1 |
| **1.21.11** | `1.21.9+` | 54 | 0 | 5 | 0 |
| **1.21.1** | `1.21.1` | 128 | 125 | 0 | 1 |
| **1.20.1** | `multiple-version` | 3 | 0 | 5 | 109 |
| **1.19.2** | `multiple-version` | 4 | 0 | 0 | 79 |
| **1.18.2** | `multiple-version` | 4 | 0 | 0 | 67 |
| **1.16.5** | `multiple-version` | 4 | 0 | 0 | 56 |
| **1.12.2** | `1.12.0` | 89 | 0 | 0 | 11 |
<!-- COMPAT-MATRIX-SUMMARY:END -->

---

## 面向模组作者：数据驱动兼容 API（JECh 5.1.0+）

从 **JECh 5.1.0** 起，第三方模组只需在自己的 JAR 内放置 JSON 文件，即可主动声明需要支持拼音搜索的方法，**无需引入任何 JECh 编译依赖，也无需等待 JECh 更新**。

- **支持范围**：Minecraft **1.16.5 – 26.3** 全平台通用（**Fabric / Forge / NeoForge**）。
- **合并优先级**（后者覆盖前者）：JECh 内置规则 → 各模组数据驱动声明 → 玩家本地 `config/jecharacters-extra.json`。

### 1. 文件放置与声明方式（支持任意组合）

1. **标准单文件（最推荐）**：直接放入模组资源的 `META-INF/jecharacters.json`。
2. **多文件目录**：放入 `META-INF/jecharacters/**/*.json`（按相对路径字典序自动扫描加载）。
3. **加载器元数据声明（可选，适合自定义路径或内联）**：
   - **Fabric (`fabric.mod.json`)**：在 `custom.jecharacters` 中填写资源路径字符串、路径数组，或直接内联 JSON 对象：
     ```json
     {
       "custom": {
         "jecharacters": "compat/jech.json"
       }
     }
     ```
   - **NeoForge (`META-INF/neoforge.mods.toml`) / Forge (`META-INF/mods.toml`)**：在 `[modproperties.<你的modId>]` 下声明路径字符串或数组：
     ```toml
     [modproperties.your_mod_id]
     jecharacters = "compat/jech.json"
     # 或多文件：
     # jecharacters = ["compat/jech-common.json", "compat/jech-extra.json"]
     ```

### 2. JSON 格式与示例

#### 最小示例（`META-INF/jecharacters.json`）

```json
{
  "schemaVersion": 1,
  "contains": [
    "com.example.mymod.client.SearchScreen:matchesFilter(Ljava/lang/String;Ljava/lang/String;)Z",
    "com.example.mymod.client.SearchScreen:lambda$refresh$0(Ljava/lang/String;Lcom/example/mymod/Entry;)Z"
  ],
  "startsWith": [
    "com.example.mymod.client.QuickFinder:matchesPrefix(Ljava/lang/String;Ljava/lang/String;)Z"
  ],
  "regExp": [
    "com.example.mymod.client.RegexBox:testPattern(Ljava/lang/String;Ljava/lang/String;)Z"
  ]
}
```

#### 按平台 / 映射 / 模组条件分组（`conditions` + `entries`）

如果同一个 JAR 跨多个加载器或映射（如同时兼容 Fabric intermediary 与 Mojang 映射），可以通过顶层 `conditions` 或 `entries` 数组分别声明条件：

```json
{
  "schemaVersion": 1,
  "entries": [
    {
      "conditions": {
        "loaders": ["neoforge", "forge"],
        "mappings": ["mojang", "srg"],
        "modsLoaded": ["your_mod_id"],
        "modsAbsent": ["some_override_mod"],
        "classesPresent": ["com.example.mymod.client.SearchScreen"]
      },
      "contains": [
        "com.example.mymod.client.SearchScreen:matches(Ljava/lang/String;Ljava/lang/String;)Z"
      ]
    },
    {
      "conditions": {
        "loaders": ["fabric"],
        "mappings": ["intermediary"]
      },
      "contains": [
        "com.example.mymod.client.SearchScreen:matches(Ljava/lang/String;Ljava/lang/String;)Z"
      ]
    }
  ]
}
```

#### 完整字段说明

| 字段 | 类型 | 说明 |
| :--- | :--- | :--- |
| `schemaVersion` | `number` | 建议填写 `1`（可选）。 |
| `conditions` | `object` | 可选，控制当前对象或 `entries[i]` 是否生效，见下表。 |
| `entries` | `object[]` | 可选，包含多组独立 `conditions` 与目标声明的子块。 |
| `contains` | `string[]` | 将目标方法内 `String.contains` / Kotlin `StringsKt.contains` 重写为拼音包含匹配。 |
| `startsWith` | `string[]` | 将目标方法内 `String.startsWith` 重写为拼音前缀匹配。 |
| `equals` | `string[]` | 将目标方法内 `String.equals` 重写为拼音全等匹配。 |
| `regExp`（别名 `regex`） | `string[]` | 将目标方法内 `Pattern.matcher` / `String.matches` 重写为拼音正则匹配。 |
| `suffix` | `string[]` | 将目标方法内构建的 `SuffixArray` 替换为 JECh 拼音搜索树。 |
| `lucene`（别名 `shadowLucene`） | `object[]` | 面向内嵌/Shadowed Lucene 索引的模组（如指南书、百科），支持 `id`、`lucenePackage`、`analyzers`、`queries` 规则。 |
| `removals` | `string[]` | 移除某条已内置的方法目标签名或 `lucene` 规则 `id`（谨慎使用，常用于解决误伤）。 |

> **方法签名写法**：必须为 `完整类名:方法名(JVM参数描述符)返回描述符`（例如 `com.example.Foo$Inner:search(Ljava/lang/String;Ljava/lang/String;)Z`）。内部类使用 `$`，Lambda 使用编译器生成的方法名。

#### `conditions` 可用条件

| 条件键 | 取值示例 | 含义 |
| :--- | :--- | :--- |
| `loaders` | `["fabric", "forge", "neoforge"]` | 命中任一当前加载器即通过。 |
| `mappings` | `["mojang", "intermediary", "srg"]` | 命中任一当前运行环境映射即通过（MC 26.1+ 去混淆 Fabric 为 `"mojang"`；1.16.5–1.21.11 Fabric 为 `"intermediary"`；NeoForge 为 `"mojang"`；Forge 1.16.5–1.20.1 同时匹配 `"mojang"` 与 `"srg"`）。 |
| `modsLoaded` | `["jei"]` | 列表中所有 modId 均已加载时通过。 |
| `modsAbsent` | `["other_mod"]` | 列表中所有 modId 均未加载时通过。 |
| `classesPresent` | `["com.example.SearchWidget"]` | 列表中所有类在已加载 Mod 文件中存在时通过。 |

### 3. 调试与本地覆盖

- **查看加载日志**：启动客户端后在 `latest.log` 中搜索 `[JechCompat]`，可以看到每个被识别的 JSON 文件路径与成功合并的目标数量（格式错误的条目会打印警告并自动跳过，不会影响游戏启动）。
- **快速获取方法签名**：在游戏内打开 JECh 配置界面（或执行 `/jech profile`），运行模组分析即可导出候选搜索方法的完整 JVM 签名。
- **整合包 / 玩家临时追加**：也可直接编辑游戏目录下的 `config/jecharacters-extra.json`（格式与上述一致，首次启动会自动生成模板）。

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
