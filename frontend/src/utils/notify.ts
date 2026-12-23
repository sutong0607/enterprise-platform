import { ElMessage } from 'element-plus'

/** Thin wrapper so the request layer and views share one toast implementation. */
export function notifyError(message: string): void {
  ElMessage.error({ message, grouping: true })
}

export function notifyWarning(message: string): void {
  ElMessage.warning({ message, grouping: true })
}

export function notifySuccess(message: string): void {
  ElMessage.success({ message, grouping: true })
}
