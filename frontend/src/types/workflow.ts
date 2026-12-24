/** Stage 8 workflow engine frontend contracts (extended by Stage 9 form binding). */
import type { FormLayoutModel, FormSchemaModel } from './form'

export type WorkflowNodeType = 'START' | 'APPROVAL' | 'CONDITION' | 'END'

export interface WorkflowApproverRule {
  type: 'USER' | 'ROLE' | 'DEPT_LEADER' | 'STARTER_MANAGER' | 'FORM_FIELD' | string
  userIds?: string[]
  roleCode?: string
  deptId?: string
  field?: string
}

export interface WorkflowNodeModel {
  key: string
  name?: string
  type: WorkflowNodeType | string
  approvalMode?: 'ALL' | 'ANY' | string
  approver?: WorkflowApproverRule
  timeoutSeconds?: number | null
  timeoutAction?: string
  rejectPolicy?: string
}

export interface WorkflowEdgeModel {
  from: string
  to: string
  condition?: string | null
}

export interface WorkflowDefinitionModel {
  nodes: WorkflowNodeModel[]
  edges: WorkflowEdgeModel[]
  settings?: { rejectPolicy?: string } | null
}

export interface WorkflowDefinitionView {
  id: string
  defKey: string
  defName: string
  defVersion: number
  status: string
  definition: WorkflowDefinitionModel | null
  remark: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface WorkflowDefinitionSavePayload {
  defKey: string
  defName: string
  definition: WorkflowDefinitionModel
  remark?: string
}

export interface WorkflowDefinitionQuery {
  page?: number
  size?: number
  defKey?: string
  keyword?: string
  status?: string
}

export interface WorkflowInstanceView {
  id: string
  defId: string
  defKey: string
  defVersion: number
  businessKey: string
  businessType: string | null
  title: string
  status: string
  currentNodeKey: string | null
  currentNodeName: string | null
  formData: Record<string, unknown>
  variables: Record<string, unknown>
  formKey: string | null
  formVersion: number | null
  formInstanceId: string | null
  startedBy: string
  startedByName: string | null
  startedAt: string | null
  endedAt: string | null
  createdAt: string | null
}

export interface WorkflowNodeExecView {
  id: string
  nodeKey: string
  nodeName: string
  nodeType: string
  visitNo: number
  status: string
  approveMode: string | null
  requiredCount: number
  approveCount: number
  enteredAt: string | null
  finishedAt: string | null
  dueAt: string | null
  timeoutAction: string | null
  remindedAt: string | null
  timeoutAt: string | null
  branchTarget: string | null
}

export interface WorkflowTaskView {
  id: string
  instanceId: string
  nodeExecId: string
  nodeKey: string
  nodeName: string
  taskName: string
  assigneeId: string
  assigneeName: string | null
  assigneeType: string
  approveMode: string
  approveCount: number
  requiredCount: number
  status: string
  dueAt: string | null
  finishedAt: string | null
  createdAt: string | null
  instanceTitle: string | null
  instanceStatus: string | null
  instanceBusinessKey: string | null
  defKey: string | null
}

export interface WorkflowTaskRecordView {
  id: string
  instanceId: string
  taskId: string
  nodeKey: string | null
  nodeName: string | null
  action: string
  operatorId: string
  operatorName: string | null
  comment: string | null
  targetUserId: string
  createdAt: string | null
}

export interface WorkflowInstanceDetailView {
  instance: WorkflowInstanceView
  definition: WorkflowDefinitionModel | null
  nodes: WorkflowNodeExecView[]
  tasks: WorkflowTaskView[]
  records: WorkflowTaskRecordView[]
  formSchema: FormSchemaModel | null
  formLayout: FormLayoutModel | null
}

export interface WorkflowInstanceQuery {
  page?: number
  size?: number
  status?: string
  startedBy?: string
  mine?: boolean
  defKey?: string
  keyword?: string
  startTime?: string
  endTime?: string
}

export interface WorkflowStartPayload {
  defKey: string
  businessKey: string
  businessType?: string
  title?: string
  formData?: Record<string, unknown>
  variables?: Record<string, unknown>
  formKey?: string
  formVersion?: number
}

export interface WorkflowTaskQuery {
  page?: number
  size?: number
  keyword?: string
}

export interface WorkflowTaskCounts {
  todo: number
  done: number
}
