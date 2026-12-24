/** Stage 11 report DTOs mirroring module-report JSON (Long ids arrive as strings). */

export type ReportParamType = 'STRING' | 'NUMBER' | 'DATE' | 'DATETIME' | 'BOOLEAN'
export type ReportWidgetType = 'METRIC' | 'LINE' | 'BAR' | 'PIE' | 'TABLE'
export type RuleType = 'ALL' | 'SELF' | 'DEPT' | 'CUSTOM'

export interface ReportParamDef {
  name: string
  label: string
  type: ReportParamType
  defaultValue: string | null
  required: boolean
}

export interface ReportFieldDef {
  name: string
  label: string
  type: string
}

export interface DatasetView {
  id: string
  datasetName: string
  description: string | null
  sqlTemplate: string
  params: ReportParamDef[]
  fields: ReportFieldDef[]
  timeoutSeconds: number
  maxRows: number
  cacheSeconds: number
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface DatasetSavePayload {
  datasetName: string
  description?: string | null
  sqlTemplate: string
  params: ReportParamDef[]
  fields: ReportFieldDef[]
  timeoutSeconds?: number
  maxRows?: number
  cacheSeconds?: number
}

export interface DatasetRuleView {
  id: string
  roleId: string
  roleCode: string | null
  roleName: string
  ruleType: RuleType
  rowColumn: string | null
  filterExpr: string | null
  hiddenColumns: string[]
}

export interface DatasetRuleItem {
  roleId: string
  ruleType: RuleType
  rowColumn?: string | null
  filterExpr?: string | null
  hiddenColumns: string[]
}

export interface DatasetDetailView {
  dataset: DatasetView
  rules: DatasetRuleView[]
}

export interface ReportColumnDef {
  name: string
  label: string
  type: string
}

export type ReportRow = Record<string, unknown>

export interface DatasetRunResult {
  dataSource: string
  columns: ReportColumnDef[]
  rows: ReportRow[]
  truncated: boolean
  rowCount: number
  maxRows: number
  durationMs: number
  cached: boolean
}

export interface ReportDatasetQuery {
  page?: number
  size?: number
  keyword?: string
}

export interface DashboardSummary {
  id: string
  dashboardName: string
  description: string | null
  gridCols: number
  status: string
  visibleRoleIds: string[]
  refreshSeconds: number
  cacheSeconds: number
  shareEnabled: boolean
  publishedAt: string | null
  updatedAt: string
  widgetCount: number
}

export interface WidgetView {
  id: string | null
  title: string
  widgetType: ReportWidgetType
  datasetId: string
  datasetName: string | null
  params: Record<string, unknown>
  fieldMap: Record<string, unknown>
  options: Record<string, unknown>
  x: number
  y: number
  w: number
  h: number
}

export interface WidgetSavePayload {
  id?: string | null
  title: string
  widgetType: ReportWidgetType
  datasetId: string
  params: Record<string, unknown>
  fieldMap: Record<string, unknown>
  options: Record<string, unknown>
  x: number
  y: number
  w: number
  h: number
}

export interface DashboardView {
  id: string
  dashboardName: string
  description: string | null
  gridCols: number
  status: string
  visibleRoleIds: string[]
  refreshSeconds: number
  cacheSeconds: number
  shareEnabled: boolean
  shareToken: string | null
  publishedAt: string | null
  createdAt: string
  updatedAt: string
  widgets: WidgetView[]
}

export interface DashboardSavePayload {
  dashboardName: string
  description?: string | null
  gridCols?: number
  visibleRoleIds?: string[]
  refreshSeconds?: number
  cacheSeconds?: number
  widgets?: WidgetSavePayload[]
}

export interface WidgetResult {
  widgetId: string | null
  title: string
  widgetType: ReportWidgetType
  fieldMap: Record<string, unknown>
  options: Record<string, unknown>
  data: DatasetRunResult | null
  error: string | null
}

export interface DashboardPreviewView {
  dashboardId: string | null
  dashboardName: string
  gridCols: number
  refreshSeconds: number
  cacheSeconds: number
  widgets: WidgetView[]
  results: WidgetResult[]
}

export interface ShareResult {
  enabled: boolean
  shareToken: string | null
  sharePath: string | null
}

export interface ReportOptionRole {
  id: string
  code: string
  name: string
}

export interface ReportOptionUser {
  id: string
  name: string
  deptId: string | null
}

export interface ReportOptionDataset {
  id: string
  name: string
}

export interface ReportOptionDashboard {
  id: string
  name: string
  status: string
}

export interface ReportDataSourceInfo {
  active: string
  configured: boolean
  url: string | null
  username: string | null
}

export interface ReportOptions {
  roles: ReportOptionRole[]
  users: ReportOptionUser[]
  datasets: ReportOptionDataset[]
  dashboards: ReportOptionDashboard[]
  dataSource: ReportDataSourceInfo
}

export interface SubscriptionRecipient {
  type: 'USER' | 'ROLE' | 'EMAIL'
  value: string
}

export interface SubscriptionView {
  id: string
  subscriptionName: string
  targetType: 'DASHBOARD' | 'DATASET'
  targetId: string
  targetName: string | null
  cronExpression: string
  recipients: SubscriptionRecipient[]
  channels: string[]
  params: Record<string, unknown>
  enabled: boolean
  jobId: string | null
  nextRunAt: string | null
  lastRunAt: string | null
  lastStatus: string | null
  lastMessage: string | null
  createdAt: string
  updatedAt: string
}

export interface SubscriptionSavePayload {
  subscriptionName: string
  targetType: 'DASHBOARD' | 'DATASET'
  targetId: string
  cronExpression: string
  recipients: SubscriptionRecipient[]
  channels: string[]
  params?: Record<string, unknown>
  enabled?: boolean
}

export interface SubscriptionRunView {
  id: string
  subscriptionId: string
  triggerType: string
  status: string
  title: string
  summary: string | null
  recipientCount: number
  notifiedCount: number
  errorMessage: string | null
  createdAt: string
}

export interface SubscriptionRunResult {
  snapshotId: string | null
  status: string
  message: string
  recipientCount: number
  notifiedCount: number
}

export interface ReportExportPayload {
  targetType: 'DATASET' | 'DASHBOARD'
  targetId: string
  params?: Record<string, unknown>
}
