/** Stage 10 CRM DTOs mirroring the backend module-crm JSON (Long ids arrive as strings). */

export interface CustomerView {
  id: string
  customerNo: string
  customerName: string
  shortName: string | null
  customerType: number | null
  industry: string | null
  customerLevel: string | null
  customerSource: string | null
  phone: string | null
  email: string | null
  website: string | null
  address: string | null
  ownerId: string | null
  ownerName: string | null
  deptId: string | null
  deptName: string | null
  status: number | null
  lastContactAt: string | null
  remark: string | null
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface CustomerDetailView {
  customer: CustomerView
  contacts: ContactView[]
  followUps: FollowUpView[]
  opportunities: OpportunityView[]
  transfers: TransferView[]
}

export interface CustomerOption {
  id: string
  customerNo: string
  customerName: string
  ownerId: string | null
  deptId: string | null
}

export interface CustomerQuery {
  page?: number
  size?: number
  keyword?: string
  ownerId?: string
  deptId?: string
  customerLevel?: string
  customerType?: string | number
  industry?: string
  customerSource?: string
  status?: string | number
  createdStart?: string
  createdEnd?: string
  lastContactStart?: string
  lastContactEnd?: string
  sortBy?: string
  sortOrder?: string
}

export interface CustomerSavePayload {
  customerNo?: string
  customerName: string
  shortName?: string
  customerType?: number | string
  industry?: string
  customerLevel?: string
  customerSource?: string
  phone?: string
  email?: string
  website?: string
  address?: string
  ownerId?: string
  deptId?: string
  status?: number | string
  remark?: string
}

export interface AssignPayload {
  ownerId: string
  deptId?: string
  reason?: string
}

export interface BatchAssignPayload extends AssignPayload {
  ids: string[]
}

export interface BatchFailure {
  id: string
  message: string
}

export interface BatchResult {
  successCount: number
  failures: BatchFailure[]
}

export interface TransferView {
  id: string
  customerId: string
  transferType: 'ASSIGN' | 'TRANSFER' | string
  fromOwnerId: string | null
  fromOwnerName: string | null
  toOwnerId: string | null
  toOwnerName: string | null
  fromDeptId: string | null
  fromDeptName: string | null
  toDeptId: string | null
  toDeptName: string | null
  reason: string | null
  createdBy: string | null
  createdByName: string | null
  createdAt: string
}

export interface ContactView {
  id: string
  customerId: string
  customerName: string | null
  contactName: string
  title: string | null
  mobile: string | null
  email: string | null
  gender: number | null
  isPrimary: number | null
  remark: string | null
  createdAt: string
  updatedAt: string
}

export interface ContactQuery {
  page?: number
  size?: number
  keyword?: string
  customerId?: string
  isPrimary?: string | number
}

export interface ContactSavePayload {
  customerId: string
  contactName: string
  title?: string
  mobile?: string
  email?: string
  gender?: number | string
  isPrimary?: number | string
  remark?: string
}

export interface OpportunityView {
  id: string
  customerId: string
  customerName: string | null
  opportunityNo: string
  opportunityName: string
  ownerId: string | null
  ownerName: string | null
  deptId: string | null
  deptName: string | null
  stage: string
  amount: number
  currency: string
  winRate: number
  expectedCloseAt: string | null
  status: string
  description: string | null
  nextFollowAt: string | null
  discountRate: number | null
  contractNo: string | null
  contractAmount: number | null
  approvalStatus: string | null
  approvalInstanceId: string | null
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface OpportunityDetailView {
  opportunity: OpportunityView
  stageLogs: StageLogView[]
  approvals: ApprovalView[]
  followUps: FollowUpView[]
}

export interface OpportunityQuery {
  page?: number
  size?: number
  keyword?: string
  customerId?: string
  stage?: string
  status?: string
  ownerId?: string
  deptId?: string
  expectedCloseStart?: string
  expectedCloseEnd?: string
  amountMin?: string | number
  amountMax?: string | number
  createdStart?: string
  createdEnd?: string
  sortBy?: string
  sortOrder?: string
}

export interface OpportunitySavePayload {
  customerId: string
  opportunityNo?: string
  opportunityName: string
  ownerId?: string
  stage?: string
  amount?: number | string
  currency?: string
  winRate?: number
  expectedCloseAt?: string
  description?: string
  nextFollowAt?: string
  discountRate?: number | string
  contractNo?: string
  contractAmount?: number | string
}

export interface StageMovePayload {
  stage: string
  remark?: string
  winRate?: number
  expectedCloseAt?: string
}

export interface StageLogView {
  id: string
  opportunityId: string
  fromStage: string | null
  toStage: string
  fromStatus: string | null
  toStatus: string
  remark: string | null
  operatorId: string | null
  operatorName: string | null
  createdAt: string
}

export interface ApprovalView {
  id: string
  opportunityId: string
  instanceId: string
  defKey: string
  formKey: string | null
  businessKey: string
  discountRate: number | null
  contractNo: string | null
  contractAmount: number | null
  status: string
  remark: string | null
  createdBy: string | null
  createdByName: string | null
  createdAt: string
  updatedAt: string
}

export interface ApprovalSubmitPayload {
  defKey: string
  formKey: string
  formVersion?: number
  discountRate?: number | string
  contractNo?: string
  contractAmount?: number | string
  remark?: string
  formData?: Record<string, unknown>
}

export interface BoardFilter {
  keyword?: string
  ownerId?: string
  deptId?: string
  status?: string
  stage?: string
  limitPerStage?: number
}

export interface BoardStageView {
  stage: string
  count: number
  amountSum: number
  items: OpportunityView[]
}

export interface BoardView {
  stages: BoardStageView[]
  totalCount: number
  totalAmount: number
}

export interface FollowUpView {
  id: string
  customerId: string
  customerName: string | null
  contactId: string | null
  contactName: string | null
  opportunityId: string | null
  opportunityName: string | null
  followUserId: string | null
  followUserName: string | null
  followType: string
  content: string
  nextFollowAt: string | null
  result: string | null
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface FollowUpQuery {
  page?: number
  size?: number
  keyword?: string
  customerId?: string
  opportunityId?: string
  followUserId?: string
  followType?: string
  createdStart?: string
  createdEnd?: string
}

export interface FollowUpSavePayload {
  customerId: string
  contactId?: string | null
  opportunityId?: string | null
  followUserId?: string | null
  followType?: string
  content: string
  nextFollowAt?: string
  result?: string
}

export interface JobView {
  id: string
  jobType: 'CUSTOMER_IMPORT' | 'CUSTOMER_EXPORT' | string
  status: 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | string
  fileName: string | null
  resultFileName: string | null
  totalRows: number
  processedRows: number
  successRows: number
  failedRows: number
  progress: number
  errorMessage: string | null
  createdBy: string | null
  createdByName: string | null
  createdAt: string
  updatedAt: string
}

export interface JobQuery {
  page?: number
  size?: number
  jobType?: string
  status?: string
}

export interface ImportErrorView {
  id: string
  jobId: string
  rowNo: number
  fieldName: string | null
  message: string
  rawRow: string | null
  createdAt: string
}

export interface UserOption {
  id: string
  name: string
  deptId: string | null
}

export interface DeptOption {
  id: string
  name: string
  parentId: string | null
}

export interface UserDeptOptions {
  users: UserOption[]
  depts: DeptOption[]
}
