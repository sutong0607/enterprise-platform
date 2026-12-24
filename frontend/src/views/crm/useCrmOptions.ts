import { ref } from 'vue'
import { getCrmUserDeptOptions } from '../../api/crm'
import type { DeptOption, UserOption } from '../../types/crm'

/** Shared CRM picker data (active users + departments) with a single in-flight request. */
export function useCrmOptions() {
  const users = ref<UserOption[]>([])
  const depts = ref<DeptOption[]>([])
  let loading: Promise<void> | null = null

  async function load(): Promise<void> {
    if (loading) return loading
    loading = getCrmUserDeptOptions()
      .then((options) => {
        users.value = options.users
        depts.value = options.depts
      })
      .catch(() => {
        // The request layer already shows the error toast.
      })
      .finally(() => {
        loading = null
      })
    return loading
  }

  return { users, depts, load }
}
