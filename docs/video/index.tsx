import { Send } from 'lucide-react'
import { Bar, Button, Collapse, Count, Facepile, Field, Phone, Popover, Stage, Text, Window, type Act } from '../../kit'
import './splitledger.css'

// SplitLedger's product video. One event told on two screens: on the web,
// Alex adds "Fado night tickets", €96 split four ways. The row drops into the
// Lisbon trip's expenses, "You're owed" rolls from €293.85 to €365.85, and a
// beat later Mai's phone shows the same row and her balance going up by her
// €24 share. Real strings: Lisbon trip, the balances, the typed expense, two
// existing rows, the sheet's labels. Everything else is a bar.
//
// Built from the device-pair gold (window pinned top-left and off the bottom,
// phone straddling its right edge over empty margin) with the hero-demo's
// beats (a button opens a typed popup, its submit pays off in the window).

type Focus = 'none' | 'what' | 'amount'
type S = {
  sheet: boolean
  focus: Focus
  what: string
  amount: string
  added: boolean
  owed: number
  phoneAdded: boolean
  maiOwes: number
}

const initial: S = { sheet: false, focus: 'none', what: '', amount: '', added: false, owed: 293.85, phoneAdded: false, maiOwes: 67.75 }
const POSTER: S = { ...initial, what: 'Fado night tickets', amount: '96.00', added: true, owed: 365.85, phoneAdded: true, maiOwes: 91.75 }

const euro = (n: number) => `€${n.toFixed(2)}`
const PEOPLE = ['Alex Morgan', 'Mai Tanaka', 'Sam Okafor', 'Lena Fischer']

async function script(a: Act<S>) {
  await a.wait(900)

  // Open the sheet from the button that names it
  await a.move('add')
  await a.wait(150)
  await a.click()
  await a.set({ sheet: true, focus: 'what' })
  await a.wait(450)

  // What for, then the amount
  await a.type('what', 'Fado night tickets')
  await a.wait(250)
  await a.move('amount')
  await a.click()
  await a.set({ focus: 'amount' })
  await a.type('amount', '96.00')
  await a.wait(450)

  // Save: the sheet closes and the row lands in the list
  await a.move('save')
  await a.wait(120)
  await a.click()
  await a.set({ sheet: false, focus: 'none' })
  await a.wait(200)
  await a.set({ added: true })
  await a.move('rest')
  await a.wait(450)
  await a.set({ owed: 365.85 })
  a.mark('web')

  // A beat later Mai's phone has it too
  await a.wait(700)
  await a.set({ phoneAdded: true })
  await a.wait(550)
  await a.set({ maiOwes: 91.75 })
  a.mark('phone')
  await a.wait(3000)
}

function AppIcon({ d, size = 18 }: { d: string; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden>
      <path d={d} />
    </svg>
  )
}
const ICON = {
  groups: 'M17 20v-1a4 4 0 00-4-4H7a4 4 0 00-4 4v1M10 11a4 4 0 100-8 4 4 0 000 8zM21 20v-1a4 4 0 00-3-3.9M16 3.1a4 4 0 010 7.8',
  activity: 'M22 12h-4l-3 9L9 3l-3 9H2',
  payments: 'M2 7h20v12H2zM2 11h20M6 15h4',
  profile: 'M20 21v-1a5 5 0 00-5-5H9a5 5 0 00-5 5v1M12 11a4 4 0 100-8 4 4 0 000 8z',
  plus: 'M12 5v14M5 12h14',
  back: 'M15 18l-6-6 6-6',
}

type Expense = { day: string; tile: string; title: string; sub: string | number; amount: string | number }
const NEW: Expense = { day: '29', tile: 'mint', title: 'Fado night tickets', sub: 'You paid, your share €24.00', amount: '€96.00' }
const NEW_FOR_MAI: Expense = { ...NEW, sub: 'Alex paid, your share €24.00' }
const ROWS: Expense[] = [
  { day: '19', tile: 'sun', title: 'Sintra day trip tickets', sub: 128, amount: '€88.00' },
  { day: '18', tile: 'pink', title: 'Pastéis de nata', sub: 112, amount: '€14.20' },
  { day: '17', tile: 'violet', title: '', sub: 96, amount: 44 },
  { day: '17', tile: 'blue', title: '', sub: 120, amount: 40 },
]

function ExpenseRow({ e, target }: { e: Expense; target?: string }) {
  return (
    <div className="sl-row" data-target={target}>
      <div className="sl-date" data-tile={e.tile}>
        <span className="sl-date__day">{e.day}</span>
        <span className="sl-date__month">Nov</span>
      </div>
      <div className="sl-row__text">
        {e.title ? <Text className="sl-row__title">{e.title}</Text> : <Bar w={110} h={7} tone={3} className="sl-row__bar" />}
        {typeof e.sub === 'string' ? <Text className="sl-row__sub">{e.sub}</Text> : <Bar w={e.sub} h={5} tone={2} />}
      </div>
      {typeof e.amount === 'string' ? <Text className="sl-row__amount">{e.amount}</Text> : <Bar w={e.amount} h={7} tone={3} />}
    </div>
  )
}

export default function SplitLedgerDemo() {
  return (
    <Stage width={960} height={540} initial={initial} poster={POSTER} script={script} play="once" cursor={{ at: { x: 96, y: 440 } }} className="sl">
      {(s) => (
        <>
          <Window url="splitledger-kohl.vercel.app" className="sl-window">
            <div className="sl-app">
              <aside className="sl-sidebar">
                <span className="sl-wordmark">SplitLedger</span>
                <div className="sl-nav" data-active>
                  <AppIcon d={ICON.groups} />
                  <span>Groups</span>
                </div>
                {[ICON.activity, ICON.payments, ICON.profile].map((d, i) => (
                  <div key={i} className="sl-nav">
                    <AppIcon d={d} />
                    <Bar w={[48, 58, 40][i]} h={6} tone={2} />
                  </div>
                ))}
              </aside>

              <main className="sl-main">
                <section className="sl-hero">
                  <div className="sl-hero__top">
                    <div className="sl-hero__tile">
                      <Send size={20} strokeWidth={2} />
                    </div>
                    <div>
                      <Text className="sl-hero__title">Lisbon trip</Text>
                      <Bar w={170} h={6} tone={3} className="sl-hero__sub" />
                    </div>
                  </div>
                  <div className="sl-balance">
                    <span className="sl-balance__label">You're owed</span>
                    <Count value={s.owed} format={euro} duration={900} className="sl-balance__amount sl-owed" />
                  </div>
                </section>

                <div className="sl-heading">Expenses</div>
                <div className="sl-list" data-crop>
                  <Collapse open={s.added} reveal="drop">
                    <ExpenseRow e={NEW} />
                  </Collapse>
                  {ROWS.map((e, i) => (
                    <ExpenseRow key={i} e={e} />
                  ))}
                </div>

                <div className="sl-add-wrap" data-crop>
                  <Button variant="primary" size="large" className="sl-add" data-target="add" data-cursor="pointer" icon={<AppIcon d={ICON.plus} size={16} />}>
                    Add an expense
                  </Button>
                </div>
              </main>
            </div>
          </Window>

          <Popover show={s.sheet} origin="bottom" className="sl-sheet">
            <div className="sl-sheet__title">Add an expense</div>
            <Field label="What for?" value={s.what} placeholder="Dinner, tickets, rent…" focused={s.focus === 'what'} box={{ 'data-target': 'what', 'data-cursor': 'ibeam' }} />
            <Field label="Amount (EUR)" value={s.amount} placeholder="0.00" focused={s.focus === 'amount'} box={{ 'data-target': 'amount', 'data-cursor': 'ibeam' }} />
            <div className="sl-split">
              <span>Split equally</span>
              <Facepile names={PEOPLE} size={24} />
            </div>
            <Button variant="primary" size="large" className="sl-save" data-target="save" data-cursor="pointer">
              Add expense
            </Button>
          </Popover>

          <Phone width={300} frame="pro" wallpaper="#b7c0ee" className="sl-phone">
            <div className="sl-m">
              <div className="sl-m__hero">
                <div className="sl-m__bar">
                  <span className="sl-m__back">
                    <AppIcon d={ICON.back} size={22} />
                  </span>
                </div>
                <div className="sl-m__title">Lisbon trip</div>
                <Bar w={220} h={9} tone={3} className="sl-m__sub" />
                <div className="sl-m__balance">
                  <span>You owe</span>
                  <Count value={s.maiOwes} format={euro} duration={900} className="sl-m__amount sl-owe" />
                </div>
              </div>
              <div className="sl-m__heading">Expenses</div>
              <div className="sl-m__list">
                <Collapse open={s.phoneAdded} reveal="drop">
                  <ExpenseRow e={NEW_FOR_MAI} />
                </Collapse>
                {ROWS.map((e, i) => (
                  <ExpenseRow key={i} e={e} />
                ))}
              </div>
            </div>
          </Phone>

          <span data-target="rest" style={{ position: 'absolute', left: 96, top: 440 }} />
        </>
      )}
    </Stage>
  )
}
