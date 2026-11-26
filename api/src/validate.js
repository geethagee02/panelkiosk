export const TYPES = ['alarm', 'state', 'note'];
export const MAX_MESSAGE = 280;

/** Same rules as OfflineQueueRules.validate in the Android app. Returns an error string or null. */
export function validateEvent(body) {
  if (body === null || typeof body !== 'object' || Array.isArray(body)) return 'body must be a JSON object';
  const { clientId, machineId, type, message, severity, createdAt } = body;
  if (typeof clientId !== 'string' || clientId.trim() === '' || clientId.length > 64) return 'clientId is required';
  if (typeof machineId !== 'string' || machineId.trim() === '' || machineId.length > 64) return 'machineId is required';
  if (!TYPES.includes(type)) return `type must be one of ${TYPES.join(', ')}`;
  if (typeof message !== 'string') return 'message must be a string';
  const text = message.trim();
  if (type === 'alarm' && text === '') return 'an alarm needs a message';
  if (text === '') return 'message is empty';
  if (text.length > MAX_MESSAGE) return `message is longer than ${MAX_MESSAGE} characters`;
  if (!Number.isInteger(severity) || severity < 0 || severity > 3) return 'severity must be an integer 0..3';
  if (type === 'alarm' && severity === 0) return 'an alarm needs severity 1..3';
  if (!Number.isInteger(createdAt) || createdAt <= 0) return 'createdAt must be epoch milliseconds';
  return null;
}
