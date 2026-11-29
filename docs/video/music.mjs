// Synthesizes the promo's soundtrack: an original upbeat 120 BPM track plus sound effects
// timed to the video (a whoosh at each scene change, a click on each tap, the logo's pop and snap).
// No samples or outside audio: every sound is generated here.
// usage: node music.mjs out.wav

import { writeFileSync } from 'node:fs'

const SR = 44100
const LENGTH = 51
const N = SR * LENGTH
const L = new Float32Array(N)
const R = new Float32Array(N)

// When things happen in the video, measured from its frames (seconds)
const DROP = 2.87 // the opening line arrives; the beat starts
const SCENES = [2.87, 6.8, 10.2, 14.43, 18.27, 21.87, 25.2, 29.13, 32.77, 36.37, 39.77, 43.8]
const TAPS = [11.53, 12.62, 19.7, 30.45, 34.1]
const BREAK = [36.37, 39.77] // the dark-mode scene: drums drop out
const END = 43.8 // the end card: one last chord

const BEAT = 0.5
const BAR = BEAT * 4

// ---------- helpers ----------

const midi = (m) => 440 * 2 ** ((m - 69) / 12)
let seed = 7
const noise = () => {
  seed = (seed * 1664525 + 1013904223) >>> 0
  return seed / 2 ** 31 - 1
}
function add(t, buf, pan = 0, gain = 1) {
  const start = Math.round(t * SR)
  const gl = gain * Math.cos(((pan + 1) * Math.PI) / 4)
  const gr = gain * Math.sin(((pan + 1) * Math.PI) / 4)
  for (let i = 0; i < buf.length; i++) {
    const j = start + i
    if (j < 0 || j >= N) continue
    L[j] += buf[i] * gl
    R[j] += buf[i] * gr
  }
}
const env = (i, len, a, d) => {
  const t = i / SR
  const att = Math.min(1, t / a)
  return att * Math.exp(-t / d) * Math.min(1, (len - i) / (SR * 0.01))
}
function lowpass(buf, cutoff) {
  const k = 1 - Math.exp((-2 * Math.PI * cutoff) / SR)
  let y = 0
  for (let i = 0; i < buf.length; i++) buf[i] = y += k * (buf[i] - y)
  return buf
}
function highpass(buf, cutoff) {
  const k = 1 - Math.exp((-2 * Math.PI * cutoff) / SR)
  let y = 0
  for (let i = 0; i < buf.length; i++) {
    y += k * (buf[i] - y)
    buf[i] -= y
  }
  return buf
}
const inBreak = (t) => t >= BREAK[0] && t < BREAK[1]

// ---------- instruments ----------

function kick() {
  const len = Math.round(SR * 0.42)
  const b = new Float32Array(len)
  let ph = 0
  for (let i = 0; i < len; i++) {
    const t = i / SR
    ph += (2 * Math.PI * (48 + 110 * Math.exp(-t * 28))) / SR
    b[i] = Math.sin(ph) * Math.exp(-t * 7.5) + (i < 120 ? noise() * 0.25 : 0)
  }
  return b
}
function clap() {
  const len = Math.round(SR * 0.25)
  const b = new Float32Array(len)
  for (let i = 0; i < len; i++) {
    const t = i / SR
    const bursts = t < 0.03 ? 0.6 + 0.4 * Math.sin(t * 2 * Math.PI * 100) : 1
    b[i] = noise() * Math.exp(-t * 18) * bursts
  }
  return highpass(lowpass(b, 5000), 900)
}
function hat(open = false) {
  const len = Math.round(SR * (open ? 0.18 : 0.06))
  const b = new Float32Array(len)
  for (let i = 0; i < len; i++) b[i] = noise() * Math.exp((-i / SR) * (open ? 22 : 70))
  return highpass(b, 7000)
}
function bass(note, dur) {
  const len = Math.round(SR * dur)
  const b = new Float32Array(len)
  const f = midi(note)
  for (let i = 0; i < len; i++) {
    const t = i / SR
    const saw = 2 * ((t * f) % 1) - 1
    b[i] = (Math.sin(2 * Math.PI * f * t) * 0.8 + saw * 0.35) * env(i, len, 0.004, 0.22)
  }
  return lowpass(b, 900)
}
function pluck(note, dur = 0.3) {
  const len = Math.round(SR * dur)
  const b = new Float32Array(len)
  const f = midi(note)
  for (let i = 0; i < len; i++) {
    const t = i / SR
    const tri = 1 - 4 * Math.abs(((t * f + 0.25) % 1) - 0.5)
    b[i] = (tri * 0.7 + Math.sin(4 * Math.PI * f * t) * 0.25) * env(i, len, 0.002, 0.09)
  }
  return b
}
function bell(note, dur = 1.2) {
  const len = Math.round(SR * dur)
  const b = new Float32Array(len)
  const f = midi(note)
  for (let i = 0; i < len; i++) {
    const t = i / SR
    b[i] = (Math.sin(2 * Math.PI * f * t) + 0.35 * Math.sin(2 * Math.PI * f * 2.76 * t) * Math.exp(-t * 6)) * env(i, len, 0.003, 0.35)
  }
  return b
}
function pad(notes, dur, attack = 0.25) {
  const len = Math.round(SR * dur)
  const b = new Float32Array(len)
  for (const n of notes) {
    for (const det of [-0.08, 0.08]) {
      const f = midi(n + det)
      for (let i = 0; i < len; i++) {
        const t = i / SR
        const saw = 2 * ((t * f + det) % 1) - 1
        const a = Math.min(1, t / attack) * Math.min(1, (len - i) / (SR * 0.3))
        b[i] += saw * a * 0.12
      }
    }
  }
  return lowpass(lowpass(b, 1800), 2400)
}
function whoosh(dur = 0.7) {
  const len = Math.round(SR * dur)
  const b = new Float32Array(len)
  let y = 0
  let z = 0
  for (let i = 0; i < len; i++) {
    const p = i / len
    const cutoff = 300 + 5200 * Math.sin(Math.PI * Math.min(1, p * 1.25)) ** 2
    const k = 1 - Math.exp((-2 * Math.PI * cutoff) / SR)
    y += k * (noise() - y)
    z += k * (y - z)
    b[i] = z * Math.sin(Math.PI * p) ** 1.5 * 2.6
  }
  return b
}
function click() {
  const len = Math.round(SR * 0.05)
  const b = new Float32Array(len)
  for (let i = 0; i < len; i++) {
    const t = i / SR
    b[i] = (Math.sin(2 * Math.PI * 2200 * t) * 0.6 + noise() * 0.4) * Math.exp(-t * 120)
  }
  return b
}
function riser(dur) {
  const len = Math.round(SR * dur)
  const b = new Float32Array(len)
  let y = 0
  for (let i = 0; i < len; i++) {
    const p = i / len
    const k = 1 - Math.exp((-2 * Math.PI * (400 + 7000 * p * p)) / SR)
    y += k * (noise() - y)
    b[i] = y * p * p * 0.9
  }
  return b
}

// ---------- the score ----------

// C – G – Am – F, one bar each
const CHORDS = [
  { root: 36, notes: [60, 64, 67, 72] },
  { root: 43, notes: [59, 62, 67, 71] },
  { root: 45, notes: [60, 64, 69, 72] },
  { root: 41, notes: [60, 65, 69, 72] },
]
const chordAt = (t) => CHORDS[Math.floor(Math.max(0, t - DROP) / BAR) % 4]

// Intro: a soft swell, the coin's pop and snap, a bell for each letter, a riser into the beat
add(0, pad([60, 64, 67], DROP + 0.2, 1.2), 0, 0.5)
add(0.03, bell(84, 0.6), 0.1, 0.35) // the coin pops in
add(0.42, whoosh(0.4), -0.2, 0.25) // the halves split
add(1.05, kick(), 0, 0.55) // and snap together
add(1.05, click(), 0, 0.5)
const LETTERS = [72, 74, 76, 79, 81, 84, 86, 88, 91, 93, 96]
LETTERS.forEach((n, i) => add(1.15 + i * 0.045, bell(n, 0.8), (i / 10) * 1.2 - 0.6, 0.1))
add(1.7, bell(79, 1.2), 0, 0.12) // the tagline
add(DROP - 1.2, riser(1.2), 0, 0.35)

// The groove, from the drop to the end card
for (let t = DROP; t < END - 0.01; t += BEAT / 2) {
  const step = Math.round((t - DROP) / (BEAT / 2)) // 8th notes
  const beatInBar = Math.floor(step / 2) % 4
  const offbeat = step % 2 === 1
  const chord = chordAt(t)
  const brk = inBreak(t)

  if (!offbeat && !brk) add(t, kick(), 0, 0.9)
  if (!offbeat && (beatInBar === 1 || beatInBar === 3) && !brk) add(t, clap(), 0.05, 0.42)
  if (offbeat) add(t, hat(step % 8 === 7), 0.35, brk ? 0.1 : 0.22)
  if (!brk) add(t, bass(offbeat ? chord.root + 12 : chord.root, BEAT / 2), 0, offbeat ? 0.3 : 0.42)
}
// Pads, one chord per bar
for (let t = DROP; t < END; t += BAR) add(t, pad(chordAt(t + 0.01).notes, BAR + 0.05, 0.08), 0, inBreak(t) ? 0.42 : 0.3)
// A plucked arpeggio in 16ths from the second scene on, quieter in the break
const ARP = [0, 2, 1, 3, 2, 1, 3, 2]
for (let t = SCENES[1]; t < END - 0.01; t += BEAT / 4) {
  const step = Math.round((t - DROP) / (BEAT / 4))
  const chord = chordAt(t)
  add(t, pluck(chord.notes[ARP[step % 8]] + 12, 0.25), step % 2 ? 0.45 : -0.45, inBreak(t) ? 0.16 : 0.11)
}
// Fill into the end card
add(END - 1.0, riser(1.0), 0, 0.3)

// The end card: one bright chord that rings out
add(END, kick(), 0, 0.9)
add(END, pad([48, 60, 64, 67, 72, 76], LENGTH - END, 0.02), 0, 0.42)
;[72, 76, 79, 84].forEach((n, i) => add(END + i * 0.07, bell(n, 3), i % 2 ? 0.3 : -0.3, 0.16))
add(END, bass(36, 2.5), 0, 0.5)

// Sound effects on top
SCENES.slice(1).forEach((t, i) => add(t - 0.12, whoosh(0.75), i % 2 ? 0.35 : -0.35, 0.38))
TAPS.forEach((t) => add(t, click(), 0, 0.42))

// ---------- master: fade out, soft clip, 16-bit WAV ----------

let peak = 0
for (let i = 0; i < N; i++) peak = Math.max(peak, Math.abs(L[i]), Math.abs(R[i]))
const fadeFrom = (LENGTH - 2.5) * SR
const out = Buffer.alloc(44 + N * 4)
out.write('RIFF', 0)
out.writeUInt32LE(36 + N * 4, 4)
out.write('WAVEfmt ', 8)
out.writeUInt32LE(16, 16)
out.writeUInt16LE(1, 20)
out.writeUInt16LE(2, 22)
out.writeUInt32LE(SR, 24)
out.writeUInt32LE(SR * 4, 28)
out.writeUInt16LE(4, 32)
out.writeUInt16LE(16, 34)
out.write('data', 36)
out.writeUInt32LE(N * 4, 40)
for (let i = 0; i < N; i++) {
  const fade = i > fadeFrom ? Math.cos(((i - fadeFrom) / (N - fadeFrom)) * (Math.PI / 2)) : 1
  const s = (x) => Math.tanh((x / peak) * 1.4) * 0.92 * fade
  out.writeInt16LE(Math.round(s(L[i]) * 32767), 44 + i * 4)
  out.writeInt16LE(Math.round(s(R[i]) * 32767), 46 + i * 4)
}
writeFileSync(process.argv[2] ?? 'music.wav', out)
console.log('wrote', process.argv[2] ?? 'music.wav')
