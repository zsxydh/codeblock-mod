<!--
 * Copyright (C) 2026 zsxydh
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -->

# CodeBlock Mod 项目规则

## 备份仓库使用规则

**⚠️ 严禁从备份仓库（GitHub/Gitee）拉取旧版本代码到本地开发目录。**

- 备份仓库仅用于存档，不作为代码来源
- 本地所有修改应直接在开发目录中进行
- 如需恢复代码，应从本地最新提交或手动备份中恢复
- 违规操作可能导致当前开发进度丢失

## 推送规则

- 每次完成实质性开发后，应执行 `git push` 推送到备份仓库
- 推送前确保 `git add -A` 包含所有需要的文件
- 提交信息应描述本次修改内容

## 分支策略

- `master` 为主开发分支
- 功能分支在完成开发后合并到 master
- 禁止在 master 上直接进行长时间开发
