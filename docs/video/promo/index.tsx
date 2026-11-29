import { Fragment } from 'react'
import { Phone, Stage, Window, type Act } from '../../kit'
import './promo.css'

// SplitLedger's promo: one feature per scene, in the style of an app launch
// video. A bold headline builds word by word on one side; a real app screen
// rides in on a tilted phone on the other, does its one thing (a tap, a
// scroll, a sheet opening), then the next scene pushes it out. The screens are
// real captures of the app (docs/video/capture.mjs), not mock-ups.

const img = (name: string) => new URL(`./screens/${name}.png`, import.meta.url).href

type Tap = { x: number; y: number; n: number }
type S = {
  scene: number
  steps: Record<number, number>
  scrolls: Record<number, number>
  tap: Tap | null
}

type Feature = {
  title: string
  accent: string
  sub: string
  side: 'left' | 'right'
  screens: string[]
  /** For a scrolling full page: the screen whose tab bar stays pinned over it */
  bar?: string
}

// Scene 0 is the logo intro, 1 the opening line, 2 to 10 the features,
// 11 phone and web, 12 the end card.
const FEATURES: Record<number, Feature> = {
  2: { title: 'Every group,', accent: 'at a glance', sub: "See what you're owed and what you owe, across trips, flats and teams.", side: 'right', screens: ['groups'] },
  3: { title: 'Add a bill', accent: 'in seconds', sub: 'Split it equally or by exact amounts, with every share worked out as you type.', side: 'left', screens: ['add-0', 'add-1', 'add-2'] },
  4: { title: 'Settle up in the', accent: 'fewest payments', sub: 'SplitLedger works out who pays whom, so nobody has to chase anybody.', side: 'right', screens: ['group-full'], bar: 'group' },
  5: { title: 'One line', accent: 'per person', sub: 'What you owe and are owed, combined across every group you share.', side: 'left', screens: ['payments', 'payments-open'] },
  6: { title: 'Every change,', accent: 'on record', sub: 'Who added, paid or edited what, in every group or just one.', side: 'right', screens: ['activity-full'], bar: 'activity' },
  7: { title: 'Your own money,', accent: 'too', sub: 'Track income and spending by category, week by week, month by month.', side: 'left', screens: ['money-full'], bar: 'money' },
  8: { title: 'Know where', accent: 'it went', sub: 'Your share of group spending by day, week and month, with a budget.', side: 'right', screens: ['money', 'spending-month'] },
  9: { title: 'Bring everyone in', accent: 'with a link', sub: 'Share an invite, and friends join straight into the group.', side: 'left', screens: ['group', 'invite'] },
  10: { title: 'Easy on the eyes', accent: 'at night', sub: 'Every screen comes in light and dark.', side: 'right', screens: ['dark-group'] },
}

const LAST = 12
const initial: S = { scene: 0, steps: {}, scrolls: {}, tap: null }
const POSTER: S = { ...initial, scene: 2 }

async function tap(a: Act<S>, x: number, y: number) {
  await a.set((s) => ({ tap: { x, y, n: (s.tap?.n ?? 0) + 1 } }))
  await a.wait(260)
}
const step = (a: Act<S>, scene: number, value: number) => a.set((s) => ({ steps: { ...s.steps, [scene]: value } }))
const scroll = (a: Act<S>, scene: number, value: number) => a.set((s) => ({ scrolls: { ...s.scrolls, [scene]: value } }))
const go = (a: Act<S>, scene: number) => a.set({ scene, tap: null })

async function script(a: Act<S>) {
  // The logo intro plays on its own CSS timeline
  await a.wait(2900)
  await go(a, 1)
  await a.wait(3900)

  await go(a, 2)
  await a.wait(3400)

  await go(a, 3)
  await a.wait(1300)
  await tap(a, 125, 295)
  await step(a, 3, 1)
  await a.wait(800)
  await tap(a, 307, 295)
  await step(a, 3, 2)
  await a.wait(1500)

  await go(a, 4)
  await a.wait(1400)
  await scroll(a, 4, 330)
  await a.wait(2400)

  await go(a, 5)
  await a.wait(1400)
  await tap(a, 200, 374)
  await step(a, 5, 1)
  await a.wait(1900)

  await go(a, 6)
  await a.wait(1300)
  await scroll(a, 6, 150)
  await a.wait(2000)

  await go(a, 7)
  await a.wait(1200)
  await scroll(a, 7, 760)
  await a.wait(2700)

  await go(a, 8)
  await a.wait(1300)
  await tap(a, 282, 119)
  await step(a, 8, 1)
  await a.wait(2000)

  await go(a, 9)
  await a.wait(1300)
  await tap(a, 335, 41)
  await step(a, 9, 1)
  await a.wait(2000)

  await go(a, 10)
  await a.wait(3400)

  await go(a, 11)
  await a.wait(4000)

  await go(a, LAST)
  await a.wait(4200)
}

const pos = (index: number, scene: number) => (index < scene ? 'past' : index === scene ? 'on' : 'next')

function Words({ text, accent, start = 0 }: { text: string; accent?: string; start?: number }) {
  const plain = text.split(' ')
  const marked = accent ? accent.split(' ') : []
  return (
    <>
      {plain.map((w, i) => (
        <Fragment key={`p${i}`}>
          <span className="pr-word" style={{ '--i': start + i } as React.CSSProperties}>
            {w}
          </span>{' '}
        </Fragment>
      ))}
      {/* The highlighted phrase stays on one line */}
      <span className="pr-phrase">
        {marked.map((w, i) => (
          <Fragment key={`a${i}`}>
            <span className="pr-word pr-accent" style={{ '--i': start + plain.length + i } as React.CSSProperties}>
              {w}
            </span>
            {i < marked.length - 1 ? ' ' : ''}
          </Fragment>
        ))}
      </span>
    </>
  )
}

function Screen({ screens, step, scroll, tap, live, bar }: { screens: string[]; step: number; scroll: number; tap: Tap | null; live: boolean; bar?: string }) {
  return (
    <div className="pr-screen">
      {screens.map((name, i) => (
        <img
          key={name}
          src={img(name)}
          alt=""
          className="pr-shot"
          data-show={i === step}
          style={{ transform: `translateY(${-scroll}px)` }}
        />
      ))}
      {bar && <div className="pr-bar" style={{ backgroundImage: `url(${img(bar)})` }} />}
      {live && tap && <span key={tap.n} className="pr-tap" style={{ left: tap.x, top: tap.y }} />}
    </div>
  )
}

function Mark({ className }: { className?: string }) {
  return (
    <svg className={className} viewBox="-256 -256 512 512" aria-hidden>
      <g className="pr-mark__pulse">
        <g transform="rotate(-20)">
          <path className="pr-mark__half pr-mark__half--l" d="M -34 -210 A 210 210 0 0 0 -34 210 Z" />
          <path className="pr-mark__half pr-mark__half--r" d="M 34 -210 A 210 210 0 0 1 34 210 Z" />
        </g>
      </g>
    </svg>
  )
}

export default function SplitLedgerPromo() {
  return (
    <Stage width={960} height={540} initial={initial} poster={POSTER} script={script} play="once" className="pr">
      {(s) => {
        const feature = FEATURES[s.scene]
        const ground = s.scene === 0 || s.scene === LAST ? 'hero' : s.scene === 10 ? 'dark' : 'light'
        const orbSide = feature?.side ?? (s.scene === 1 ? 'right' : 'center')
        return (
          <div className="pr-root" data-ground={ground}>
            <div className="pr-orb" data-side={orbSide} />
            <div className="pr-orb pr-orb--small" data-side={orbSide} />

            {/* 0: the app's own opening, the coin splitting and snapping back */}
            <section className="pr-intro" data-pos={pos(0, s.scene)}>
              <span className="pr-intro__ripple" />
              <Mark className="pr-intro__mark" />
              <div className="pr-intro__name">
                {'SplitLedger'.split('').map((l, i) => (
                  <span key={i} style={{ animationDelay: `${1150 + i * 45}ms` }}>
                    {l}
                  </span>
                ))}
              </div>
              <div className="pr-intro__tag">Split costs. Settle up.</div>
            </section>

            {/* 1: the opening line, three screens fanned out */}
            <section className="pr-scene pr-hero" data-pos={pos(1, s.scene)} data-side="hero">
              <div className="pr-copy">
                <div className="pr-title pr-title--big">
                  <Words text="Share costs with friends," accent="skip the maths." />
                </div>
                <p className="pr-sub">Add what everyone paid. SplitLedger works out who owes whom.</p>
              </div>
              {['money', 'group', 'groups'].map((name, i) => (
                <div key={name} className={`pr-device pr-fan pr-fan--${i}`}>
                  <Phone width={226} frame="pro" wallpaper="#b7c0ee">
                    <Screen screens={[name]} step={0} scroll={0} tap={null} live={false} />
                  </Phone>
                </div>
              ))}
            </section>

            {/* 2 to 10: one feature each */}
            {Object.entries(FEATURES).map(([key, f]) => {
              const index = Number(key)
              return (
                <section key={key} className="pr-scene" data-pos={pos(index, s.scene)} data-side={f.side}>
                  <div className="pr-copy">
                    <div className="pr-title">
                      <Words text={f.title} accent={f.accent} />
                    </div>
                    <p className="pr-sub">{f.sub}</p>
                  </div>
                  <div className="pr-device">
                    <Phone width={244} frame="pro" wallpaper="#b7c0ee">
                      <Screen screens={f.screens} step={s.steps[index] ?? 0} scroll={s.scrolls[index] ?? 0} tap={s.tap} live={s.scene === index} bar={f.bar} />
                    </Phone>
                  </div>
                </section>
              )
            })}

            {/* 11: the same groups on the web and on the phone */}
            <section className="pr-scene pr-web" data-pos={pos(11, s.scene)}>
              <div className="pr-copy pr-copy--top">
                <div className="pr-title">
                  <Words text="On your phone and" accent="on the web" />
                </div>
              </div>
              <div className="pr-web__window">
                <Window url="splitledger-kohl.vercel.app">
                  <img src={img('desktop-group')} alt="" className="pr-web__shot" />
                </Window>
              </div>
              <div className="pr-device pr-web__phone">
                <Phone width={190} frame="pro" wallpaper="#b7c0ee">
                  <Screen screens={['groups']} step={0} scroll={0} tap={null} live={false} />
                </Phone>
              </div>
            </section>

            {/* 12: the end card */}
            <section className="pr-end" data-pos={pos(LAST, s.scene)}>
              <Mark className="pr-end__mark" />
              <div className="pr-end__name">SplitLedger</div>
              <div className="pr-end__tag">Split costs. Settle up.</div>
              <div className="pr-end__url">splitledger-kohl.vercel.app</div>
            </section>
          </div>
        )
      }}
    </Stage>
  )
}
