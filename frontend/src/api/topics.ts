import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { api } from './client'
import { queryKeys } from './keys'
import type {
  CopyTopicRequest,
  CopyTopicResult,
  DeleteTopicResult,
  IncreaseTopicPartitionsRequest,
  IncreaseTopicPartitionsResult,
  ReassignTopicPartitionsResult,
  TopicConfigChange,
  TopicProperties,
  TopicReplicaAssignment,
  UpdateTopicConfigsResult,
} from './types'

function topicQuery(topicName: string) {
  return new URLSearchParams({ topicName }).toString()
}

/**
 * A named-topic admin snapshot. Active replica movement is the only state polled here; every other
 * admin view remains request-driven like the destination list.
 */
export function useTopicProperties(connectionId: number, topicName: string, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.topicProperties(connectionId, topicName),
    queryFn: () =>
      api.get<TopicProperties>(
        `/api/connections/${connectionId}/topics/properties?${topicQuery(topicName)}`,
      ),
    enabled,
    staleTime: 5_000,
    refetchInterval: (query) =>
      query.state.data?.reassignmentInProgress ? 2_000 : false,
  })
}

/** Copies a source snapshot and invalidates every destination page for the connection. */
export function useCopyTopic(connectionId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CopyTopicRequest) =>
      api.post<CopyTopicResult>(`/api/connections/${connectionId}/topics/copy`, body),
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: queryKeys.destinationsRoot(connectionId) }),
  })
}

/** Requests Kafka topic deletion and clears only state that can become stale with the active topic. */
export function useDeleteTopic(connectionId: number, topicName: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () =>
      api.delete<DeleteTopicResult>(
        `/api/connections/${connectionId}/topics?${topicQuery(topicName)}`,
      ),
    onSuccess: async () => {
      const queueKey = queryKeys.queue(connectionId, topicName)
      const propertiesKey = queryKeys.topicProperties(connectionId, topicName)
      await Promise.all([
        queryClient.cancelQueries({ queryKey: queueKey }),
        queryClient.cancelQueries({ queryKey: propertiesKey }),
      ])
      queryClient.removeQueries({ queryKey: queueKey })
      queryClient.removeQueries({ queryKey: propertiesKey })
      void queryClient.invalidateQueries({
        queryKey: queryKeys.destinationsRoot(connectionId),
      })
    },
  })
}

export function useUpdateTopicConfigs(connectionId: number, topicName: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (changes: TopicConfigChange[]) =>
      api.put<UpdateTopicConfigsResult>(
        `/api/connections/${connectionId}/topics/configs?${topicQuery(topicName)}`,
        { changes },
      ),
    onSuccess: () =>
      queryClient.invalidateQueries({
        queryKey: queryKeys.topicProperties(connectionId, topicName),
      }),
  })
}

export function useIncreaseTopicPartitions(connectionId: number, topicName: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: IncreaseTopicPartitionsRequest) =>
      api.post<IncreaseTopicPartitionsResult>(
        `/api/connections/${connectionId}/topics/partitions?${topicQuery(topicName)}`,
        body,
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({
        queryKey: queryKeys.topicProperties(connectionId, topicName),
      })
      // A changed partition set changes the records a later read may visit.
      void queryClient.invalidateQueries({
        queryKey: queryKeys.queue(connectionId, topicName),
      })
    },
  })
}

export function useReassignTopicPartitions(connectionId: number, topicName: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (assignments: TopicReplicaAssignment[]) =>
      api.put<ReassignTopicPartitionsResult>(
        `/api/connections/${connectionId}/topics/reassignments?${topicQuery(topicName)}`,
        { assignments },
      ),
    onSuccess: () =>
      queryClient.invalidateQueries({
        queryKey: queryKeys.topicProperties(connectionId, topicName),
      }),
  })
}
