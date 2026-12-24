# Stage 9 UI smoke summary

RID 1IJGQT · 30/30 checks

PASS 表单定义页可达并展示 V9 表单定义（请假 / 全类型 / 版本）
PASS 设计器拖拽字段到画布生成 schema 字段（HTML5 drag/drop）
PASS 设计器属性面板编辑 label 并同步 JSON 预览
PASS 设计器保存并发布 v1 → 列表出现 ACTIVE，schema 含拖拽字段与编辑后的 label
PASS API 回读发布后的 schema 字段 label=请假事由
PASS 新建版本打开设计器并回填已有 schema 字段
PASS 设计器发布新版本 v2：旧 v1 归档、v2 ACTIVE 且 label=请假事由 v2
PASS 按 schema 渲染 13 种字段类型（文本/多行/数字/日期/区间/字典下拉/单选/多选/子表/附件/级联/开关/说明）
PASS 表单默认值：DATE 字段 defaultValue 自动回填（2026-05-01 / 2026-05-03）
PASS 联动显隐：初始隐藏病假说明，选择“病假”后显示（且必填）
PASS 联动反向：切回“事假”后病假说明再次隐藏
PASS 提交非法值 → 前后端同样报错：UI 摘要文本 == 后端 400 message
PASS 前端校验失败时未发起请求/未生成实例（parity 实例 0 条）
PASS 请假表单绑定流程发起成功（wf_instance.formKey/formVersion=1 记录）
PASS $form.days=5>3 条件命中 longLeave；详情返回 formSchema
PASS 发起弹窗：流程实例详情按记录 version schema 只读渲染表单（含 请假类型=事假、天数=5）
PASS 待办详情显示绑定表单（只读渲染，含请假字段），并可操作
PASS settings.taskEditable=true 且待办本人：显示“编辑表单”按钮
PASS 待办页面编辑表单：保存后编辑器关闭且只读表单刷新为 4 天
PASS 审批中改表单已持久化：wf_instance.form_data.days=4 且 form_instance.field days 同步
PASS 待办审批通过 → 实例 APPROVED（任务 APPROVED，end 节点自动完成）
PASS 表单实例页可达（V9 菜单与权限接入）
PASS 表单实例列表按 formKey 过滤能看到 UI 发起的实例
PASS 表单实例详情按记录版本只读渲染（请假字段 / 事假 / 4 天）
PASS 冗余列/可索引字段筛选：fieldKey=days eq 4 + formKey 过滤 → 精确 1 条（UI 筛选）
PASS 版本表单的旧/新实例均在列表中
PASS 旧实例仍按旧版本渲染：详情显示“请假天数 V1”，不出现“请假天数 V2”
PASS 新实例按新版本渲染：显示“请假天数 V2”与新增字段“扩展信息”
PASS 全程 0 个页面 JS 异常（pageerror）
PASS 全程 0 个 5xx 响应
