# JECh Self-Service Compat Probe (1.21.1)

面向玩家的极简自助兼容探测与自动开 PR 闭环：

```
用户提交 Issue
  -> compat-probe.yml 拉取模组 + 静态 ASM 扫描 + 构建探针 .jar
  -> 发布到滚动预发布 Release (probe-builds)，Bot 回复 3 步极简卡片 + 免登录 .jar 直链
  -> 用户丢进 mods/ 进游戏打开搜索框打拼音 -> 关闭界面
  -> 聊天栏自动弹出 [✔ 拼音有效 · 一键上传] / [✖ 仍未生效 · 上传排查]
  -> 探针使用 gzip+Base64 防审查编码，自动多点容灾上传 (paste.rs -> dpaste.org -> mclo.gs)
  -> 自动复制链接到剪贴板并给出 [🔗 打开 Issue 粘贴回复] 按钮
  -> 用户粘贴链接回复 Issue -> compat-settle.yml 自动拉取报告、回写 generate.yaml、全量构建校验、开启待审查 PR
```

## 抗误伤与容灾设计

- **多点上传容灾 (`ProbeUploader`)**：默认依次尝试 `paste.rs` -> `dpaste.org` -> `mclo.gs`，全不可用时自动降级到本地 `jech-probe/latest-summary.md` 并给出可点击文件路径。
- **防屏蔽词/IP 误脱敏 (`ProbePayloadCodec`)**：报告采用可读头 + `JECH_PROBE_B64_START`..`END`（gzip + Base64）封包，即使走 `mclo.gs` 也不会被其敏感词/IP 替换规则破坏 JSON。
- **运行期自愈（Self-Healing）**：任意候选目标在 `active` 模式下若抛出异常，自动静默降级回 `observe`（纯原版语义），不会导致崩溃。
- **零指令默认体验**：普通玩家无需输入任何命令；输入 `/jechprobe` 可重新弹出上传按钮，高级调试功能保留在 `/jechprobe debug <status|export|start|stop|mode|toggle>`。
