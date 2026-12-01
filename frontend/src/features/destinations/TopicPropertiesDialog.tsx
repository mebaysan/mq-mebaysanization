import { useEffect, useMemo, useState } from 'react'

import {
  useIncreaseTopicPartitions,
  useReassignTopicPartitions,
  useTopicProperties,
  useUpdateTopicConfigs,
} from '../../api/topics'
import { ApiError } from '../../api/client'
import type {
  TopicConfigChange,
  TopicConfigProperty,
  TopicPartitionProperties,
  TopicReplicaAssignment,
} from '../../api/types'
import { ConfirmDialog } from '../../components/ConfirmDialog'
import { DialogTitle, Modal, ModalCloseButton } from '../../components/Modal'
import {
  buttonClass,
  ErrorBanner,
  inputClass,
  secondaryButtonClass,
  Skeleton,
} from '../../components/Primitives'
import { CopyIcon, InfoIcon, RefreshIcon } from '../../components/icons'
import { useToast } from '../../components/ToastProvider'

type Tab = 'overview' | 'configs' | 'structure'

interface TopicPropertiesDialogProps {
  open: boolean
  connectionId: number
  topicName: string
  onClose: () => void
  onCopy: (sourceTopic: string) => void
}

const tabs: { id: Tab; label: string }[] = [
  { id: 'overview', label: 'Overview' },
  { id: 'configs', label: 'Configuration' },
  { id: 'structure', label: 'Topology' },
]

function errorMessage(error: unknown) {
  return error instanceof ApiError ? error.message : String(error)
}

function parseBrokerIds(value: string): number[] | null {
  const tokens = value.split(/[,\s]+/).filter(Boolean)
  if (tokens.length === 0 || tokens.some((token) => !/^\d+$/.test(token))) return null
  const ids = tokens.map(Number)
  if (ids.some((id) => !Number.isSafeInteger(id) || id < 0)) return null
  if (new Set(ids).size !== ids.length) return null
  return ids
}

function sameIds(left: number[], right: number[]) {
  return left.length === right.length && left.every((value, index) => value === right[index])
}

/**
 * A complete Kafka topic administration surface. The three tabs deliberately separate a read-only
 * snapshot, mutable config overrides, and topology-changing operations: the latter two have different
 * failure and completion semantics and must never share a success-shaped "updated topic" button.
 */
export function TopicPropertiesDialog({
  open,
  connectionId,
  topicName,
  onClose,
  onCopy,
}: TopicPropertiesDialogProps) {
  const toast = useToast()
  const properties = useTopicProperties(connectionId, topicName, open && topicName !== '')
  const updateConfigs = useUpdateTopicConfigs(connectionId, topicName)
  const increasePartitions = useIncreaseTopicPartitions(connectionId, topicName)
  const reassignPartitions = useReassignTopicPartitions(connectionId, topicName)

  const [tab, setTab] = useState<Tab>('overview')
  const [configFilter, setConfigFilter] = useState('')
  const [configEdits, setConfigEdits] = useState<Record<string, string>>({})
  const [resetConfigs, setResetConfigs] = useState<Set<string>>(new Set())
  const [nextPartitionCount, setNextPartitionCount] = useState<string | null>(null)
  const [assignmentEdits, setAssignmentEdits] = useState<Record<number, string>>({})
  const [confirmPartitionIncrease, setConfirmPartitionIncrease] = useState(false)
  const [confirmReassignment, setConfirmReassignment] = useState(false)

  useEffect(() => {
    setTab('overview')
    setConfigFilter('')
    setConfigEdits({})
    setResetConfigs(new Set())
    setNextPartitionCount(null)
    setAssignmentEdits({})
    setConfirmPartitionIncrease(false)
    setConfirmReassignment(false)
  }, [connectionId, topicName])

  const configChanges = useMemo<TopicConfigChange[]>(() => {
    if (!properties.data) return []
    const changes: TopicConfigChange[] = []
    for (const config of properties.data.configs) {
      if (resetConfigs.has(config.name)) {
        changes.push({ name: config.name, operation: 'DELETE' })
      } else if (Object.hasOwn(configEdits, config.name)) {
        changes.push({ name: config.name, value: configEdits[config.name], operation: 'SET' })
      }
    }
    return changes
  }, [configEdits, properties.data, resetConfigs])

  const assignmentRequests = useMemo<TopicReplicaAssignment[]>(() => {
    if (!properties.data) return []
    return properties.data.partitions.flatMap((partition) => {
      const draft = assignmentEdits[partition.partition]
      if (draft === undefined) return []
      const ids = parseBrokerIds(draft)
      if (ids === null || sameIds(ids, partition.replicaBrokerIds)) return []
      return [{ partition: partition.partition, replicaBrokerIds: ids }]
    })
  }, [assignmentEdits, properties.data])

  const invalidAssignment = useMemo(() => {
    return Object.values(assignmentEdits).some((value) => parseBrokerIds(value) === null)
  }, [assignmentEdits])

  const visibleConfigs = useMemo(() => {
    const needle = configFilter.trim().toLowerCase()
    if (!properties.data) return []
    if (needle === '') return properties.data.configs
    return properties.data.configs.filter(
      (config) =>
        config.name.toLowerCase().includes(needle) ||
        (config.documentation ?? '').toLowerCase().includes(needle),
    )
  }, [configFilter, properties.data])

  const partitionInput =
    nextPartitionCount ?? String((properties.data?.partitionCount ?? 0) + 1)
  const parsedPartitionCount = Number(partitionInput)
  const partitionIncreaseValid =
    Number.isInteger(parsedPartitionCount) &&
    parsedPartitionCount > (properties.data?.partitionCount ?? 0)

  const updateConfigValue = (config: TopicConfigProperty, value: string) => {
    const original = config.sensitive ? '' : config.value ?? ''
    setConfigEdits((current) => {
      const next = { ...current }
      if (value === original) {
        delete next[config.name]
      } else {
        next[config.name] = value
      }
      return next
    })
    setResetConfigs((current) => {
      const next = new Set(current)
      next.delete(config.name)
      return next
    })
  }

  const toggleReset = (config: TopicConfigProperty) => {
    setResetConfigs((current) => {
      const next = new Set(current)
      if (next.has(config.name)) {
        next.delete(config.name)
      } else {
        next.add(config.name)
      }
      return next
    })
    setConfigEdits((current) => {
      const next = { ...current }
      delete next[config.name]
      return next
    })
  }

  const saveConfigs = () => {
    if (configChanges.length === 0) return
    updateConfigs.mutate(configChanges, {
      onSuccess: (result) => {
        setConfigEdits({})
        setResetConfigs(new Set())
        toast.success(result.note ? `${result.message} ${result.note}` : result.message)
      },
      onError: (error) => toast.error(errorMessage(error)),
    })
  }

  const applyPartitionIncrease = () => {
    if (!partitionIncreaseValid) return
    increasePartitions.mutate(
      { totalPartitionCount: parsedPartitionCount },
      {
        onSuccess: (result) => {
          setNextPartitionCount(null)
          setConfirmPartitionIncrease(false)
          toast.success(result.note ? `${result.message} ${result.note}` : result.message)
        },
        onError: (error) => {
          setConfirmPartitionIncrease(false)
          toast.error(errorMessage(error))
        },
      },
    )
  }

  const applyReassignment = () => {
    if (invalidAssignment || assignmentRequests.length === 0) return
    reassignPartitions.mutate(assignmentRequests, {
      onSuccess: (result) => {
        setAssignmentEdits({})
        setConfirmReassignment(false)
        const message = result.note ? `${result.message} ${result.note}` : result.message
        if (result.status === 'COMPLETED') toast.success(message)
        else toast.info(message)
      },
      onError: (error) => {
        setConfirmReassignment(false)
        toast.error(errorMessage(error))
      },
    })
  }

  return (
    <>
      <Modal
        open={open}
        onOpenChange={(next) => {
          if (!next) onClose()
        }}
        contentClassName="max-w-5xl overflow-hidden"
      >
        <div className="flex items-start justify-between gap-4 border-b border-line p-4 sm:p-5">
          <div className="min-w-0">
            <DialogTitle className="text-lg font-semibold tracking-tight text-fg">
              Topic properties
            </DialogTitle>
            <p className="mt-1 truncate font-mono text-xs text-fg-subtle">{topicName}</p>
          </div>
          <div className="flex shrink-0 items-center gap-2">
            <button
              type="button"
              className={secondaryButtonClass}
              onClick={() => onCopy(topicName)}
              disabled={!properties.data}
            >
              <CopyIcon size={14} />
              Copy topic
            </button>
            <ModalCloseButton />
          </div>
        </div>

        <div
          className="flex border-b border-line px-4 sm:px-5"
          role="tablist"
          aria-label="Topic property sections"
        >
          {tabs.map((item) => (
            <button
              key={item.id}
              type="button"
              role="tab"
              aria-selected={tab === item.id}
              onClick={() => setTab(item.id)}
              className={`border-b-2 px-3 py-2.5 text-sm font-medium transition-colors ${
                tab === item.id
                  ? 'border-brand-600 text-brand-700'
                  : 'border-transparent text-fg-subtle hover:text-fg-muted'
              }`}
            >
              {item.label}
            </button>
          ))}
        </div>

        <div className="max-h-[calc(100dvh-14rem)] min-h-80 overflow-auto p-4 sm:p-5">
          {properties.isPending && !properties.isError && <Skeleton rows={7} />}
          {properties.isError && (
            <ErrorBanner
              title="Could not inspect this topic"
              message={errorMessage(properties.error)}
              code={properties.error instanceof ApiError ? properties.error.code : undefined}
              onRetry={() => void properties.refetch()}
            />
          )}

          {properties.data && tab === 'overview' && (
            <OverviewTab
              properties={properties.data}
              refreshing={properties.isFetching}
              onRefresh={() => void properties.refetch()}
            />
          )}

          {properties.data && tab === 'configs' && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="min-w-0 flex-1">
                  <input
                    className={inputClass}
                    value={configFilter}
                    onChange={(event) => setConfigFilter(event.target.value)}
                    placeholder="Filter configuration name or documentation"
                    aria-label="Filter topic configuration"
                  />
                </div>
                <span className="text-xs text-fg-subtle">
                  {visibleConfigs.length} of {properties.data.configs.length}
                </span>
                <button
                  type="button"
                  className={buttonClass}
                  disabled={configChanges.length === 0 || updateConfigs.isPending}
                  onClick={saveConfigs}
                >
                  {updateConfigs.isPending
                    ? 'Saving…'
                    : configChanges.length === 0
                      ? 'Save changes'
                      : `Save ${configChanges.length} change${
                          configChanges.length === 1 ? '' : 's'
                        }`}
                </button>
              </div>

              <div className="overflow-hidden rounded-xl border border-line">
                <div className="grid grid-cols-[minmax(10rem,1.1fr)_minmax(12rem,1fr)_9rem] gap-3 border-b border-line bg-surface-2/70 px-3 py-2 text-[11px] font-medium uppercase tracking-wide text-fg-subtle">
                  <span>Configuration</span>
                  <span>Effective value</span>
                  <span>Source / action</span>
                </div>
                <div className="divide-y divide-line">
                  {visibleConfigs.map((config) => {
                    const reset = resetConfigs.has(config.name)
                    const value = Object.hasOwn(configEdits, config.name)
                      ? configEdits[config.name]
                      : config.sensitive
                        ? ''
                        : config.value ?? ''
                    return (
                      <div
                        key={config.name}
                        className="grid gap-3 px-3 py-3 md:grid-cols-[minmax(10rem,1.1fr)_minmax(12rem,1fr)_9rem]"
                      >
                        <div className="min-w-0">
                          <p className="break-all font-mono text-xs font-medium text-fg">
                            {config.name}
                          </p>
                          {config.documentation && (
                            <p className="mt-1 text-xs leading-relaxed text-fg-subtle">
                              {config.documentation}
                            </p>
                          )}
                        </div>
                        <div>
                          <input
                            className={`${inputClass} mt-0 font-mono text-xs`}
                            type={config.sensitive ? 'password' : 'text'}
                            value={value}
                            onChange={(event) => updateConfigValue(config, event.target.value)}
                            disabled={config.readOnly || reset || updateConfigs.isPending}
                            placeholder={
                              config.sensitive
                                ? 'Sensitive value hidden — enter only to replace'
                                : 'Value'
                            }
                            aria-label={`Value for ${config.name}`}
                          />
                          {config.readOnly && (
                            <span className="mt-1 block text-[11px] text-fg-subtle">
                              Read-only
                            </span>
                          )}
                        </div>
                        <div className="flex flex-col items-start gap-2">
                          <span
                            className={`rounded-full px-2 py-0.5 text-[10px] font-medium ring-1 ring-inset ${
                              config.dynamicTopicOverride
                                ? 'bg-brand-50 text-brand-700 ring-brand-200'
                                : 'bg-surface-2 text-fg-subtle ring-line'
                            }`}
                            title={config.source}
                          >
                            {config.dynamicTopicOverride
                              ? 'Topic override'
                              : config.defaultValue
                                ? 'Broker default'
                                : config.source}
                          </span>
                          {config.dynamicTopicOverride && !config.readOnly && (
                            <button
                              type="button"
                              className="text-xs font-medium text-brand-700 hover:underline disabled:opacity-50"
                              onClick={() => toggleReset(config)}
                              disabled={updateConfigs.isPending}
                            >
                              {reset ? 'Keep override' : 'Reset to default'}
                            </button>
                          )}
                        </div>
                      </div>
                    )
                  })}
                  {visibleConfigs.length === 0 && (
                    <p className="px-4 py-8 text-center text-sm text-fg-subtle">
                      No configuration names or descriptions match this filter.
                    </p>
                  )}
                </div>
              </div>
            </div>
          )}

          {properties.data && tab === 'structure' && (
            <div className="space-y-6">
              <section className="rounded-xl border border-line p-4">
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div>
                    <h3 className="text-sm font-semibold text-fg">Increase partitions</h3>
                    <p className="mt-1 max-w-2xl text-xs leading-relaxed text-fg-subtle">
                      The number can only go up. Existing keys may be assigned to different partitions
                      after the increase, so key-based ordering can change.
                    </p>
                  </div>
                  <div className="flex items-end gap-2">
                    <label>
                      <span className="block text-[11px] font-medium uppercase tracking-wide text-fg-subtle">
                        New total
                      </span>
                      <input
                        type="number"
                        min={properties.data.partitionCount + 1}
                        className={`${inputClass} mt-1 w-28`}
                        value={partitionInput}
                        onChange={(event) => setNextPartitionCount(event.target.value)}
                        disabled={increasePartitions.isPending}
                      />
                    </label>
                    <button
                      type="button"
                      className={buttonClass}
                      disabled={!partitionIncreaseValid || increasePartitions.isPending}
                      onClick={() => setConfirmPartitionIncrease(true)}
                    >
                      Increase
                    </button>
                  </div>
                </div>
              </section>

              <section className="rounded-xl border border-line p-4">
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div>
                    <h3 className="text-sm font-semibold text-fg">Replica reassignment</h3>
                    <p className="mt-1 max-w-3xl text-xs leading-relaxed text-fg-subtle">
                      Enter the complete ordered target broker list for each changed partition. The
                      backend will not choose brokers, rack placement, or leader order on your behalf.
                    </p>
                  </div>
                  <div className="text-right text-xs text-fg-subtle">
                    <p>Visible brokers</p>
                    <p className="mt-1 font-mono text-fg-muted">
                      {properties.data.brokers.map((broker) => broker.id).join(', ') || 'none'}
                    </p>
                  </div>
                </div>

                {properties.data.reassignmentInProgress && (
                  <div className="mt-3 flex items-start gap-2 rounded-lg border border-amber-200 bg-amber-50 p-3 text-xs text-amber-900 dark:border-amber-900/60 dark:bg-amber-950/40 dark:text-amber-100">
                    <RefreshIcon size={14} className="mt-0.5 animate-spin" />
                    <p>
                      A replica move is active. This view is refreshing automatically; start another
                      reassignment only after the target lists clear.
                    </p>
                  </div>
                )}

                <div className="mt-3 overflow-x-auto rounded-lg border border-line">
                  <table className="w-full min-w-[42rem] text-left text-xs">
                    <thead className="border-b border-line bg-surface-2/70 text-[11px] uppercase tracking-wide text-fg-subtle">
                      <tr>
                        <th className="px-3 py-2 font-medium">Partition</th>
                        <th className="px-3 py-2 font-medium">Current replicas</th>
                        <th className="px-3 py-2 font-medium">Target broker IDs</th>
                        <th className="px-3 py-2 font-medium">State</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-line">
                      {properties.data.partitions.map((partition) => {
                        const draft =
                          assignmentEdits[partition.partition] ??
                          (partition.targetReplicaBrokerIds.length > 0
                            ? partition.targetReplicaBrokerIds.join(', ')
                            : partition.replicaBrokerIds.join(', '))
                        const parsed = parseBrokerIds(draft)
                        return (
                          <tr key={partition.partition}>
                            <td className="px-3 py-2 font-mono font-semibold text-fg">
                              {partition.partition}
                            </td>
                            <td className="px-3 py-2 font-mono text-fg-muted">
                              {partition.replicaBrokerIds.join(', ')}
                            </td>
                            <td className="px-3 py-2">
                              <input
                                className={`${inputClass} mt-0 font-mono ${
                                  parsed === null ? 'border-rose-400 focus:border-rose-500' : ''
                                }`}
                                value={draft}
                                onChange={(event) =>
                                  setAssignmentEdits((current) => ({
                                    ...current,
                                    [partition.partition]: event.target.value,
                                  }))
                                }
                                disabled={
                                  properties.data.reassignmentInProgress ||
                                  reassignPartitions.isPending
                                }
                                aria-label={`Target broker IDs for partition ${partition.partition}`}
                                placeholder="1, 2, 3"
                              />
                            </td>
                            <td className="px-3 py-2 text-fg-muted">
                              {partitionState(partition)}
                            </td>
                          </tr>
                        )
                      })}
                    </tbody>
                  </table>
                </div>

                <div className="mt-3 flex items-center justify-between gap-3">
                  <p className="max-w-2xl text-xs leading-relaxed text-fg-subtle">
                    Use unique, non-negative broker IDs separated by commas. The first broker is the
                    preferred leader order supplied to Kafka.
                  </p>
                  <button
                    type="button"
                    className={buttonClass}
                    disabled={
                      properties.data.reassignmentInProgress ||
                      invalidAssignment ||
                      assignmentRequests.length === 0 ||
                      reassignPartitions.isPending
                    }
                    onClick={() => setConfirmReassignment(true)}
                  >
                    {assignmentRequests.length === 0 ? 'Reassign partitions' : 'Reassign '}
                    {assignmentRequests.length > 0 && assignmentRequests.length}{' '}
                    partition{assignmentRequests.length === 1 ? '' : 's'}
                  </button>
                </div>
              </section>
            </div>
          )}
        </div>
      </Modal>

      <ConfirmDialog
        open={confirmPartitionIncrease}
        title="Increase the partition count?"
        body={
          <>
            This raises <strong className="font-mono">{topicName}</strong> from{' '}
            {properties.data?.partitionCount ?? 'the current count'} to{' '}
            <strong>{parsedPartitionCount}</strong> partitions. Kafka cannot reverse this.
          </>
        }
        confirmLabel="Increase partitions"
        destructive
        busy={increasePartitions.isPending}
        onConfirm={applyPartitionIncrease}
        onCancel={() => setConfirmPartitionIncrease(false)}
      />

      <ConfirmDialog
        open={confirmReassignment}
        title="Reassign topic replicas?"
        body={
          <>
            Kafka will move replicas for {assignmentRequests.length} partition
            {assignmentRequests.length === 1 ? '' : 's'} on{' '}
            <strong className="font-mono">{topicName}</strong>. The broker must copy data to the target
            brokers; completion is asynchronous and consumes cluster network and disk I/O.
          </>
        }
        confirmLabel="Start reassignment"
        destructive
        busy={reassignPartitions.isPending}
        onConfirm={applyReassignment}
        onCancel={() => setConfirmReassignment(false)}
      />
    </>
  )
}

function OverviewTab({
  properties,
  refreshing,
  onRefresh,
}: {
  properties: NonNullable<ReturnType<typeof useTopicProperties>['data']>
  refreshing: boolean
  onRefresh: () => void
}) {
  const activeReassignments = properties.partitions.filter(
    (partition) => partition.targetReplicaBrokerIds.length > 0,
  )
  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
          <Summary label="Partitions" value={properties.partitionCount} />
          <Summary label="Replication factor" value={properties.replicationFactor ?? 'mixed'} />
          <Summary label="Effective configs" value={properties.configs.length} />
          <Summary label="Topic type" value={properties.internal ? 'internal' : 'user'} />
        </div>
        <button type="button" className={secondaryButtonClass} onClick={onRefresh}>
          <RefreshIcon size={14} className={refreshing ? 'animate-spin' : undefined} />
          {refreshing ? 'Refreshing…' : 'Refresh'}
        </button>
      </div>

      {activeReassignments.length > 0 && (
        <div className="flex items-start gap-2 rounded-lg border border-amber-200 bg-amber-50 p-3 text-xs text-amber-900 dark:border-amber-900/60 dark:bg-amber-950/40 dark:text-amber-100">
          <RefreshIcon size={14} className="mt-0.5 animate-spin" />
          <p>
            {activeReassignments.length} partition
            {activeReassignments.length === 1 ? ' is' : 's are'} moving replicas. This page is polling
            the admin API until the target lists clear.
          </p>
        </div>
      )}

      <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_18rem]">
        <section className="overflow-x-auto rounded-xl border border-line">
          <table className="w-full min-w-[38rem] text-left text-xs">
            <thead className="border-b border-line bg-surface-2/70 text-[11px] uppercase tracking-wide text-fg-subtle">
              <tr>
                <th className="px-3 py-2 font-medium">Partition</th>
                <th className="px-3 py-2 font-medium">Leader</th>
                <th className="px-3 py-2 font-medium">Replicas</th>
                <th className="px-3 py-2 font-medium">In sync</th>
                <th className="px-3 py-2 font-medium">Reassignment</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {properties.partitions.map((partition) => (
                <tr key={partition.partition}>
                  <td className="px-3 py-2 font-mono font-semibold text-fg">
                    {partition.partition}
                  </td>
                  <td className="px-3 py-2 font-mono text-fg-muted">
                    {partition.leaderBrokerId ?? 'unknown'}
                  </td>
                  <td className="px-3 py-2 font-mono text-fg-muted">
                    {partition.replicaBrokerIds.join(', ')}
                  </td>
                  <td className="px-3 py-2 font-mono text-fg-muted">
                    {partition.inSyncReplicaBrokerIds.join(', ')}
                  </td>
                  <td className="px-3 py-2">
                    {partition.targetReplicaBrokerIds.length > 0 ? (
                      <span className="font-mono text-amber-700 dark:text-amber-300">
                        → {partition.targetReplicaBrokerIds.join(', ')}
                      </span>
                    ) : (
                      <span className="text-fg-subtle">none</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>

        <section className="rounded-xl border border-line p-3">
          <h3 className="text-xs font-semibold uppercase tracking-wide text-fg-subtle">
            Visible brokers
          </h3>
          <ul className="mt-2 space-y-2">
            {properties.brokers.map((broker) => (
              <li key={broker.id} className="rounded-lg bg-surface-2 p-2.5">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-xs font-semibold text-fg">{broker.id}</span>
                  {broker.rack && (
                    <span className="rounded bg-surface px-1.5 py-0.5 text-[10px] text-fg-subtle ring-1 ring-inset ring-line">
                      rack {broker.rack}
                    </span>
                  )}
                </div>
                <p className="mt-1 truncate font-mono text-[11px] text-fg-subtle">
                  {broker.host}:{broker.port}
                </p>
              </li>
            ))}
          </ul>
        </section>
      </div>

      <div className="flex items-start gap-2 rounded-lg bg-surface-2 px-3 py-2.5 text-xs leading-relaxed text-fg-subtle">
        <InfoIcon size={14} className="mt-0.5 shrink-0" />
        <p>{properties.note ?? properties.message}</p>
      </div>
    </div>
  )
}

function Summary({ label, value }: { label: string; value: string | number }) {
  return (
    <div className="min-w-32 rounded-xl border border-line bg-surface-2/60 px-3 py-2.5">
      <p className="text-[10px] font-medium uppercase tracking-wide text-fg-subtle">{label}</p>
      <p className="mt-1 text-lg font-semibold tabular-nums text-fg">{value}</p>
    </div>
  )
}

function partitionState(partition: TopicPartitionProperties) {
  if (partition.targetReplicaBrokerIds.length === 0) return 'Ready'
  const adding = partition.addingReplicaBrokerIds.length
  const removing = partition.removingReplicaBrokerIds.length
  return `${adding} adding / ${removing} removing`
}
