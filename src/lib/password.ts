export interface PasswordConfig {
  hash: string
  salt: string
  iterations: number
}

const DEFAULT_ITERATIONS = 120000
const SALT_BYTES = 16

function bytesToBase64(bytes: Uint8Array): string {
  let binary = ''
  for (const byte of bytes) {
    binary += String.fromCharCode(byte)
  }
  return btoa(binary)
}

function base64ToBytes(value: string): Uint8Array<ArrayBuffer> {
  const binary = atob(value)
  const bytes = new Uint8Array(binary.length)
  for (let index = 0; index < binary.length; index += 1) {
    bytes[index] = binary.charCodeAt(index)
  }
  return bytes
}

function randomSalt(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(SALT_BYTES))
  return bytesToBase64(bytes)
}

function timingSafeEqual(a: Uint8Array, b: Uint8Array): boolean {
  if (a.length !== b.length) return false
  let difference = 0
  for (let index = 0; index < a.length; index += 1) {
    difference |= a[index] ^ b[index]
  }
  return difference === 0
}

async function deriveHash(
  password: string,
  saltBase64: string,
  iterations: number,
): Promise<string> {
  if (!crypto?.subtle) {
    throw new Error('当前环境不支持密码加密')
  }
  const material = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(password),
    'PBKDF2',
    false,
    ['deriveBits'],
  )
  const bits = await crypto.subtle.deriveBits(
    {
      name: 'PBKDF2',
      salt: base64ToBytes(saltBase64),
      iterations,
      hash: 'SHA-256',
    },
    material,
    256,
  )
  return bytesToBase64(new Uint8Array(bits))
}

export async function createPasswordConfig(password: string): Promise<PasswordConfig> {
  const salt = randomSalt()
  const iterations = DEFAULT_ITERATIONS
  const hash = await deriveHash(password, salt, iterations)
  return { hash, salt, iterations }
}

export async function verifyPassword(
  password: string,
  salt: string,
  iterations: number,
  expectedHash: string,
): Promise<boolean> {
  const hash = await deriveHash(password, salt, iterations)
  return timingSafeEqual(base64ToBytes(hash), base64ToBytes(expectedHash))
}
