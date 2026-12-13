# JustEnoughCharacters (通用拼音搜索)

> **分支说明**：由于仓库默认分支历史原因，当前 `1.18` 分支已改造为**仓库主页与元信息分支**（专门存放项目介绍、分支导航、Issue 模板与自动扫描入口工作流）。原 Minecraft 1.18 Forge 模组源码已完整备份至 `1.18-archive` 分支。

## 简介

使用 **JustEnoughCharacters (JECh)**，你可以在 Minecraft 原版以及市面上绝大多数模组中使用拼音搜索——包括各类模组手册、物流与存储终端、配置界面、JEI / EMI / REI 等。

- 支持**简体与繁体**中文，支持原文、全拼、首字母缩写及混合组合搜索；
- 支持**全拼、双拼、注音**等多种拼法，并可按需启用或忽略声调；
- 现行新版本基于 PhonIn / PinIn 匹配引擎，通过统一配置（`generate.yaml`）与字节码转换器实现跨 NeoForge / Fabric 模组适配。

## 分支导航

请根据目标 Minecraft 版本或用途切换到对应分支：

| 分支 | 用途 / 对应版本 | 说明 |
| --- | --- | --- |
| `1.21.1` | **MC 1.21.1（NeoForge & Fabric）** | 当前主力维护分支（JECh 5.0.0+，集成 PhonIn 与数据驱动 Lucene 支持） |
| `1.21.9+` | MC 1.21.9+ | 新版本适配分支 |
| `1.21.4` | MC 1.21.4 | 1.21.4 维护分支 |
| `1.20` | MC 1.20.x | 1.20 系列分支 |
| `1.19` / `fabric-1.19` | MC 1.19.x | 1.19 Forge / Fabric 分支 |
| `1.18-archive` / `fabric-1.18` | MC 1.18.x（归档） | 原 `1.18` 分支源码完整归档与 Fabric 1.18 分支 |
| `1.16` / `1.12.0` | 历史版本 | 1.16 / 1.12 历史分支 |
| `compat-harness` | **自动化兼容性测试框架** | 独立维护的 NeoForge & Fabric 无头自动化测试框架、回归套件与可复用 CI 工作流 |

## 模组兼容反馈与自动扫描

如果你发现某个模组的搜索框尚不支持拼音搜索，或现有适配在新版本失效：

1. 请在 Issues 页面选择 **Mod 兼容性适配 / 反馈** 模板（`.github/ISSUE_TEMPLATE/mod-compat.yml`），并附上 Modrinth 或 CurseForge 链接；
2. 提交后，仓库工作流会自动调用 `compat-harness` 分支的扫描脚本，检查 `generate.yaml` 现有签名与自动化测试套件覆盖情况，并自动打标签与回复诊断摘要；
3. 如希望自行排查，可在游戏内执行 `/jech profile` 导出搜索调用栈并提交 PR 至对应 MC 版本分支（如 `1.21.1`）。

## 致谢

- 原作者：Towdium
- 1.16 / 1.18 及后续多版本更新与持续维护：yzl210、vfyjxf、Death-123 以及所有贡献者。
- 拼音数据来源：rime-terra-pinyin（地球拼音）与 pinyin-data。
