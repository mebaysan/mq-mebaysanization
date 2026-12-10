import type { MessageType, QueueMessage } from '../../api/types'
import type { ProviderCaveat } from './ProviderCaveats'

/**
 * A browsed message turned into what the send form can actually carry, plus an honest account of what
 * it cannot.
 *
 * <p>"Resend" here means "load a copy into the composer", never "send it again as-is". The send form
 * writes a body, custom properties (record headers on Kafka), a Kafka key and a JMS body type — and
 * nothing else. A browsed message carries more than that: header fields the broker stamps on every
 * send (message id, timestamp, offset) and JMS header fields this form has no input for (correlation
 * id, JMSType, priority, delivery mode, reply-to, expiry). Pretending those travel would make the
 * resent message look like a faithful copy when it is not, so they are named in `notCarried` and the
 * form says so above the body.
 */
export interface ResendDraft {
  /** Changes on every click, so loading the same message twice re-applies it over any edits. */
  nonce: number
  /** The browsed message's id, shown in the banner so the user knows where the form came from. */
  sourceMessageId: string
  payload: string
  properties: Record<string, string>
  /** Kafka only; null elsewhere. */
  key: string | null
  /** JMS only; null on Kafka, which has no body-type choice. */
  messageType: MessageType | null
  /**
   * Header (and broker-set property) names on the original that the resend will not reproduce, with
   * why. Empty when none.
   */
  notCarried: { name: string; reason: 'BROKER_ASSIGNED' | 'NOT_SETTABLE' }[]
  /** The browse's own note on the body (e.g. "Bytes message … shown decoded as UTF-8"), or null. */
  bodyNote: string | null
}

/**
 * Header fields every send gets afresh from the broker or the client library. Copying them is not
 * merely unsupported, it is meaningless — a new message gets a new id, a new offset, a new timestamp.
 */
const BROKER_ASSIGNED = new Set([
  'JMSMessageID',
  'JMSTimestamp',
  'JMSRedelivered',
  'JMSDestination',
  'KafkaTopic',
  'KafkaPartition',
  'KafkaOffset',
  'KafkaTimestamp',
  'KafkaTimestampType',
  'KafkaSerializedValueSize',
])

/**
 * Properties the broker or client library writes onto a message itself. They come back from a browse
 * looking like any other property, but copying one into the send form would have the resend claim a
 * delivery count, a put time or a connection it never had — and some providers refuse a client that
 * sets them. JMSXGroupID / JMSXGroupSeq are deliberately absent: those a producer sets on purpose.
 */
const BROKER_SET_PROPERTIES = new Set([
  'JMSXDeliveryCount',
  'JMSXUserID',
  'JMSXAppID',
  'JMSXProducerTXID',
  'JMSXConsumerTXID',
  'JMSXRcvTimestamp',
  'JMSXState',
  'JMS_IBM_PutDate',
  'JMS_IBM_PutTime',
  'JMS_IBM_PutApplType',
  '__AMQ_CID',
])

/**
 * JMS header fields a producer may set, but the send form has no input for. A value equal to what the
 * send would produce anyway is not worth warning about, so the defaults are listed alongside.
 * `JMSExpiration` is 0 for "never expires"; anything else means the original had a time-to-live.
 */
const NOT_SETTABLE_DEFAULTS: Record<string, string | null> = {
  JMSCorrelationID: null,
  JMSType: null,
  JMSReplyTo: null,
  JMSPriority: '4',
  JMSDeliveryMode: 'PERSISTENT',
  JMSExpiration: '0',
}

/** True when the body the browse gave back can be put on the form without changing what it says. */
export function canResend(fullBody: string | null, stillTruncated: boolean): boolean {
  // A null body is an ObjectMessage, StreamMessage or Kafka tombstone: nothing the form can reproduce,
  // and an empty textarea would quietly send an empty text message in its place.
  // A truncated body would resend the first N bytes as if they were the whole message.
  return fullBody != null && !stillTruncated
}

function looksLikeBytes(message: QueueMessage): boolean {
  // The view's `type` is the class name only when the sender set no JMSType, so the server's own body
  // note is checked too; both are written by MessageMapper, not guessed from the payload.
  return (
    (message.type?.endsWith('BytesMessage') ?? false) ||
    (message.note?.startsWith('Bytes message') ?? false)
  )
}

export function draftFromMessage(
  message: QueueMessage,
  fullBody: string,
  headers: Record<string, string>,
  properties: Record<string, string>,
  caveat: ProviderCaveat,
): ResendDraft {
  const notCarried: ResendDraft['notCarried'] = []
  for (const [name, value] of Object.entries(headers)) {
    if (name === 'KafkaKey' && caveat.hasMessageKey) continue
    if (BROKER_ASSIGNED.has(name)) {
      notCarried.push({ name, reason: 'BROKER_ASSIGNED' })
    } else if (name in NOT_SETTABLE_DEFAULTS) {
      if (value != null && value !== NOT_SETTABLE_DEFAULTS[name]) {
        notCarried.push({ name, reason: 'NOT_SETTABLE' })
      }
    } else {
      // A header this file has never heard of: say it is not carried rather than assume either way.
      notCarried.push({ name, reason: 'NOT_SETTABLE' })
    }
  }

  const carriedProperties: Record<string, string> = {}
  for (const [name, value] of Object.entries(properties)) {
    if (BROKER_SET_PROPERTIES.has(name)) {
      notCarried.push({ name, reason: 'BROKER_ASSIGNED' })
    } else {
      // Browse values can be null (a property set to null); the form's rows are strings.
      carriedProperties[name] = value ?? ''
    }
  }

  return {
    nonce: Date.now() + Math.random(),
    sourceMessageId: message.messageId,
    payload: fullBody,
    properties: carriedProperties,
    key: caveat.hasMessageKey ? (headers.KafkaKey ?? null) : null,
    messageType: caveat.hasMessageType ? (looksLikeBytes(message) ? 'BYTES' : 'TEXT') : null,
    notCarried,
    bodyNote: message.note,
  }
}
