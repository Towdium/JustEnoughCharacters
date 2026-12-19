# JustEnoughCharacters 数据驱动兼容 API 规范（Spec v1）

本文档定义 **JustEnoughCharacters (JECh) 5.1.0+** 的数据驱动模组兼容声明规范（Schema v1）。

第三方模组只需在自己的 JAR 资源中放置 JSON 声明文件，即可主动告知 JECh 需要增强拼音搜索的方法或内嵌 Lucene 索引，**无需引入任何 JECh 编译依赖，也无需等待 JECh 发版更新**。

---

## 目录

- [1. 支持范围](#1-支持范围)
- [2. 发现方式与加载优先级](#2-发现方式与加载优先级)
- [3. 顶层 JSON 结构参考](#3-顶层-json-结构参考)
- [4. `conditions` 条件规则](#4-conditions-条件规则)
- [5. 方法目标签名格式](#5-方法目标签名格式)
- [6. `lucene`（内嵌 Lucene）规则详解](#6-lucene内嵌-lucene规则详解)
- [7. `removals` 与用户本地覆盖文件](#7-removals-与用户本地覆盖文件)
- [8. 编码、校验与容错行为](#8-编码校验与容错行为)
- [9. 完整示例（Examples）](#9-完整示例examples)
- [10. 调试与验证](#10-调试与验证)

---

## 1. 支持范围

| 加载器 | 支持的 Minecraft 版本 | 对应 JECh 分支 | 方法字节码重写（`contains` 等） | 内嵌 Lucene 规则（`lucene`） |
| :--- | :--- | :--- | :---: | :---: |
| **Fabric** | 1.16.5 / 1.18.2 / 1.19.2 / 1.20.1 | `multiple-version` | 支持 | 仅解析保留（1.21.1+ 生效） |
| **Forge** | 1.16.5 / 1.18.2 / 1.19.2 / 1.20.1 | `multiple-version` | 支持 | 仅解析保留（1.21.1+ 生效） |
| **Fabric** | 1.21.1 – 1.21.8 | `1.21.1` | 支持 | 支持 |
| **NeoForge** | 1.21.1 – 1.21.8 | `1.21.1` | 支持 | 支持 |
| **Fabric** | 1.21.10 / 1.21.11 / 26.1.2 / 26.2 / 26.3 | `1.21.9+` | 支持 | 支持 |
| **NeoForge** | 1.21.10 / 1.21.11 / 26.1.2 / 26.2 / 26.3 | `1.21.9+` | 支持 | 支持 |

---

## 2. 发现方式与加载优先级

### 2.1 四种声明入口（可任意组合使用）

JECh 在类加载 / CoreMod 初始化阶段会自动扫描所有已加载模组 JAR 中的以下位置（同一模组内按路径自动去重）：

1. **标准单文件（推荐）**
   - 路径：`META-INF/jecharacters.json`
2. **标准多文件目录**
   - 路径：`META-INF/jecharacters/**/*.json`
   - 扫描目录内所有 `.json` 文件（支持任意子目录），并按相对路径字典序确定性加载。
3. **加载器元数据显式声明（适合自定义路径或内联对象）**
   - **Fabric (`fabric.mod.json`)**：在 `custom.jecharacters` 字段中支持以下三种值：
     - 单个资源路径字符串（例如 `"compat/jech.json"`）；
     - 资源路径字符串数组（例如 `["compat/jech-a.json", "compat/jech-b.json"]`）；
     - 直接内联的 JSON 对象（格式与独立 JSON 文件完全一致）。
   - **NeoForge (`META-INF/neoforge.mods.toml`) / Forge (`META-INF/mods.toml`)**：在 `[modproperties.<你的modId>]` 区块中声明 `jecharacters`：
     - 单个资源路径字符串（例如 `jecharacters = "compat/jech.json"`）；
     - 资源路径字符串数组（例如 `jecharacters = ["compat/jech-a.json", "compat/jech-b.json"]`）。
   - 路径前导 `/` 会自动标准化去除，均相对于当前模组 JAR 根目录查找。
4. **用户 / 整合包本地覆盖文件**
   - 路径：`<游戏目录>/config/jecharacters-extra.json`
   - 首次启动客户端时若不存在会自动生成空白模板。

### 2.2 合并顺序与去重规则

所有规则按以下确定性顺序合并（后者可补充，也可通过 `removals` 移除前者）：

1. **JECh 内置规则**（`targets.json`）
2. **第三方模组数据驱动声明**（按模组/文件确定性顺序加载）
3. **用户本地配置**（`config/jecharacters-extra.json`，最高优先级）

去重行为：
- 方法目标签名（`contains` / `startsWith` / `equals` / `regExp` / `suffix`）：按完整签名字符串精确去重，重复声明不会重复插桩。
- `lucene` 规则：如果规则包含非空 `id`，按 `id` 去重（先加载的同 `id` 规则保留；若需替换已有规则，先在 `removals` 中移除旧 `id` 再提供新规则或更换新 `id`）。
- 单个 JSON 文档中，先合并顶层字段，再按数组顺序依次合并 `entries` 中的每个子块。

---

## 3. 顶层 JSON 结构参考

JSON 根节点必须是一个 Object（`{ ... }`）。支持以下键（区块名**大小写不敏感**）：

| 字段 | 别名 | 类型 | 必填 | 说明 |
| :--- | :--- | :--- | :---: | :--- |
| `schemaVersion` | — | `number` | 否 | 规范版本号，当前建议填写 `1`。 |
| `conditions` | — | `object` | 否 | 顶层生效条件。若不满足，整个文件（包括其 `entries`）都会被跳过。 |
| `entries` | — | `object[]` | 否 | 条件子块列表。每个子块可独立定义 `conditions` 与任意目标区块。 |
| `contains` | — | `string[]` 或 `SectionObj` | 否 | 将方法内 `String.contains` 与 Kotlin `StringsKt.contains` / `contains$default` 重写为拼音包含匹配。 |
| `startsWith` | — | `string[]` 或 `SectionObj` | 否 | 将方法内 `String.startsWith` 重写为拼音前缀匹配。 |
| `equals` | — | `string[]` 或 `SectionObj` | 否 | 将方法内 `String.equals` 重写为拼音全等匹配。 |
| `regExp` | `regex` | `string[]` 或 `SectionObj` | 否 | 将方法内 `Pattern.matcher` 与 `String.matches` 重写为拼音正则匹配。 |
| `suffix` | — | `string[]` 或 `SectionObj` | 否 | 将方法内构造的原版 `SuffixArray` 替换为 JECh 拼音搜索树。 |
| `lucene` | `shadowLucene` | `LuceneRule[]` 或 `SectionObj` | 否 | 为内嵌/Shaded Lucene 索引注入拼音分词器与查询增强（MC 1.21.1+ 生效）。 |
| `removals` | — | `string[]` 或 `SectionObj` | 否 | 移除已声明的方法目标签名或 `lucene` 规则 `id`。 |

### 区块值的两种写法

上述所有目标区块与 `removals` 均支持以下两种写法：

1. **平铺数组（推荐，简洁明了）**：
   ```json
   "contains": [
     "com.example.mymod.SearchScreen:matches(Ljava/lang/String;Ljava/lang/String;)Z"
   ]
   ```
2. **兼容内置/本地模板的分段对象（`SectionObj`）**：
   ```json
   "contains": {
     "default": [],
     "additional": [
       "com.example.mymod.SearchScreen:matches(Ljava/lang/String;Ljava/lang/String;)Z"
     ]
   }
   ```
   合并器会自动提取 `default` 与 `additional` 两个数组中的所有元素。

> 未知的顶层键（例如 `$schema`、`_comment`）会被安全忽略，可用于存放文档注释。

---

## 4. `conditions` 条件规则

`conditions` 可出现在文档顶层，也可出现在 `entries[i]` 中。对象内所有非空条件之间为 **逻辑与（AND）** 关系；省略 `conditions` 表示无条件生效。

| 条件键 | 类型 | 匹配逻辑 | 说明 |
| :--- | :--- | :--- | :--- |
| `loaders` | `string[]` | **任一命中（OR）** | 大小写不敏感匹配当前加载器：`"fabric"`、`"forge"`、`"neoforge"`。 |
| `modsLoaded` | `string[]` | **全部命中（AND）** | 列出的所有 `modId` 必须均已加载。 |
| `modsAbsent` | `string[]` | **全部未加载（AND NOT）** | 列出的所有 `modId` 必须均未加载。 |
| `classesPresent` | `string[]` | **全部存在（AND）** | 点分完整类名（如 `"com.example.Foo"`），列出的所有类必须在已加载模组或类路径中存在对应 `.class` 资源（无需触发类加载）。 |

### 多平台与参数类型提示

- 如果目标方法的参数和返回值都是 Java 标准类型或你自己模组的类（如 `(Ljava/lang/String;Ljava/lang/String;)Z`），在 Fabric / Forge / NeoForge 以及所有 Minecraft 版本中签名完全一致，**无需写任何条件**，直接放在顶层即可。
- 如果某个目标方法的参数直接包含 Minecraft 类（例如 `ItemStack`），并且同一个 JAR 需要同时兼容混淆环境（如 Fabric 1.21.1 的 `Lnet/minecraft/class_1799;`）与反混淆/Mojang 映射环境（`Lnet/minecraft/world/item/ItemStack;`）：
  - **推荐做法**：直接把两条签名都写进同一个数组里，或按 `loaders` 分成两个 `entries`。JECh 在类转换时只匹配实际存在的方法描述符，未命中的签名会零开销忽略。

---

## 5. 方法目标签名格式

每条方法目标必须是符合以下结构的字符串：

```text
<完整类名>:<方法名>(<JVM参数描述符>)<JVM返回描述符>
```

### 校验规则

合并器会执行以下格式校验，不合法的条目会打印警告并跳过：
- 必须包含 `:`，且类名与方法名均非空；
- 冒号之后必须包含 `(` 和 `)`，且 `)` 之后必须存在非空返回类型描述符；
- 前后空白会自动 `trim()`。

### JVM 描述符速查

| Java 类型 | JVM 描述符 |
| :--- | :--- |
| `void` | `V` |
| `boolean` / `byte` / `char` / `short` | `Z` / `B` / `C` / `S` |
| `int` / `long` / `float` / `double` | `I` / `J` / `F` / `D` |
| 引用类型（如 `String`） | `Ljava/lang/String;`（注意以 `/` 分隔包名，末尾带 `;`） |
| 数组（如 `String[]`、`int[][]`） | `[Ljava/lang/String;`、`[[I` |

### 常见特殊写法

- **内部类 / 匿名内部类**：使用 `$` 连接，如 `com.example.Screen$EntryList`、`com.example.Screen$1`。
- **构造器 / 静态初始化块**：方法名写 `<init>` 或 `<clinit>`。
- **Java Lambda 表达式**：Lambda 会被编译成宿主机类的私有合成方法，如 `com.example.Screen:lambda$refreshList$0(Ljava/lang/String;Lcom/example/Entry;)Z`。可用 `javap -p -s YourClass.class` 或 JECh 游戏内分析器直接查看准确签名。
- **Kotlin 代码**：`contains` 区块原生支持拦截 `kotlin.text.StringsKt.contains` 与 `StringsKt.contains$default`（忽略大小写参数等），只需填写调用方方法签名即可。

---

## 6. `lucene`（内嵌 Lucene）规则详解

> 适用于 **MC 1.21.1 – 26.3**（`1.21.1` 与 `1.21.9+` 分支）。适合将 Apache Lucene Shade/重定位到自有包名下的模组（如指南书、文档系统、百科界面）。

`lucene`（别名 `shadowLucene`）数组中的每个元素为一条 `LuceneRule` 对象，至少需要包含一个合法的 `analyzers` 或 `queries` 项：

```json
{
  "id": "my_guidebook",
  "lucenePackage": "com.example.guide.shaded.lucene",
  "analyzers": [ ... ],
  "queries": [ ... ]
}
```

### 6.1 `LuceneRule` 顶层字段

| 字段 | 类型 | 必填 | 默认值 | 说明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `string` | 否（强烈推荐） | `""` | 规则唯一标识，用于去重以及供 `removals` 精确禁用整条规则。 |
| `lucenePackage` | `string` | 否 | `"org.apache.lucene"` | 重定位后的 Lucene 根包名（点分格式）。 |
| `analyzers` | `AnalyzerRule[]` | 二选一至少其一 | `[]` | 分词器 Hook 列表，在建立索引或查询分词时注入拼音索引能力。 |
| `queries` | `QueryRule[]` | 二选一至少其一 | `[]` | 查询构建 Hook 列表，为 Lucene `Query` 补充拼音前缀/子串查询分支。 |

### 6.2 `AnalyzerRule` 字段

| 字段 | 类型 | 适用 `mode` | 默认值 | 说明 |
| :--- | :--- | :--- | :--- | :--- |
| `target` | `string` | 全部（**必填**） | — | 要插桩的方法完整签名。 |
| `mode` | `string` | 全部 | `"wrapReturn"` | 可选 `"wrapReturn"`（包装方法返回的 `Analyzer`）或 `"setStaticField"`（进入目标方法前替换静态字段中的 `Analyzer`）。 |
| `fieldArgIndex` | `number` | `wrapReturn` | `-1` | 方法中 `String fieldName` 参数对应的 **JVM 局部变量槽位索引**（实例方法 `this` 占 `0`，第一个参数为 `1`；静态方法第一个参数为 `0`；`-1` 表示不传字段名）。 |
| `fieldSuffixes` | `string[]` | `wrapReturn` | — | 仅当 `fieldName` 以列表任一后缀结尾时才包装（例如 `["_cn", "_zh"]`）。优先于 `fieldNames`。 |
| `fieldNames` | `string[]` | `wrapReturn` | — | 仅当 `fieldName` 精确等于列表任一项时才包装（仅在未指定 `fieldSuffixes` 时生效）。 |
| `fieldOwner` | `string` | `setStaticField` | `""` | 持有静态 `Analyzer` 字段的类名（点分或 `/` 分隔均可）。 |
| `fieldName` | `string` | `setStaticField` | `""` | 静态字段名。 |
| `fieldDesc` | `string` | `setStaticField` | `""` | 静态字段的 JVM 描述符（如 `"Lorg/apache/lucene/analysis/Analyzer;"`）。 |

### 6.3 `QueryRule` 字段

| 字段 | 类型 | 适用 `mode` | 默认值 | 说明 |
| :--- | :--- | :--- | :--- | :--- |
| `target` | `string` | 全部（**必填**） | — | 要插桩的方法完整签名。 |
| `mode` | `string` | 全部 | `"wrapReturn"` | 可选 `"wrapReturn"`（包装方法返回的 `Query`）或 `"wrapCall"`（在目标方法内部拦截某次调用并包装其返回的 `Query`）。 |
| `callOwner` | `string` | `wrapCall` | `""` | 被拦截方法调用的所属类名（点分或 `/` 分隔均可）。 |
| `callName` | `string` | `wrapCall` | `""` | 被拦截的方法名（例如 `"parse"`）。 |
| `callDesc` | `string` | `wrapCall` | `""` | 被拦截方法的 JVM 描述符。 |
| `queryArgIndex` | `number` | 全部 | `0` | 原始 `String` 搜索词在目标方法中的 **JVM 局部变量槽位索引**（注意：实例方法第 1 个参数通常是 `1`，静态方法第 1 个参数是 `0`；遇到 `long`/`double` 参数占 2 个槽位）。 |
| `analyzerArgIndex` | `number` | 全部 | `-1` | 目标方法中 `Analyzer` 参数的局部变量槽位索引（`-1` 表示 `null`）。 |
| `languagesArgIndex` | `number` | 全部 | `-1` | 目标方法中 `Collection<String>` 语言列表参数的局部变量槽位索引（`-1` 表示 `null`）；配合 `fields` 中的 `{lang}` 占位符使用。 |
| `fields` | `FieldSpec[]` | 全部 | `[]` | 要参与拼音查询增强的索引字段列表，每项为 `{ "name": "<字段名>", "boost": 1.0 }`（`boost` 省略时默认 `1.0`；支持 `{lang}` 模板）。 |
| `allowPrefix` | `boolean` | 全部 | `true` | 是否允许拼音前缀匹配。 |

---

## 7. `removals` 与用户本地覆盖文件

### 7.1 `removals`

`removals` 用于移除 JECh 内置规则（或先加载的其他规则）中的特定目标：
- 传入**完整方法签名**：从 `contains` / `startsWith` / `equals` / `regExp` / `suffix` 及 `lucene` 子项中禁用该目标方法。
- 传入 **`lucene` 规则 `id`**：禁用整条对应的 Lucene 规则。

> 当第三方模组（而非用户本地 `jecharacters-extra.json`）声明 `removals` 时，JECh 会在日志中明确记录：
> `[JechCompat] Mod '<modId>' (<source>) requested removal of target: <target>`，方便整合包作者排查冲突。

### 7.2 整合包 / 玩家本地文件 `config/jecharacters-extra.json`

该文件位于游戏配置目录 `config/jecharacters-extra.json`，支持本文档中的所有区块与 `removals`（平铺数组或 `{ "additional": [...] }` 均可）。首次启动时 JECh 会自动生成以下模板：

```json
{
  "removals": [],
  "contains": { "additional": [] },
  "equals": { "additional": [] },
  "suffix": { "additional": [] },
  "regExp": { "additional": [] },
  "startsWith": { "additional": [] },
  "lucene": { "additional": [] }
}
```

---

## 8. 编码、校验与容错行为

- **字符编码**：必须使用 **UTF-8**（如果文件带有 UTF-8 BOM `\uFEFF`，解析器会自动剥离）。
- **零崩溃降级**：
  - JSON 语法错误、根节点不是 JSON Object、声明的资源路径不存在时，JECh 会输出 `[JechCompat]` 警告日志并跳过该文件，**绝不会导致 Minecraft 启动崩溃**。
  - 单条方法目标格式错误或单条 `lucene` 规则缺少有效 `analyzers`/`queries` 时，仅跳过该错误条目，同文件中其他合法条目依然正常生效。

---

## 9. 完整示例（Examples）

### Example 1：最小单文件（最常见场景）

放置路径：`src/main/resources/META-INF/jecharacters.json`

```json
{
  "schemaVersion": 1,
  "contains": [
    "com.example.mymod.client.SearchScreen:matchesFilter(Ljava/lang/String;Ljava/lang/String;)Z",
    "com.example.mymod.client.SearchScreen:lambda$refreshList$0(Ljava/lang/String;Lcom/example/mymod/Entry;)Z"
  ],
  "startsWith": [
    "com.example.mymod.client.QuickBar:matchesPrefix(Ljava/lang/String;Ljava/lang/String;)Z"
  ],
  "equals": [
    "com.example.mymod.client.ExactMatcher:isExactName(Ljava/lang/String;Ljava/lang/String;)Z"
  ],
  "regExp": [
    "com.example.mymod.client.RegexSearchBox:matchesPattern(Ljava/lang/String;Ljava/lang/String;)Z"
  ],
  "suffix": [
    "com.example.mymod.client.CatalogIndex:rebuildSearchTree()V"
  ]
}
```

---

### Example 2：按模块拆分为多文件目录

放置目录：`src/main/resources/META-INF/jecharacters/`

```text
META-INF/
└── jecharacters/
    ├── 01-core-screens.json
    └── compat/
        └── 02-addon-integration.json
```

`META-INF/jecharacters/01-core-screens.json`：

```json
{
  "schemaVersion": 1,
  "contains": [
    "com.example.mymod.client.StorageTerminalScreen:filterItem(Ljava/lang/String;Ljava/lang/String;)Z"
  ]
}
```

`META-INF/jecharacters/compat/02-addon-integration.json`：

```json
{
  "schemaVersion": 1,
  "conditions": {
    "modsLoaded": ["jei"]
  },
  "contains": [
    "com.example.mymod.compat.jei.MyJeiPlugin:matchesCategory(Ljava/lang/String;Ljava/lang/String;)Z"
  ]
}
```

---

### Example 3：通过加载器元数据声明

#### 3A. Fabric (`fabric.mod.json`) — 路径字符串 / 路径数组

```json
{
  "schemaVersion": 1,
  "id": "mymod",
  "version": "1.0.0",
  "custom": {
    "jecharacters": [
      "compat/jech-common.json",
      "compat/jech-fabric.json"
    ]
  }
}
```

#### 3B. Fabric (`fabric.mod.json`) — 直接内联 JSON 对象（连额外文件都不用建）

```json
{
  "schemaVersion": 1,
  "id": "mymod",
  "version": "1.0.0",
  "custom": {
    "jecharacters": {
      "schemaVersion": 1,
      "contains": [
        "com.example.mymod.client.SearchScreen:matches(Ljava/lang/String;Ljava/lang/String;)Z"
      ]
    }
  }
}
```

#### 3C. NeoForge (`META-INF/neoforge.mods.toml`) / Forge (`META-INF/mods.toml`)

```toml
[[mods]]
modId = "mymod"
version = "1.0.0"

[modproperties.mymod]
jecharacters = "compat/jech.json"
# 或声明多个文件：
# jecharacters = ["compat/jech-common.json", "compat/jech-forge.json"]
```

---

### Example 4：跨加载器、联动模组与类探测条件分组（`entries` + `conditions`）

放置路径：`META-INF/jecharacters.json`

```json
{
  "schemaVersion": 1,
  "contains": [
    "com.example.mymod.common.SearchHelper:containsText(Ljava/lang/String;Ljava/lang/String;)Z"
  ],
  "entries": [
    {
      "conditions": {
        "loaders": ["neoforge", "forge"],
        "classesPresent": ["com.example.mymod.platform.ForgeSearchBridge"]
      },
      "contains": [
        "com.example.mymod.platform.ForgeSearchBridge:filterStack(Lnet/minecraft/world/item/ItemStack;Ljava/lang/String;)Z"
      ]
    },
    {
      "conditions": {
        "loaders": ["fabric"]
      },
      "contains": [
        "com.example.mymod.platform.FabricSearchBridge:filterStack(Lnet/minecraft/world/item/ItemStack;Ljava/lang/String;)Z",
        "com.example.mymod.platform.FabricSearchBridge:filterStack(Lnet/minecraft/class_1799;Ljava/lang/String;)Z"
      ]
    },
    {
      "conditions": {
        "modsLoaded": ["emi"],
        "modsAbsent": ["some_legacy_override"]
      },
      "startsWith": [
        "com.example.mymod.compat.emi.EmiFilter:matchesPrefix(Ljava/lang/String;Ljava/lang/String;)Z"
      ]
    }
  ]
}
```

---

### Example 5：内嵌 / Shaded Lucene 搜索引擎（MC 1.21.1+）

以下示例同时展示了两种常见架构：
1. **`wrapReturn` 模式**（类似 GuideME：通过工厂方法返回按字段/语言区分的 `Analyzer`，以及独立 `parse(...)` 返回 `Query`）；
2. **`setStaticField` + `wrapCall` 模式**（类似 Ars Nouveau：将 `Analyzer` 保存在静态字段中，并在搜索方法内调用 `MultiFieldQueryParser.parse`）。

```json
{
  "schemaVersion": 1,
  "lucene": [
    {
      "id": "my_guidebook",
      "lucenePackage": "com.example.guide.shaded.lucene",
      "analyzers": [
        {
          "mode": "wrapReturn",
          "target": "com.example.guide.search.LangAnalyzerWrapper:getWrappedAnalyzer(Ljava/lang/String;)Lcom/example/guide/shaded/lucene/analysis/Analyzer;",
          "fieldArgIndex": 1,
          "fieldSuffixes": ["_cn", "_zh"]
        }
      ],
      "queries": [
        {
          "mode": "wrapReturn",
          "target": "com.example.guide.search.GuideQueryParser:parse(Ljava/lang/String;Lcom/example/guide/shaded/lucene/analysis/Analyzer;Ljava/util/Collection;)Lcom/example/guide/shaded/lucene/search/Query;",
          "queryArgIndex": 0,
          "analyzerArgIndex": 1,
          "languagesArgIndex": 2,
          "fields": [
            { "name": "page_title_{lang}", "boost": 1.2 },
            { "name": "page_text_{lang}", "boost": 1.0 }
          ],
          "allowPrefix": true
        }
      ]
    },
    {
      "id": "my_codex",
      "lucenePackage": "com.example.codex.shaded.lucene",
      "analyzers": [
        {
          "mode": "setStaticField",
          "target": "com.example.codex.search.CodexSearch:initIndex()V",
          "fieldOwner": "com.example.codex.search.CodexSearch",
          "fieldName": "cjkAnalyzer",
          "fieldDesc": "Lcom/example/codex/shaded/lucene/analysis/Analyzer;"
        }
      ],
      "queries": [
        {
          "mode": "wrapCall",
          "target": "com.example.codex.search.CodexSearch:search(Ljava/lang/String;)Ljava/util/List;",
          "callOwner": "com.example.codex.shaded.lucene.queryparser.classic.MultiFieldQueryParser",
          "callName": "parse",
          "callDesc": "(Ljava/lang/String;)Lcom/example/codex/shaded/lucene/search/Query;",
          "queryArgIndex": 0,
          "fields": [
            { "name": "titleCjk", "boost": 4.0 },
            { "name": "tagsCjk", "boost": 2.0 }
          ],
          "allowPrefix": true
        }
      ]
    }
  ]
}
```

---

### Example 6：使用 `removals` 排除误伤 & 整合包本地覆盖

当某个内置规则在新版模组中被重构或误伤了非搜索逻辑，可通过 `removals` 禁用旧签名并补充新签名（既可用于模组 JAR 的 `META-INF/jecharacters.json`，也可用于玩家的 `config/jecharacters-extra.json`）：

```json
{
  "schemaVersion": 1,
  "removals": [
    "com.example.mymod.client.OldScreen:legacyMatch(Ljava/lang/String;Ljava/lang/String;)Z",
    "old_lucene_rule_id"
  ],
  "contains": [
    "com.example.mymod.client.NewScreen:searchEntry(Ljava/lang/String;Ljava/lang/String;)Z"
  ]
}
```

---

## 10. 调试与验证

1. **查看加载日志**
   启动客户端后在 `logs/latest.log` 中搜索 `[JechCompat]`：
   ```text
   [JechCompat] Loaded META-INF/jecharacters.json (mod 'mymod'): +2 method targets, +0 lucene rules, +0 removals
   ```
   若没有输出，请检查：
   - 文件是否已正确打包进最终 JAR 的 `META-INF/jecharacters.json`；
   - `conditions` 是否满足当前运行环境；
   - `latest.log` 中是否存在 `[JechCompat]` 警告（例如 JSON 语法错误或方法签名缺失返回类型描述符）。
2. **获取准确的方法签名**
   - 命令行：对编译产物运行 `javap -p -s path/to/YourClass.class`，直接复制方法名与 JVM 描述符；
   - 游戏内：在 JECh 配置界面（OreUI → 常规与工具 → 运行模组分析）或执行 `/jech profile`，可扫描并导出模组内候选字符串搜索方法的完整签名。
3. **验证匹配效果**
   - 在游戏内将语言切换为中文（或带有中文名称的条目），在目标搜索框输入全拼（如 `zuanshijian`）、首字母（`zsj`）或双拼进行验证；
   - 如需确认匹配调用是否触发，可在 JECh 配置中临时开启 `EnableVerbose` 查看详细匹配日志。
