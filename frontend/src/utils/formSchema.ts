/**
 * Stage 9 form schema utilities.
 *
 * The validation messages + ordering in this file deliberately mirror
 * `FormDataValidator.java` (backend) so a value rejected by the frontend produces the
 * same text as a tampered POST rejected by the server.
 */
import type {
  FormFieldSchema,
  FormLinkageSchema,
  FormOption,
  FormRule,
  FormSchemaModel,
} from '../types/form'

export interface FormFieldState {
  visible: boolean
  disabled: boolean
  required: boolean
  optionsOverride?: FormOption[]
  dictType?: string
}

export interface FormValidationOptions {
  /**
   * Resolve loaded dictionary options (label/value). Returning undefined means the dictionary has
   * not been loaded yet -> dictionary membership is skipped client-side (server stays authoritative).
   */
  dictOptions?: (dictType: string) => FormOption[] | undefined
}

export interface FormValidationResult {
  valid: boolean
  data: Record<string, unknown>
  errors: string[]
  fieldErrors: Record<string, string>
  message: string
}

const SKIP = Symbol('skip')
const REQUIRED_RULE = 'required'

export function cloneJson<T>(value: T): T {
  if (value === null || typeof value !== 'object') return value
  if (Array.isArray(value)) return value.map((item) => cloneJson(item)) as unknown as T
  const out: Record<string, unknown> = {}
  for (const [key, item] of Object.entries(value as Record<string, unknown>)) {
    out[key] = cloneJson(item)
  }
  return out as T
}

export function fieldType(field: FormFieldSchema): string {
  return String(field?.type ?? '').toUpperCase()
}

export function fieldLabel(field: FormFieldSchema): string {
  const label = typeof field?.label === 'string' ? field.label.trim() : ''
  return label || String(field?.key ?? '')
}

export function hasRequiredRule(field: FormFieldSchema): boolean {
  return (field?.rules ?? []).some((rule) => rule?.type === REQUIRED_RULE)
}

export function isEmptyValue(value: unknown): boolean {
  if (value === null || value === undefined) return true
  if (typeof value === 'string') return value.trim().length === 0
  if (Array.isArray(value)) return value.length === 0
  if (typeof value === 'object') return Object.keys(value as object).length === 0
  return false
}

export function allowedRuleTypes(type: string): string[] {
  switch (String(type).toUpperCase()) {
    case 'TEXT':
    case 'TEXTAREA':
      return ['minLength', 'maxLength', 'pattern']
    case 'NUMBER':
      return ['min', 'max']
    case 'DATE':
      return ['minDate', 'maxDate']
    case 'MULTI_SELECT':
      return ['minItems', 'maxItems']
    case 'ATTACHMENT':
      return ['maxFiles']
    default:
      return []
  }
}

export function isOptionType(type: string): boolean {
  return ['SELECT', 'RADIO', 'MULTI_SELECT'].includes(String(type).toUpperCase())
}

export function canIndexField(type: string): boolean {
  return [
    'TEXT',
    'TEXTAREA',
    'NUMBER',
    'DATE',
    'DATE_RANGE',
    'SELECT',
    'RADIO',
    'MULTI_SELECT',
    'CASCADER',
    'SWITCH',
  ].includes(String(type).toUpperCase())
}

// ------------------------------------------------------------------ expression DSL

interface Token {
  kind: 'number' | 'string' | 'bool' | 'null' | 'var' | 'op' | 'lparen' | 'rparen' | 'eof'
  text: string
  value?: unknown
}

function isIdentStart(ch: string): boolean {
  return /[A-Za-z_]/.test(ch) || /\p{L}/u.test(ch)
}

function isIdentPart(ch: string): boolean {
  return /[A-Za-z0-9_]/.test(ch) || /\p{L}/u.test(ch) || /\p{N}/u.test(ch)
}

function tokenize(source: string): Token[] {
  const tokens: Token[] = []
  let i = 0
  const n = source.length
  const fail = (message: string): never => {
    throw new Error(message)
  }
  while (i < n) {
    const c = source[i] as string
    if (/\s/.test(c)) {
      i++
      continue
    }
    if (/[0-9]/.test(c) || (c === '.' && i + 1 < n && /[0-9]/.test(source[i + 1] as string))) {
      const start = i
      while (i < n && /[0-9]/.test(source[i] as string)) i++
      if (i < n && source[i] === '.') {
        i++
        while (i < n && /[0-9]/.test(source[i] as string)) i++
      }
      const text = source.slice(start, i)
      tokens.push({ kind: 'number', text, value: Number(text) })
      continue
    }
    if (c === '"' || c === "'") {
      const quote = c
      let value = ''
      i++
      let closed = false
      while (i < n) {
        const ch = source[i++] as string
        if (ch === '\\' && i < n) {
          const esc = source[i++] as string
          if (esc === 'n') value += '\n'
          else if (esc === 't') value += '\t'
          else if (esc === 'r') value += '\r'
          else value += esc
        } else if (ch === quote) {
          closed = true
          break
        } else {
          value += ch
        }
      }
      if (!closed) fail('字符串缺少结束引号')
      tokens.push({ kind: 'string', text: value, value })
      continue
    }
    if (c === '$') {
      i++
      if (i >= n || !isIdentStart(source[i] as string)) fail('$ 后必须紧跟变量名')
      const start = i
      while (i < n && (isIdentPart(source[i] as string) || source[i] === '.')) i++
      const path = source.slice(start, i)
      if (path.endsWith('.') || path.includes('..')) fail('变量路径格式错误：' + path)
      tokens.push({ kind: 'var', text: path })
      continue
    }
    if (isIdentStart(c)) {
      const start = i
      while (i < n && isIdentPart(source[i] as string)) i++
      const word = source.slice(start, i)
      if (word === 'true' || word === 'false') {
        tokens.push({ kind: 'bool', text: word, value: word === 'true' })
      } else if (word === 'null') {
        tokens.push({ kind: 'null', text: word, value: null })
      } else if (word === 'and') {
        tokens.push({ kind: 'op', text: '&&' })
      } else if (word === 'or') {
        tokens.push({ kind: 'op', text: '||' })
      } else if (word === 'not') {
        tokens.push({ kind: 'op', text: '!' })
      } else {
        fail('不支持的标识符：' + word)
      }
      continue
    }
    if (c === '(') {
      tokens.push({ kind: 'lparen', text: '(' })
      i++
      continue
    }
    if (c === ')') {
      tokens.push({ kind: 'rparen', text: ')' })
      i++
      continue
    }
    const two = source.slice(i, i + 2)
    if (['==', '!=', '>=', '<=', '&&', '||'].includes(two)) {
      tokens.push({ kind: 'op', text: two })
      i += 2
      continue
    }
    if ('<>!+-*/%'.includes(c)) {
      tokens.push({ kind: 'op', text: c })
      i++
      continue
    }
    if (c === '&' || c === '|') fail('逻辑运算符请使用 && / ||')
    fail('无法识别的字符：' + c)
  }
  tokens.push({ kind: 'eof', text: '' })
  return tokens
}

function toBool(value: unknown, op: string): boolean {
  if (typeof value === 'boolean') return value
  throw new Error(`${op} 需要布尔值，实际：${String(value)}`)
}

function toNumber(value: unknown, op: string): number {
  if (typeof value === 'number' && Number.isFinite(value)) return value
  throw new Error(`${op} 需要数字，实际：${String(value)}`)
}

function equalValues(left: unknown, right: unknown): boolean {
  if (left === null || left === undefined || right === null || right === undefined) {
    return (left ?? null) === (right ?? null)
  }
  return left === right
}

function compareValues(left: unknown, right: unknown, op: string): number {
  if (typeof left === 'number' && typeof right === 'number') {
    return left < right ? -1 : left > right ? 1 : 0
  }
  if (typeof left === 'string' && typeof right === 'string') {
    return left < right ? -1 : left > right ? 1 : 0
  }
  throw new Error(`无法比较：${String(left)} 与 ${String(right)}（${op}）`)
}

class ExpressionParser {
  private index = 0
  private readonly tokens: Token[]
  private readonly context: Record<string, unknown>

  constructor(tokens: Token[], context: Record<string, unknown>) {
    this.tokens = tokens
    this.context = context
  }

  parse(): unknown {
    const value = this.parseOr()
    if (this.peek().kind !== 'eof') {
      throw new Error('表达式末尾存在无法解析的内容：' + this.peek().text)
    }
    return value
  }

  private peek(): Token {
    return this.tokens[this.index] as Token
  }

  private next(): Token {
    return this.tokens[this.index++] as Token
  }

  private takeOp(): string | null {
    const token = this.peek()
    if (token.kind === 'op') {
      this.next()
      return token.text
    }
    return null
  }

  private parseOr(): unknown {
    let left = this.parseAnd()
    while (this.peek().kind === 'op' && this.peek().text === '||') {
      this.next()
      const right = this.parseAnd()
      const l = toBool(left, '||')
      const r = toBool(right, '||')
      left = l || r
    }
    return left
  }

  private parseAnd(): unknown {
    let left = this.parseCompare()
    while (this.peek().kind === 'op' && this.peek().text === '&&') {
      this.next()
      const right = this.parseCompare()
      const l = toBool(left, '&&')
      const r = toBool(right, '&&')
      left = l && r
    }
    return left
  }

  private parseCompare(): unknown {
    const left = this.parseAdditive()
    const op = this.takeOp()
    if (op && ['==', '!=', '>', '>=', '<', '<='].includes(op)) {
      const right = this.parseAdditive()
      switch (op) {
        case '==':
          return equalValues(left, right)
        case '!=':
          return !equalValues(left, right)
        case '>':
          return compareValues(left, right, op) > 0
        case '>=':
          return compareValues(left, right, op) >= 0
        case '<':
          return compareValues(left, right, op) < 0
        case '<=':
          return compareValues(left, right, op) <= 0
      }
    }
    if (op) {
      // put the operator back for additive/multiply loops
      this.index--
    }
    return left
  }

  private parseAdditive(): unknown {
    let left = this.parseMultiply()
    for (;;) {
      const op = this.peek()
      if (op.kind !== 'op' || (op.text !== '+' && op.text !== '-')) break
      this.next()
      const right = this.parseMultiply()
      if (op.text === '+') {
        if (typeof left === 'string' || typeof right === 'string') {
          left = String(left) + String(right)
        } else {
          left = toNumber(left, '+') + toNumber(right, '+')
        }
      } else {
        left = toNumber(left, '-') - toNumber(right, '-')
      }
    }
    return left
  }

  private parseMultiply(): unknown {
    let left = this.parseUnary()
    for (;;) {
      const op = this.peek()
      if (op.kind !== 'op' || !['*', '/', '%'].includes(op.text)) break
      this.next()
      const right = this.parseUnary()
      if (op.text === '*') {
        left = toNumber(left, '*') * toNumber(right, '*')
      } else {
        const divisor = toNumber(right, op.text)
        if (divisor === 0) throw new Error('除数不能为 0')
        left = op.text === '/' ? toNumber(left, '/') / divisor : toNumber(left, '%') % divisor
      }
    }
    return left
  }

  private parseUnary(): unknown {
    const token = this.peek()
    if (token.kind === 'op' && ['!', '-', '+'].includes(token.text)) {
      this.next()
      const value = this.parseUnary()
      if (token.text === '!') return !toBool(value, '!')
      if (token.text === '-') return -toNumber(value, '一元 -')
      return toNumber(value, '一元 +')
    }
    return this.parsePrimary()
  }

  private parsePrimary(): unknown {
    const token = this.next()
    switch (token.kind) {
      case 'number':
      case 'string':
      case 'bool':
        return token.value
      case 'null':
        return null
      case 'var':
        return this.resolveVariable(token.text)
      case 'lparen': {
        const value = this.parseOr()
        if (this.next().kind !== 'rparen') throw new Error('缺少右括号')
        return value
      }
      default:
        throw new Error('表达式不完整或无法解析：' + token.text)
    }
  }

  private resolveVariable(path: string): unknown {
    const parts = path.split('.')
    let value: unknown = this.context[parts[0] as string]
    for (let i = 1; i < parts.length; i++) {
      if (value === null || value === undefined) return null
      if (typeof value !== 'object' || Array.isArray(value)) return null
      value = (value as Record<string, unknown>)[parts[i] as string]
    }
    return value === undefined ? null : value
  }
}

export function contextOfData(data: Record<string, unknown>): Record<string, unknown> {
  return { ...data, form: data }
}

/** Evaluate the Stage 8 condition DSL subset shared with the backend ConditionExpression. */
export function evaluateFormExpression(
  expression: string,
  context: Record<string, unknown>,
): unknown {
  const text = String(expression ?? '').trim()
  if (!text) throw new Error('条件表达式不能为空')
  if (text.length > 500) throw new Error('条件表达式长度不能超过 500')
  return new ExpressionParser(tokenize(text), context).parse()
}

// ------------------------------------------------------------------ linkage state

export function computeFieldStates(
  schema: FormSchemaModel | null | undefined,
  data: Record<string, unknown>,
): Record<string, FormFieldState> {
  const states: Record<string, FormFieldState> = {}
  const fields = schema?.fields ?? []
  for (const field of fields) {
    const props = field.props ?? {}
    const state: FormFieldState = {
      visible: true,
      disabled: field.disabled === true,
      required: field.required === true || hasRequiredRule(field),
      optionsOverride: Array.isArray(props.options)
        ? props.options.map((option) => ({ ...option }))
        : undefined,
      dictType:
        typeof props.dictType === 'string' && props.dictType.trim()
          ? props.dictType.trim()
          : undefined,
    }
    states[field.key] = state
  }
  const linkage = schema?.linkage ?? []
  if (!linkage.length) return states
  const context = contextOfData(data)
  for (const rule of linkage) {
    if (!rule?.when || !rule.target) continue
    let matched: boolean
    try {
      matched = evaluateFormExpression(rule.when, context) === true
    } catch {
      matched = false
    }
    if (!matched) continue
    const state = states[rule.target]
    if (!state) continue
    if (typeof rule.visible === 'boolean') state.visible = rule.visible
    if (typeof rule.disabled === 'boolean') state.disabled = rule.disabled
    if (typeof rule.required === 'boolean') state.required = rule.required
    if (Array.isArray(rule.options)) state.optionsOverride = rule.options.map((o) => ({ ...o }))
  }
  return states
}

// ------------------------------------------------------------------ validation

class FieldValidationError extends Error {}

export function validateForm(
  schema: FormSchemaModel | null | undefined,
  rawData: Record<string, unknown> | null | undefined,
  options: FormValidationOptions = {},
): FormValidationResult {
  const data: Record<string, unknown> = rawData ? { ...rawData } : {}
  const fields = schema?.fields ?? []
  for (const field of fields) {
    if (
      (data[field.key] === undefined || data[field.key] === null) &&
      field.defaultValue !== undefined
    ) {
      data[field.key] = cloneJson(field.defaultValue)
    }
  }
  const states = computeFieldStates(schema, data)
  const out: Record<string, unknown> = {}
  const errors: string[] = []
  const fieldErrors: Record<string, string> = {}

  for (const field of fields) {
    const state = states[field.key]
    if (!state || !state.visible) continue
    if (fieldType(field) === 'DESCRIPTION') continue
    const value = data[field.key]
    if (state.disabled) {
      if (value !== undefined && value !== null) out[field.key] = value
      continue
    }
    try {
      const normalized = validateValue(
        field,
        fieldLabel(field),
        value,
        state.required,
        state.optionsOverride,
        options.dictOptions,
      )
      if (normalized !== SKIP) out[field.key] = normalized
    } catch (cause) {
      if (cause instanceof FieldValidationError) {
        errors.push(cause.message)
        fieldErrors[field.key] = cause.message
      } else {
        throw cause
      }
    }
  }

  const context = contextOfData(out)
  for (const validator of schema?.validators ?? []) {
    let passed: boolean
    try {
      passed = evaluateFormExpression(validator.expression, context) === true
    } catch {
      continue
    }
    if (!passed) {
      const message = (validator.message ?? '').trim()
      errors.push(message || '表单跨字段校验失败')
    }
  }

  return {
    valid: errors.length === 0,
    data: out,
    errors,
    fieldErrors,
    message: errors.length ? `表单校验失败：${errors.join('；')}` : '',
  }
}

function ruleMessage(rule: FormRule, fallback: string): string {
  const message = typeof rule.message === 'string' ? rule.message.trim() : ''
  return message || fallback
}

function formatNumber(value: unknown): string {
  if (typeof value === 'number') return Number.isInteger(value) ? String(value) : String(value)
  return String(value ?? '')
}

function validateValue(
  field: FormFieldSchema,
  label: string,
  value: unknown,
  required: boolean,
  optionsOverride: FormOption[] | undefined,
  dictOptions: ((dictType: string) => FormOption[] | undefined) | undefined,
): unknown {
  const type = fieldType(field)
  if (type === 'DESCRIPTION') return SKIP
  if (isEmptyValue(value)) {
    if (required) throw new FieldValidationError(`${label}不能为空`)
    return SKIP
  }
  switch (type) {
    case 'TEXT':
    case 'TEXTAREA': {
      if (typeof value !== 'string') throw new FieldValidationError(`${label}必须是文本`)
      checkTextRules(field, label, value)
      return value
    }
    case 'NUMBER':
      return checkNumber(field, label, value)
    case 'DATE': {
      if (typeof value !== 'string') {
        throw new FieldValidationError(`${label}必须是日期（yyyy-MM-dd）`)
      }
      if (!isValidDateText(value)) {
        throw new FieldValidationError(`${label}必须是有效的日期（yyyy-MM-dd）`)
      }
      checkDateRules(field, label, value)
      return value
    }
    case 'DATE_RANGE': {
      if (!Array.isArray(value) || value.length !== 2) {
        throw new FieldValidationError(`${label}必须是包含开始和结束日期的数组`)
      }
      const start = value[0]
      const end = value[1]
      if (typeof start !== 'string' || typeof end !== 'string') {
        throw new FieldValidationError(`${label}必须是包含开始和结束日期的数组`)
      }
      if (!isValidDateText(start) || !isValidDateText(end)) {
        throw new FieldValidationError(`${label}必须是有效的日期（yyyy-MM-dd）`)
      }
      if (start > end) {
        throw new FieldValidationError(`${label}的开始日期不能晚于结束日期`)
      }
      return [start, end]
    }
    case 'SELECT':
    case 'RADIO': {
      if (typeof value !== 'string') throw new FieldValidationError(`${label}必须是文本`)
      checkOption(field, label, value, optionsOverride, dictOptions)
      return value
    }
    case 'MULTI_SELECT': {
      if (!Array.isArray(value)) throw new FieldValidationError(`${label}必须是数组`)
      const unique = new Set<string>()
      for (const item of value) {
        if (typeof item !== 'string') {
          throw new FieldValidationError(`${label}的值必须是文本`)
        }
        checkOption(field, label, item, optionsOverride, dictOptions)
        unique.add(item)
      }
      for (const rule of field.rules ?? []) {
        if (rule.type === 'minItems' && unique.size < Number(rule.value)) {
          throw new FieldValidationError(
            ruleMessage(rule, `${label}至少选择${formatNumber(rule.value)}项`),
          )
        }
        if (rule.type === 'maxItems' && unique.size > Number(rule.value)) {
          throw new FieldValidationError(
            ruleMessage(rule, `${label}最多选择${formatNumber(rule.value)}项`),
          )
        }
      }
      return Array.from(unique)
    }
    case 'SWITCH': {
      if (typeof value !== 'boolean') {
        throw new FieldValidationError(`${label}必须是布尔值`)
      }
      return value
    }
    case 'CASCADER': {
      if (!Array.isArray(value) || value.length === 0) {
        throw new FieldValidationError(`${label}必须是级联路径数组`)
      }
      const rootOptions = (field.props?.options ?? []) as Array<{
        label?: string
        value?: string
        children?: unknown
      }>
      let current: unknown = rootOptions
      const result: string[] = []
      for (let i = 0; i < value.length; i++) {
        const item = value[i]
        if (typeof item !== 'string') {
          throw new FieldValidationError(`${label}的值必须是文本`)
        }
        const nodes = Array.isArray(current) ? (current as Array<Record<string, unknown>>) : []
        const matched = nodes.find((node) => node?.value === item)
        if (!matched) throw new FieldValidationError(`${label}的值不在可选项内`)
        const children = matched.children
        const hasChildren = Array.isArray(children) && children.length > 0
        if (hasChildren && i === value.length - 1) {
          throw new FieldValidationError(`${label}必须选择到最后一级`)
        }
        if (!hasChildren && i < value.length - 1) {
          throw new FieldValidationError(`${label}的值不在可选项内`)
        }
        current = children
        result.push(item)
      }
      return result
    }
    case 'SUBTABLE': {
      if (!Array.isArray(value)) throw new FieldValidationError(`${label}必须是数组`)
      const columns = field.props?.columns ?? []
      const maxRows = typeof field.props?.maxRows === 'number' ? field.props.maxRows : 500
      if (value.length > maxRows) {
        throw new FieldValidationError(`${label}最多${maxRows}行`)
      }
      const rows: Record<string, unknown>[] = []
      value.forEach((row, rowIndex) => {
        if (row === null || typeof row !== 'object' || Array.isArray(row)) {
          throw new FieldValidationError(`${label}第${rowIndex + 1}行必须是对象`)
        }
        const rowMap = row as Record<string, unknown>
        const outRow: Record<string, unknown> = {}
        for (const column of columns) {
          const cellLabel = `${label}第${rowIndex + 1}行${fieldLabel(column)}`
          const columnRequired = column.required === true || hasRequiredRule(column)
          const normalized = validateValue(
            column,
            cellLabel,
            rowMap[column.key],
            columnRequired,
            undefined,
            dictOptions,
          )
          if (normalized !== SKIP) outRow[column.key] = normalized
        }
        rows.push(outRow)
      })
      return rows
    }
    case 'ATTACHMENT': {
      if (!Array.isArray(value)) throw new FieldValidationError(`${label}必须是附件数组`)
      for (const rule of field.rules ?? []) {
        if (rule.type === 'maxFiles' && value.length > Number(rule.value)) {
          throw new FieldValidationError(
            ruleMessage(rule, `${label}最多上传${formatNumber(rule.value)}个附件`),
          )
        }
      }
      const files: Record<string, unknown>[] = []
      value.forEach((item, index) => {
        if (item === null || typeof item !== 'object' || Array.isArray(item)) {
          throw new FieldValidationError(`${label}第${index + 1}个附件必须是对象`)
        }
        const map = item as Record<string, unknown>
        const fileId = map.fileId
        const validId = typeof fileId === 'string' || typeof fileId === 'number'
        if (!validId || String(fileId).trim() === '') {
          throw new FieldValidationError(`${label}第${index + 1}个附件缺少 fileId`)
        }
        const clean: Record<string, unknown> = { fileId: String(fileId) }
        if (typeof map.name === 'string' && map.name.trim()) clean.name = map.name
        files.push(clean)
      })
      return files
    }
    default:
      throw new FieldValidationError(`${label}的类型不受支持：${type}`)
  }
}

function checkTextRules(field: FormFieldSchema, label: string, text: string): void {
  for (const rule of field.rules ?? []) {
    switch (rule.type) {
      case 'minLength':
        if (text.length < Number(rule.value)) {
          throw new FieldValidationError(
            ruleMessage(rule, `${label}长度不能少于${formatNumber(rule.value)}个字符`),
          )
        }
        break
      case 'maxLength':
        if (text.length > Number(rule.value)) {
          throw new FieldValidationError(
            ruleMessage(rule, `${label}长度不能超过${formatNumber(rule.value)}个字符`),
          )
        }
        break
      case 'pattern': {
        let regex: RegExp
        try {
          regex = new RegExp(String(rule.pattern ?? ''))
        } catch {
          break
        }
        if (!regex.test(text)) {
          throw new FieldValidationError(ruleMessage(rule, `${label}格式不正确`))
        }
        break
      }
      default:
        break
    }
  }
}

function checkNumber(field: FormFieldSchema, label: string, value: unknown): number {
  let number: number
  if (typeof value === 'number') {
    number = value
  } else if (typeof value === 'string') {
    const text = value.trim()
    if (!/^[+-]?(\d+(\.\d*)?|\.\d+)([eE][+-]?\d+)?$/.test(text)) {
      throw new FieldValidationError(`${label}必须是数字`)
    }
    number = Number(text)
  } else {
    throw new FieldValidationError(`${label}必须是数字`)
  }
  if (!Number.isFinite(number)) throw new FieldValidationError(`${label}必须是数字`)
  for (const rule of field.rules ?? []) {
    if (rule.type === 'min' && number < Number(rule.value)) {
      throw new FieldValidationError(
        ruleMessage(rule, `${label}不能小于${formatNumber(rule.value)}`),
      )
    }
    if (rule.type === 'max' && number > Number(rule.value)) {
      throw new FieldValidationError(
        ruleMessage(rule, `${label}不能大于${formatNumber(rule.value)}`),
      )
    }
  }
  return number
}

function isValidDateText(text: string): boolean {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text)
  if (!match) return false
  const year = Number(match[1])
  const month = Number(match[2])
  const day = Number(match[3])
  const date = new Date(Date.UTC(year, month - 1, day))
  return (
    date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
  )
}

function checkDateRules(field: FormFieldSchema, label: string, text: string): void {
  for (const rule of field.rules ?? []) {
    if (rule.type === 'minDate' && typeof rule.value === 'string' && text < rule.value) {
      throw new FieldValidationError(ruleMessage(rule, `${label}不能早于${rule.value}`))
    }
    if (rule.type === 'maxDate' && typeof rule.value === 'string' && text > rule.value) {
      throw new FieldValidationError(ruleMessage(rule, `${label}不能晚于${rule.value}`))
    }
  }
}

function effectiveOptionValues(
  field: FormFieldSchema,
  label: string,
  optionsOverride: FormOption[] | undefined,
  dictOptions: ((dictType: string) => FormOption[] | undefined) | undefined,
): Set<string> | null {
  if (Array.isArray(optionsOverride)) {
    return new Set(optionsOverride.map((option) => String(option.value)))
  }
  const props = field.props ?? {}
  if (Array.isArray(props.options)) {
    return new Set(props.options.map((option) => String(option.value)))
  }
  const dictType = typeof props.dictType === 'string' ? props.dictType.trim() : ''
  if (dictType) {
    const values = dictOptions?.(dictType)
    if (values === undefined) return null // dictionary not loaded yet -> skip client-side membership
    if (values.length === 0) {
      throw new FieldValidationError(`${label}引用的字典 ${dictType} 没有可用选项`)
    }
    return new Set(values.map((option) => String(option.value)))
  }
  return new Set()
}

function checkOption(
  field: FormFieldSchema,
  label: string,
  value: string,
  optionsOverride: FormOption[] | undefined,
  dictOptions: ((dictType: string) => FormOption[] | undefined) | undefined,
): void {
  const allowed = effectiveOptionValues(field, label, optionsOverride, dictOptions)
  if (allowed === null) return
  if (!allowed.has(value)) throw new FieldValidationError(`${label}的值不在可选项内`)
}

/** Used by list filter UI / readonly rendering helpers. */
export function optionLabel(
  field: FormFieldSchema,
  value: unknown,
  optionsOverride?: FormOption[],
): string {
  const options = optionsOverride ?? field.props?.options ?? []
  const found = options.find((option) => String(option.value) === String(value))
  return found ? found.label : String(value ?? '')
}

export type { FormLinkageSchema }
