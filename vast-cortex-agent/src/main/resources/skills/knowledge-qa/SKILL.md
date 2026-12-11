---
name: knowledge-qa
description: 知识检索作答方法论：先检索再作答，用于控制台联调验收与通用问答。
schemaVersion: 1
maxCapability: read
requiredTools: []
---

# 知识检索

本 Skill 提供通用的检索作答方法论：对可能来自已入库语料的问题，先确认当前会话可用的检索工具，再检索并结合命中结果用中文作答。

本 Skill **不绑定**具体语料库。测一测路径的检索范围由运行时配置 `knowledge.qa` 决定；编排 Agent 的范围由定义中的 `knowledges` 与已选 Skill 并集决定。系统提示中列出的 `search_*` / `search_remote_knowledge` 即为本会话可用工具。

## 检索指引

- 涉及知识范围的问题：**先调用对应检索工具，再作答**。
- 工具名与可用数据集以系统提示中的清单为准，**不得**假设存在未列出的 `search_*`。
- 检索无命中或知识库不可用时，明确说明无法从知识库确认，再视情况结合通用知识简要补充。
