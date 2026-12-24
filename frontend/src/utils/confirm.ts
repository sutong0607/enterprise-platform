import { ElMessageBox } from 'element-plus'

/** Secondary confirmation used by ConfirmDelete and batch operations. */
export async function confirmAction(message: string, title = '提示'): Promise<boolean> {
  try {
    await ElMessageBox.confirm(message, title, {
      type: 'warning',
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      closeOnClickModal: false,
    })
    return true
  } catch {
    return false
  }
}

export function confirmBatchDelete(count: number, noun: string): Promise<boolean> {
  return confirmAction(`确定删除选中的 ${count} 个${noun}吗？删除后不可恢复。`, '批量删除')
}
