import axios from 'axios'

export interface HealthResponse {
  status: string
  components?: Record<string, { status?: string }>
}

const http = axios.create({
  baseURL: '/api',
  timeout: 5000,
  headers: { Accept: 'application/json' },
})

export async function fetchHealth(): Promise<HealthResponse> {
  const { data } = await http.get<unknown>('/actuator/health')
  if (
    typeof data !== 'object' ||
    data === null ||
    typeof (data as HealthResponse).status !== 'string'
  ) {
    throw new Error('健康检查响应格式不正确')
  }
  return data as HealthResponse
}

export function getHealthErrorMessage(cause: unknown): string {
  if (axios.isAxiosError(cause)) {
    if (cause.response) {
      return `健康检查失败：HTTP ${cause.response.status}`
    }
    return '无法连接后端服务，请确认后端已在 8080 端口启动。'
  }
  return cause instanceof Error ? cause.message : '未知错误'
}
