import type { MessageType, QueueMessage } from '../../api/types'
import type { ProviderCaveat } from './ProviderCaveats'

/** A browsed message reduced to what the send form can carry, plus what it cannot. */
export interface ResendDraft {
  /** New on every click, so resending the same message again reloads it over edits. */
  nonce: number
  sourceMessageId: string
  payload: string
  properties: Record<string, string>
  key: string | null
  messageType: MessageType | null
  notCarried: { name: string; reason: 'BROKER_ASSIGNED' | 'NOT_SETTABLE' }[]
  bodyNote: string | null
}

// Assigned afresh on every send, so copying them is meaningless.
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

// Written by the broker, not the producer; some providers reject a client that sets them.
// JMSXGroupID / JMSXGroupSeq are left out on purpose: producers set those.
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

// Settable by a producer but not by this form; a value equal to the send's default is not flagged.
const NOT_SETTABLE_DEFAULTS: Record<string, string | null> = {
  JMSCorrelationID: null,
  JMSType: null,
  JMSReplyTo: null,
  JMSPriority: '4',
  JMSDeliveryMode: 'PERSISTENT',
  JMSExpiration: '0',
}

// A null body (ObjectMessage, StreamMessage, Kafka tombstone) or a truncated one cannot be reproduced.
export function canResend(fullBody: string | null, stillTruncated: boolean): boolean {
  return fullBody != null && !stillTruncated
}

function looksLikeBytes(message: QueueMessage): boolean {
  // `type` is the class name only when no JMSType was set, so the server's body note is checked too.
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
      notCarried.push({ name, reason: 'NOT_SETTABLE' })
    }
  }

  const carriedProperties: Record<string, string> = {}
  for (const [name, value] of Object.entries(properties)) {
    if (BROKER_SET_PROPERTIES.has(name)) {
      notCarried.push({ name, reason: 'BROKER_ASSIGNED' })
    } else {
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
