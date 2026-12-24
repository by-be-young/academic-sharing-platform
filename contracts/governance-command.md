# 管理端与 ETL merge 内部治理命令 v1

C2-07 本地联调使用同机标准输入输出，单次一行 UTF-8 JSON。管理端检查权限与作用域，传入 mode、item、change。inspect 返回影响清单及含版本的摘要。apply 另传 actor、trace、key、previewId、expected。执行在 merge 事务内重算，核对当前摘要与预览、写后状态与预计值。成功返回 impact、auditId 和 difference=0，冲突 code=40901，依赖不可用 50301。相同执行键和预览重试返回原回执。管理端用回执更新队列投影。

治理对象为 output。merge 指向同类型主成果，correct 读取治理项 decision_note 中 approved=true、outputId、version、patch.title，restore 读取原动作编号 actionId。补丁由独立审批流程写入，HTTP 原因字段不得提供补丁。仅保存脱敏摘要到公开审计，私有动作记录保留恢复所需值。检索影响为需异步更新的公开成果数量。
