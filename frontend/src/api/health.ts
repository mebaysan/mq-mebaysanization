import { useQuery } from '@tanstack/react-query'

import { api } from './client'
import { queryKeys } from './keys'
import type { HealthStatus } from './types'

export function useHealth() {
  return useQuery({
    queryKey: queryKeys.health,
    queryFn: () => api.get<HealthStatus>('/api/health'),
    staleTime: Infinity,
  })
}
