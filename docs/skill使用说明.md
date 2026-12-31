# Skill 使用说明

本项目在 `.claude/skills/` 下安装了 7 个 skill，都来自 GitHub 仓库 [mattpocock/skills](https://github.com/mattpocock/skills)，版本记录在 [skills-lock.json](../skills-lock.json)。

## 各 skill 的用途

| Skill | 用途 | 什么时候用 | 触发方式 |
|---|---|---|---|
| [grilling](../.claude/skills/grilling/SKILL.md) | 围绕一个方案或想法分轮提问，每个问题附推荐答案，直到所有决策都确认清楚 | 动手之前，想检验方案有没有漏洞 | 自动 / 手动 |
| [grill-with-docs](../.claude/skills/grill-with-docs/SKILL.md) | `grilling` + `domain-modeling`：一边提问，一边把结论写成术语表和 ADR | 设计新功能，并且希望留下文档 | 仅手动 |
| [domain-modeling](../.claude/skills/domain-modeling/SKILL.md) | 统一项目术语，写入 `GLOSSARY.md`；把重要的架构决策记录到 `docs/adr/` | 术语含糊或有冲突，或需要记录一个难以撤回的决策 | 自动 / 手动 |
| [codebase-design](../.claude/skills/codebase-design/SKILL.md) | 提供设计“深模块”（接口小、内部功能多）的统一词汇和原则 | 设计或改进模块接口，或想让代码更容易测试 | 自动 / 手动 |
| [improve-codebase-architecture](../.claude/skills/improve-codebase-architecture/SKILL.md) | 扫描代码，找出值得重构的地方，生成带前后对比图的 HTML 报告；选定一项后再逐步讨论方案 | 想整体检查架构，但不确定从哪里改起 | 仅手动 |
| [tdd](../.claude/skills/tdd/SKILL.md) | 测试驱动开发：先确认测试哪些接口，再按“一个失败的测试 → 最少的实现”循环推进 | 开发功能或修 bug 时想先写测试，或需要集成测试 | 自动 / 手动 |
| [diagnosing-bugs](../.claude/skills/diagnosing-bugs/SKILL.md) | 按固定流程排查问题：稳定复现 → 缩小范围 → 提出假设 → 验证 → 修复并补回归测试 → 清理 | 难以定位的 bug、报错或性能下降 | 自动 / 手动 |

触发方式：

- **自动 / 手动**：Claude 会根据对话内容自行调用，也可以输入 `/<skill 名>` 调用，例如 `/tdd`
- **仅手动**：Claude 不会自行调用，必须输入命令，例如 `/grill-with-docs`

## 怎么选

- 只想把方案想清楚，用 `grilling`；还想留下文档，用 `grill-with-docs`
- 已经知道要改哪个模块，用 `codebase-design`；还不知道该改哪里，用 `improve-codebase-architecture`
- 原因不明的 bug，用 `diagnosing-bugs`；原因已经清楚，想先写测试再修，用 `tdd`
