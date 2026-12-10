import { useEffect, useRef, useState } from 'react'

import { ApiError } from '../../api/client'
import { useSendMessage } from '../../api/queue'
import {
  useForgetRequest,
  useSaveRequest,
  useSavedRequests,
  type RequestPayload,
} from '../../api/savedRequests'
import type { MessageType, SavedRequest, TargetClient } from '../../api/types'
import { KeyValueEditor, type KeyValueRow } from '../../components/KeyValueEditor'
import { buttonClass, cardClass, inputClass, secondaryButtonClass } from '../../components/Primitives'
import { ChevronRightIcon, PlusIcon, StarIcon, TrashIcon } from '../../components/icons'
import { useToast } from '../../components/ToastProvider'
import type { ProviderCaveat } from './ProviderCaveats'
import type { ResendDraft } from './resend'

/**
 * Above the body after a Resend: where the form came from, and — the point of it — which of the
 * original's header fields the resend will not reproduce. Without this the form would read as a
 * faithful copy of the message, and it is not one.
 */
function ResendBanner({ draft, onDismiss }: { draft: ResendDraft; onDismiss: () => void }) {
  const assigned = draft.notCarried.filter((entry) => entry.reason === 'BROKER_ASSIGNED')
  const unsettable = draft.notCarried.filter((entry) => entry.reason === 'NOT_SETTABLE')
  const names = (entries: ResendDraft['notCarried']) => entries.map((entry) => entry.name).join(', ')
  return (
    <div className="mb-3 rounded-lg border border-brand-200 bg-brand-50/60 px-3 py-2 text-xs text-fg-muted dark:border-brand-800 dark:bg-brand-900/30">
      <div className="flex items-start justify-between gap-2">
        <p>
          Loaded from message <span className="break-all font-mono text-fg">{draft.sourceMessageId}</span>.
          Edit anything below, then send — nothing goes out until you press <strong>Send message</strong>.
        </p>
        <button
          type="button"
          onClick={onDismiss}
          className="shrink-0 font-medium text-brand-700 hover:underline"
          title="Hide this note (the form keeps its contents)"
        >
          Dismiss
        </button>
      </div>
      {assigned.length > 0 && (
        <p className="mt-1">
          Assigned afresh by the broker on every send, so not copied: <span className="font-mono">{names(assigned)}</span>.
        </p>
      )}
      {unsettable.length > 0 && (
        <p className="mt-1 text-amber-800 dark:text-amber-300">
          This form cannot set <span className="font-mono">{names(unsettable)}</span>, so the resent
          message goes without the original's values for them.
        </p>
      )}
      {draft.bodyNote && <p className="mt-1">Original body: {draft.bodyNote}</p>}
    </div>
  )
}

/**
 * One labelled row of mutually exclusive pills.
 *
 * The label is visible, not only an `aria-label`: there are two of these on the form now, and two
 * unlabelled rows of pills sitting on top of each other say nothing about which is which.
 */
function ToggleGroup<T extends string>({
  label,
  value,
  options,
  onChange,
}: {
  label: string
  value: T
  options: { value: T; label: string }[]
  onChange: (value: T) => void
}) {
  return (
    <div className="flex flex-wrap items-center gap-2">
      <span className="text-xs font-medium uppercase tracking-wide text-fg-subtle">{label}</span>
      <div className="flex items-center gap-1" role="group" aria-label={label}>
        {options.map((option) => (
          <button
            key={option.value}
            type="button"
            onClick={() => onChange(option.value)}
            aria-pressed={value === option.value}
            className={`rounded-lg px-2 py-1 text-xs font-medium ${
              value === option.value
                ? 'bg-brand-600 text-white'
                : 'border border-line bg-surface text-fg-muted hover:bg-hover'
            }`}
          >
            {option.label}
          </button>
        ))}
      </div>
    </div>
  )
}

/** First line of a body, clipped — enough to recognise which request a row is without unfolding it. */
function preview(body: string): string {
  const firstLine = body.replace(/\s+/g, ' ').trim()
  return firstLine.length > 60 ? `${firstLine.slice(0, 60)}…` : firstLine || '(empty body)'
}

/** A saved request's own time, for the recent rows. Locale short time; the date is rarely the point. */
function formatTime(at: string): string {
  const parsed = new Date(at)
  return Number.isNaN(parsed.getTime())
    ? ''
    : parsed.toLocaleString(undefined, { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

/**
 * The remembered requests for this destination: the ones saved under a name, and the recent history of
 * what was sent. Clicking one loads it back into the form; the bin forgets it.
 */
function RememberedRequests({
  entries,
  onLoad,
  onForget,
  forgetting,
}: {
  entries: SavedRequest[]
  onLoad: (request: SavedRequest) => void
  onForget: (id: number) => void
  forgetting: boolean
}) {
  const named = entries.filter((entry) => entry.named)
  const recent = entries.filter((entry) => !entry.named)

  const row = (entry: SavedRequest) => (
    <li key={entry.id} className="group flex items-center gap-2 rounded-md px-2 py-1 hover:bg-hover">
      <button
        type="button"
        onClick={() => onLoad(entry)}
        className="flex min-w-0 flex-1 items-center gap-2 text-left"
        title="Load this request into the form"
      >
        {entry.named ? (
          <StarIcon size={12} fill="currentColor" className="shrink-0 text-amber-500" />
        ) : (
          <span className="shrink-0 text-[10px] tabular-nums text-fg-subtle">
            {formatTime(entry.createdAt)}
          </span>
        )}
        <span className="min-w-0 flex-1 truncate font-mono text-xs text-fg-muted">
          {entry.named ? entry.label : preview(entry.payload)}
        </span>
      </button>
      <button
        type="button"
        onClick={() => onForget(entry.id)}
        disabled={forgetting}
        className="shrink-0 rounded p-1 text-fg-subtle opacity-0 transition-opacity hover:text-rose-600 group-hover:opacity-100 disabled:opacity-50"
        aria-label="Forget this request"
        title="Forget this request"
      >
        <TrashIcon size={13} />
      </button>
    </li>
  )

  return (
    <div className="mb-3 rounded-lg border border-line bg-surface-2/40 p-2">
      {named.length > 0 && (
        <>
          <p className="px-1 pb-1 text-[11px] font-medium uppercase tracking-wide text-fg-subtle">
            Saved
          </p>
          <ul className="space-y-0.5">{named.map(row)}</ul>
        </>
      )}
      {recent.length > 0 && (
        <>
          <p className={`px-1 pb-1 text-[11px] font-medium uppercase tracking-wide text-fg-subtle ${named.length > 0 ? 'pt-2' : ''}`}>
            Recent
          </p>
          <ul className="space-y-0.5">{recent.map(row)}</ul>
        </>
      )}
    </div>
  )
}

export function SendPanel({
  connectionId,
  queueName,
  caveat,
  draft = null,
}: {
  connectionId: number
  queueName: string
  caveat: ProviderCaveat
  /** A message to load into the form (from a row's Resend button). Applied once per `nonce`. */
  draft?: ResendDraft | null
}) {
  const toast = useToast()
  const send = useSendMessage(connectionId, queueName)

  const [payload, setPayload] = useState('')
  const [key, setKey] = useState('')
  const [messageType, setMessageType] = useState<MessageType>('TEXT')
  const [targetClient, setTargetClient] = useState<TargetClient>('JMS')
  const [rows, setRows] = useState<KeyValueRow[]>([{ key: '', value: '' }])
  const [saveName, setSaveName] = useState('')
  // Collapsed by default: the message list is what a user comes to see, and the composer is a
  // deliberate action. It opens on demand and stays open across sends within the same destination.
  const [open, setOpen] = useState(false)

  // The draft is applied while rendering, not in an effect, keyed on its nonce: React's own pattern
  // for "reset state when a prop changes", and it avoids a frame showing the old contents. Applied once
  // per nonce, so the user's edits are not overwritten on the next render — but pressing Resend again,
  // even on the same message, gets a new nonce and reloads it.
  const [appliedNonce, setAppliedNonce] = useState<number | null>(null)
  const [banner, setBanner] = useState<ResendDraft | null>(null)
  if (draft && draft.nonce !== appliedNonce) {
    setAppliedNonce(draft.nonce)
    setBanner(draft)
    setPayload(draft.payload)
    setKey(draft.key ?? '')
    if (draft.messageType) setMessageType(draft.messageType)
    // The target client is deliberately left alone, for the reason given in submit(): it describes this
    // queue's reader, not the message, and a browse cannot tell which the original was put with.
    const entries = Object.entries(draft.properties)
    setRows(entries.length > 0 ? entries.map(([k, v]) => ({ key: k, value: v })) : [{ key: '', value: '' }])
    setOpen(true)
  }

  // The composer sits above the list, so the row that was clicked may be a long way down. Bring the
  // form into view and put the cursor in the body, which is what the user came to edit.
  const formRef = useRef<HTMLFormElement>(null)
  const bodyRef = useRef<HTMLTextAreaElement>(null)
  useEffect(() => {
    if (appliedNonce == null) return
    formRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    bodyRef.current?.focus({ preventScroll: true })
  }, [appliedNonce])

  // Only read the remembered requests once the composer is open — a collapsed panel needs none of them,
  // and the list would otherwise fetch for every destination just by being on the page.
  const requests = useSavedRequests(connectionId, queueName, open)
  const saveRequest = useSaveRequest(connectionId, queueName)
  const forgetRequest = useForgetRequest(connectionId, queueName)

  // The server refuses this combination outright rather than dropping the properties, so warn while
  // there is still something to fix. Not by hiding the rows: that would either discard what was typed
  // or produce a 400 whose cause is no longer on screen.
  const propertiesCannotTravel =
    caveat.hasTargetClient && targetClient === 'MQ' && rows.some((row) => row.key.trim() !== '')

  // The one place the form is read into a request, so send and save cannot drift apart. Null, not '',
  // for a provider without keys/types: the server rejects a non-null value outright rather than dropping
  // it, which is what makes "the key was honoured" always true when one is sent.
  const compose = (): RequestPayload => ({
    payload,
    properties: Object.fromEntries(
      rows.filter((row) => row.key.trim() !== '').map((row) => [row.key.trim(), row.value]),
    ),
    key: caveat.hasMessageKey ? key.trim() || null : null,
    messageType: caveat.hasMessageType ? messageType : null,
    targetClient: caveat.hasTargetClient ? targetClient : null,
  })

  /** Loads a remembered request back into the form, keeping fields the provider does not have. */
  const applyRequest = (request: SavedRequest) => {
    setPayload(request.payload)
    setKey(caveat.hasMessageKey ? (request.key ?? '') : '')
    if (caveat.hasMessageType && request.messageType) setMessageType(request.messageType)
    if (caveat.hasTargetClient && request.targetClient) setTargetClient(request.targetClient)
    const entries = Object.entries(request.properties)
    setRows(entries.length > 0 ? entries.map(([k, v]) => ({ key: k, value: v })) : [{ key: '', value: '' }])
    setBanner(null)
    setOpen(true)
  }

  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const composed = compose()

    send.mutate(composed, {
      onSuccess: (result) => {
        toast.success(`Sent. Message id ${result.messageId}`)
        // Record what was actually sent as a history entry — captured before the reset below, and fired
        // and forgotten: failing to remember a send must never look like the send itself failed.
        saveRequest.mutate({ ...composed })
        setPayload('')
        setKey('')
        setMessageType('TEXT')
        // The target client deliberately survives the reset. A message type describes this message;
        // the target client describes the reader of this queue, which does not change between sends.
        // Clearing it would put the MQRFH2 header back on the very next send, silently reproducing
        // the failure the user had just worked out how to avoid.
        setRows([{ key: '', value: '' }])
        setBanner(null)
      },
      onError: (err) => toast.error(err instanceof ApiError ? err.message : String(err)),
    })
  }

  const saveNamed = () => {
    const label = saveName.trim()
    if (label === '') return
    saveRequest.mutate(
      { ...compose(), label },
      {
        onSuccess: () => {
          toast.success(`Saved "${label}"`)
          setSaveName('')
        },
        onError: (err) => toast.error(err instanceof ApiError ? err.message : String(err)),
      },
    )
  }

  return (
    <form ref={formRef} onSubmit={submit} className={`scroll-mt-20 overflow-hidden ${cardClass}`}>
      <button
        type="button"
        onClick={() => setOpen((value) => !value)}
        aria-expanded={open}
        className="flex w-full items-center justify-between gap-2 px-4 py-3 text-left transition-colors duration-150 hover:bg-hover"
      >
        <span className="flex items-center gap-2 text-sm font-semibold text-fg">
          <span className="grid h-6 w-6 place-items-center rounded-md bg-brand-50 text-brand-600">
            <PlusIcon size={14} />
          </span>
          Send a message
        </span>
        <ChevronRightIcon
          size={16}
          className={`text-fg-subtle transition-transform duration-200 ${open ? 'rotate-90' : ''}`}
        />
      </button>

      {open && (
        <div className="animate-fade-in border-t border-line p-4">
          {requests.data && requests.data.length > 0 ? (
            <RememberedRequests
              entries={requests.data}
              onLoad={applyRequest}
              onForget={(id) => forgetRequest.mutate(id)}
              forgetting={forgetRequest.isPending}
            />
          ) : (
            // Shown so the feature is discoverable before anything has been sent: this is where sent and
            // saved requests will appear, ready to reload.
            <p className="mb-3 rounded-lg border border-dashed border-line bg-surface-2/40 px-3 py-2 text-xs text-fg-subtle">
              Messages you send here — and any you keep with “Save request” — collect below, ready to
              load again with one click.
            </p>
          )}

          {banner && <ResendBanner draft={banner} onDismiss={() => setBanner(null)} />}

          <textarea
            ref={bodyRef}
            className={`${inputClass} min-h-28 font-mono`}
            value={payload}
            onChange={(event) => setPayload(event.target.value)}
            placeholder="Message body"
          />

      {caveat.hasMessageType && (
        <div className="mt-2">
          <ToggleGroup
            label="Body type"
            value={messageType}
            options={[
              { value: 'TEXT', label: 'Text' },
              { value: 'BYTES', label: 'Bytes' },
            ]}
            onChange={setMessageType}
          />
          {messageType === 'BYTES' && (
            <p className="mt-1 text-xs text-fg-subtle">
              Sent as a JMS BytesMessage: the body above, UTF-8 encoded, written as raw bytes. Brokers
              convert this to an AMQP binary body, where a text message becomes an AMQP string — some
              AMQP 1.0 clients accept only the former.
            </p>
          )}
        </div>
      )}

      {caveat.hasTargetClient && (
        <div className="mt-2">
          <ToggleGroup
            label="IBM MQ header"
            value={targetClient}
            options={[
              { value: 'JMS', label: 'JMS (RFH2)' },
              { value: 'MQ', label: 'MQ (no header)' },
            ]}
            onChange={setTargetClient}
          />
          {targetClient === 'MQ' && (
            <p className="mt-1 text-xs text-fg-subtle">
              Put without an MQRFH2 header, so an application doing a native MQGET receives the body and
              nothing else. Choose this when a non-JMS reader fails to parse a message that looks
              perfectly fine here. Text puts it as MQSTR, converted to the reader's CCSID on request;
              Bytes puts it as MQFMT_NONE, which is byte-exact and never converted.
            </p>
          )}
        </div>
      )}

      {caveat.hasMessageKey && (
        <div className="mt-3">
          <span className="text-xs font-medium uppercase tracking-wide text-fg-subtle">Key</span>
          <input
            className={`${inputClass} mt-2 font-mono`}
            value={key}
            onChange={(event) => setKey(event.target.value)}
            placeholder="Optional"
          />
          <p className="mt-1 text-xs text-fg-subtle">
            Optional. Records sharing a key land on the same partition and stay in order relative to
            each other. Without one, Kafka spreads records across partitions.
          </p>
        </div>
      )}

      <div className="mt-3">
        <span className="text-xs font-medium uppercase tracking-wide text-fg-subtle">
          {caveat.propertiesLabel}
        </span>
        <div className="mt-2">
          <KeyValueEditor
            rows={rows}
            onChange={setRows}
            addLabel={caveat.hasMessageKey ? 'header' : 'property'}
          />
        </div>
        {propertiesCannotTravel && (
          <p className="mt-2 rounded-lg border border-amber-200 dark:border-amber-900/60 bg-amber-50 dark:bg-amber-950/40 px-3 py-2 text-xs text-amber-900 dark:text-amber-200">
            Custom properties travel in the MQRFH2 usr folder, and the MQ header setting is the
            instruction not to write an MQRFH2 at all. This send will be refused rather than dropping
            them: clear the rows above, or switch the header back to JMS.
          </p>
        )}
      </div>

          <div className="mt-4 flex flex-wrap items-center justify-end gap-2">
            {/* Save the current form under a name. Enter here saves rather than submitting the whole
                form, which would send an unintended message. */}
            <input
              className={`${inputClass} mt-0 w-40 py-1.5 text-xs`}
              value={saveName}
              onChange={(event) => setSaveName(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  event.preventDefault()
                  saveNamed()
                }
              }}
              placeholder="Save as… (name)"
              aria-label="Name to save this request under"
              maxLength={120}
            />
            <button
              type="button"
              onClick={saveNamed}
              disabled={saveName.trim() === '' || saveRequest.isPending}
              className={secondaryButtonClass}
            >
              Save request
            </button>
            <button type="submit" className={buttonClass} disabled={send.isPending}>
              {send.isPending ? 'Sending…' : 'Send message'}
            </button>
          </div>
        </div>
      )}
    </form>
  )
}
