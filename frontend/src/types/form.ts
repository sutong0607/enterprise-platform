/** Stage 9 form engine frontend contracts (schema / layout / definitions / instances). */
export type FormFieldType =
  | 'TEXT'
  | 'TEXTAREA'
  | 'NUMBER'
  | 'DATE'
  | 'DATE_RANGE'
  | 'SELECT'
  | 'RADIO'
  | 'MULTI_SELECT'
  | 'SUBTABLE'
  | 'ATTACHMENT'
  | 'CASCADER'
  | 'SWITCH'
  | 'DESCRIPTION'

export interface FormOption {
  label: string
  value: string
}

export interface FormCascaderOption extends FormOption {
  children?: FormCascaderOption[]
}

export interface FormRule {
  type: string
  value?: unknown
  pattern?: string
  message?: string
}

export interface FormFieldProps {
  options?: FormOption[]
  dictType?: string
  placeholder?: string
  description?: string
  columns?: FormFieldSchema[]
  maxRows?: number
  accept?: string
  [key: string]: unknown
}

export interface FormFieldSchema {
  key: string
  label: string
  type: FormFieldType | string
  required?: boolean
  indexed?: boolean
  disabled?: boolean
  defaultValue?: unknown
  props?: FormFieldProps
  rules?: FormRule[]
}

export interface FormValidatorSchema {
  expression: string
  message?: string
  fields?: string[]
}

export interface FormLinkageSchema {
  when: string
  target: string
  visible?: boolean
  disabled?: boolean
  required?: boolean
  options?: FormOption[]
}

export interface FormSettings {
  taskEditable?: boolean
  [key: string]: unknown
}

export interface FormSchemaModel {
  fields: FormFieldSchema[]
  validators?: FormValidatorSchema[]
  linkage?: FormLinkageSchema[]
  settings?: FormSettings
  [key: string]: unknown
}

export interface FormLayoutGroup {
  title?: string
  columns?: number
  fields: string[]
}

export interface FormLayoutModel {
  columns?: number
  groups?: FormLayoutGroup[]
  spans?: Record<string, number>
}

export interface FormDefinitionView {
  id: string
  formKey: string
  formName: string
  formVersion: number
  status: string
  schema: FormSchemaModel | null
  layout: FormLayoutModel | null
  remark: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface FormDefinitionSavePayload {
  formKey: string
  formName: string
  schema: FormSchemaModel
  layout?: FormLayoutModel | null
  remark?: string
}

export interface FormInstanceView {
  id: string
  formKey: string
  formName: string
  formVersion: number
  businessKey: string
  status: string
  wfInstanceId: string | null
  data: Record<string, unknown> | null
  createdBy: string
  createdByName: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface FormInstanceDetailView {
  instance: FormInstanceView
  schema: FormSchemaModel
  layout: FormLayoutModel | null
}

export interface FormInstanceQuery {
  page?: number
  size?: number
  formKey?: string
  businessKey?: string
  status?: string
  mine?: boolean
  keyword?: string
  startTime?: string
  endTime?: string
  fieldKey?: string
  fieldOp?: string
  fieldValue?: string
  fieldValue2?: string
}

export interface FormDefinitionQuery {
  page?: number
  size?: number
  formKey?: string
  keyword?: string
  status?: string
}

/** Designer v-model shape (meta + schema + layout). */
export interface FormDesignerModel {
  formKey: string
  formName: string
  remark: string
  schema: FormSchemaModel
  layout: FormLayoutModel
}
