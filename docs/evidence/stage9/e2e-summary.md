# Stage 9 API E2E summary

RID 1I9P5M · 76/76 checks

PASS [setup] form:* 7 个权限码可查询（V4 5 + V9 2）
PASS [setup] workflow:task:editform 由 V9 新增并可查询
PASS [setup] E2E 角色获得全部 form:* + workflow:* 权限
PASS [setup] 创建并登录审批人 / 发起人用户
PASS [setup] 真实 MySQL Flyway V9 success=1
PASS [setup] 权限总数 128（125+3）/ 有效菜单 134（131+3）
PASS [setup] 新表 form_instance / form_instance_field 存在
PASS [setup] wf_instance 新增 form_key/form_version/form_instance_id 列
PASS [setup] 新权限 3 个已授予 SUPER_ADMIN(role1)
PASS [setup] 字典助手字段: options 可用（PERSONAL/SICK）
PASS [1] schema 定义包含 13 种字段类型（文本/数字/日期/日期区间/下拉字典/单选/多选/子表/附件/级联/开关/说明）
PASS [1] layout_json 栅格/分组/跨列返回
PASS [1] validators 跨字段 + linkage 规则随 schema 返回
PASS [1] 全字段类型合法提交 → 发起成功 RUNNING，wf_instance 记录 form_key/form_version/form_instance_id
PASS [1] 实例详情返回记录版本 schema + layout，字段与渲染数据完整
PASS [1] $form.days 条件命中：days=3 → 默认边 shortLeave；days=5 → longLeave（见 item 3）
PASS [1] 必填校验：空提交 → 400 且消息按字段顺序聚合
PASS [1] 长度/数值范围/跨字段/字典选项校验同时命中并按 schema 顺序输出
PASS [1] 非法提交被拒后不产生实例/表单实例（事务回滚）
PASS [1] 联动显隐：PERSONAL 隐藏 sickNote → 传入值被丢弃且不参与校验
PASS [1] 联动禁用/启用：PERSONAL 时 legacyCode 启用 → maxLength 2 生效（旧编码长度不能超过2个字符）
PASS [1] 联动必填：SICK 时 sickNote 变为必填 → 缺少时报错
PASS [1] 联动选项变化：SICK 时子类型选项变为 C/D → 旧选项 A 被拒
PASS [1] 联动禁用：SICK 时 legacyCode 禁用 → 跳过其 maxLength 校验，提交成功
PASS [2] 后端非法值 → HTTP 400 + 标准 Result（code=400, message 含 表单校验失败）
PASS [2] 非法提交未创建流程实例
PASS [2] 前端 FormRenderer.validate 使用同一文案（UI smoke 断言摘要文本 == parityMessage）
PASS [3] 请假表单发起：wf_instance.form_key=表单 key、form_version=1、form_instance_id 非空
PASS [3] 条件 $form.days>3 命中 longLeave；FORM_FIELD 审批人从表单 approverId 解析
PASS [3] 审批详情返回 formSchema（请假的字段/校验/联动/布局）+ formLayout
PASS [3] 审批通过 → 实例 APPROVED（节点 end 自动结束）
PASS [3] 表单实例详情：按记录版本返回 schema + data（含 days=5 / approverId）
PASS [3] 条件未命中 → 默认边 shortLeave；USER 审批人 approverId；节点仍带表单 schema
PASS [3] 发起时按 form_version schema 校验；非法数据 400 且未写 wf_instance/form_instance
PASS [3] 修正后同一 businessKey 可成功发起（无残留幂等阻断）
PASS [3] Stage 8 兼容：不带 formKey 仍可发起（formKey/formVersion/formSchema 为 null，formData 原样保留）
PASS [4] 同 formKey 新建并发布 v2 → v2 ACTIVE，v1 自动归档 ARCHIVED
PASS [4] 同 formKey 仅 1 个 ACTIVE
PASS [4] 旧表单实例仍返回 formVersion=1 与旧 schema（请假天数 V1 / 无 extra，layout=V1 分组）
PASS [4] 旧流程实例详情仍返回记录的 formVersion=1 + 旧 formSchema/formLayout
PASS [4] 归档 v1 定义本身仍可读取（旧 schema 保留，不物理删除）
PASS [4] 新版本发起：缺少 v2 新增必填字段 extra → 400 扩展信息不能为空
PASS [4] 新版本发起成功 → formVersion=2，新实例 schema 为 V2（含 3 字段）
PASS [4] 新版本应用新校验（max 5）→ 请假天数 V2不能大于5
PASS [4] 旧实例已索引字段值未被新版本发布改写（days 仍 2）
PASS [5] 表单实例已写入（含多条不同字段值）
PASS [5] form_instance_field 冗余列写入：NUMBER→value_number、TEXT→value_text、DATE→value_date
PASS [5] 数值字段区间筛选 days between 4..6 → 精确返回 2 条长假日实例
PASS [5] 选项字段 eq 筛选 leaveType=SICK → 仅病假实例（含 FLOW-SHORT 与 LINK-SICK-OK）
PASS [5] 日期字段 eq 筛选 startDate=2026-06-10 → 仅短假实例
PASS [5] 日期字段 between 筛选 → 仅 6 月的实例
PASS [5] 列表不返回大字段 data（详情才返回），行含 formName/formKey/formVersion/wfInstanceId
PASS [5] 非 indexed 字段不可筛选 → 400 字段未标记为可索引
PASS [5] 不存在的字段筛选 → 400 表单字段不存在
PASS [5] 数值字段非法筛选值 → 400 必须是数字
PASS [5] 数值字段不支持 like → 400 仅支持 eq/between
PASS [5] mine=true 仅返回本人提交（发起人 6 条；admin 0 条）
PASS [5] 时间范围筛选（created_at）生效，未来时间返回 0
PASS [5] keyword 匹配 businessKey → 返回 1 条
PASS [6] form:instance:list / detail 权限点已在 V9 种子中存在
PASS [6] 仅 form:instance:list 权限：列表可查
PASS [6] 仅 list 权限访问实例详情 → 403
PASS [6] 仅有实例 list 权限创建表单定义 → 403
PASS [6] 未认证访问实例 → 401
PASS [6] 跨租户实例按 id 访问 → 404（tenant_id 谓词 + 拦截器）
PASS [6] 跨租户表单定义按 id 访问 → 404
PASS [6] 跨租户行不出现在本租户列表/统计（total 不变）
PASS [7] 设计器产出的 schema/layout JSON 保存为 DRAFT v1
PASS [7] DRAFT 可修改：字段 label/rules 保存
PASS [7] 设计器保存后发布 v1 → ACTIVE
PASS [7] 基于 v1 新建 v2 并发布 → v2 ACTIVE / 旧 v1 ARCHIVED（同 key 仅 1 ACTIVE）
PASS [7] 拖拽交互本身由 UI smoke 实测（ui-summary.json 中“设计器拖拽字段到画布”检查）；本 API 检查验证其产物可保存/发布新版本
PASS [extra] 表单定义写操作写入审计日志（@AuditLog module=form）
PASS [extra] 定义列表按 formKey/status 过滤，行不含 schema（详情接口才带 schema）
PASS [extra] ACTIVE 定义不可删除（400 仅 DRAFT 可删）
PASS [extra] schema 校验拒绝：可索引文本缺 maxLength → 400
