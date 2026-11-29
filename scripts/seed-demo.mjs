#!/usr/bin/env node
// Fills a local SplitLedger with demo accounts, groups, expenses and a payment,
// so the web app has something to show. For local testing only.
//
//   node scripts/seed-demo.mjs                  # API at http://localhost:8080
//   SPLITLEDGER_API=http://localhost:8081 node scripts/seed-demo.mjs
//
// Safe to run more than once: existing accounts are signed in instead of created,
// and a group that already exists for the first account is left alone.

const API = (process.env.SPLITLEDGER_API ?? 'http://localhost:8080') + '/api'

// Every demo account shares this password.
export const DEMO_PASSWORD = 'demo-pass-123'

const PEOPLE = [
  { key: 'alex', email: 'alex@demo.splitledger.test', fullName: 'Alex Morgan', defaultCurrency: 'EUR' },
  { key: 'mai', email: 'mai@demo.splitledger.test', fullName: 'Mai Tanaka', defaultCurrency: 'EUR' },
  { key: 'sam', email: 'sam@demo.splitledger.test', fullName: 'Sam Okafor', defaultCurrency: 'EUR' },
  { key: 'lena', email: 'lena@demo.splitledger.test', fullName: 'Lena Fischer', defaultCurrency: 'EUR' },
]

// Dates are relative to today so the profile's day, week and month views have data.
function daysAgo(n) {
  const d = new Date()
  d.setDate(d.getDate() - n)
  return d.toISOString().slice(0, 10)
}

async function call(method, path, { token, body } = {}) {
  const headers = { 'Content-Type': 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  if (method === 'POST') headers['Idempotency-Key'] = crypto.randomUUID()
  const res = await fetch(API + path, { method, headers, body: body ? JSON.stringify(body) : undefined })
  const text = await res.text()
  const data = text ? JSON.parse(text) : null
  return { status: res.status, data }
}

async function account(p) {
  const reg = await call('POST', '/auth/register', {
    body: { email: p.email, password: DEMO_PASSWORD, fullName: p.fullName, defaultCurrency: p.defaultCurrency },
  })
  if (reg.status === 201 || reg.status === 200) return { ...reg.data, created: true }
  const login = await call('POST', '/auth/login', { body: { email: p.email, password: DEMO_PASSWORD } })
  if (login.status !== 200) throw new Error(`Could not sign in ${p.email}: ${login.status} ${JSON.stringify(login.data)}`)
  return { ...login.data, created: false }
}

async function must(promise, what) {
  const r = await promise
  if (r.status >= 300) throw new Error(`${what} failed: ${r.status} ${JSON.stringify(r.data)}`)
  return r.data
}

async function main() {
  const health = await fetch(API + '/health').catch(() => null)
  if (!health?.ok) throw new Error(`The backend isn't answering at ${API}. Start it with ./mvnw spring-boot:run`)

  const u = {}
  for (const p of PEOPLE) {
    const a = await account(p)
    u[p.key] = { token: a.token, id: a.user.id, email: p.email }
    console.log(`${a.created ? 'Created' : 'Found  '} ${p.fullName} <${p.email}>`)
  }

  const existing = await must(call('GET', '/groups', { token: u.alex.token }), 'Listing groups')
  const have = new Set(existing.map((g) => g.name))

  const groups = [
    {
      name: 'Lisbon trip',
      description: 'Long weekend in Portugal',
      members: ['mai', 'sam', 'lena'],
      expenses: [
        ['Flat rental, 3 nights', '420.00', 'alex', 12],
        ['Dinner at Time Out Market', '96.40', 'mai', 11],
        ['Tram and metro passes', '38.00', 'sam', 11],
        ['Pastéis de nata', '14.20', 'lena', 10],
        ['Sintra day trip tickets', '88.00', 'alex', 9],
      ],
    },
    {
      name: 'Flat 4B',
      description: 'Bills and shared shopping',
      members: ['mai'],
      expenses: [
        ['Electricity, November', '72.35', 'alex', 6],
        ['Groceries', '54.80', 'mai', 4],
        ['Internet', '35.00', 'alex', 2],
        ['Cleaning supplies', '18.65', 'mai', 1],
        ['Coffee beans', '16.90', 'alex', 0],
      ],
    },
    {
      name: 'Friday football',
      description: 'Pitch hire and drinks',
      members: ['sam', 'lena'],
      expenses: [
        ['Pitch hire', '60.00', 'sam', 3],
        ['Drinks after the match', '27.50', 'alex', 3],
      ],
    },
  ]

  for (const g of groups) {
    if (have.has(g.name)) {
      console.log(`Skipped group "${g.name}" (already there)`)
      continue
    }
    const group = await must(
      call('POST', '/groups', { token: u.alex.token, body: { name: g.name, currency: 'EUR', description: g.description } }),
      `Creating ${g.name}`,
    )
    for (const m of g.members) {
      await must(call('POST', `/groups/${group.id}/members`, { token: u.alex.token, body: { email: u[m].email } }), `Adding ${m}`)
    }
    for (const [description, totalAmount, payer, ago] of g.expenses) {
      await must(
        call('POST', `/groups/${group.id}/expenses`, {
          token: u[payer].token,
          body: { description, totalAmount, expenseDate: daysAgo(ago), paidByUserId: u[payer].id, splitType: 'EQUAL' },
        }),
        `Adding "${description}"`,
      )
    }
    console.log(`Created group "${g.name}" with ${g.expenses.length} expenses`)

    // One payment in the trip, so Payments and Activity have something in them.
    if (g.name === 'Lisbon trip') {
      await must(
        call('POST', `/groups/${group.id}/settlements`, {
          token: u.sam.token,
          body: { payerId: u.sam.id, payeeId: u.alex.id, amount: '50.00', settlementDate: daysAgo(5) },
        }),
        'Recording a payment',
      )
      console.log('Recorded a payment: Sam paid Alex €50.00')
    }
  }

  // Alex's personal money manager: a month of income and spending.
  const existingEntries = await must(call('GET', '/me/transactions?limit=1', { token: u.alex.token }), 'Listing entries')
  if (existingEntries.items.length) {
    console.log('Skipped personal entries (already there)')
  } else {
    const entries = [
      ['INCOME', '3200.00', 'SALARY', 'Monthly salary', 27, 9, 0],
      ['EXPENSE', '950.00', 'HOUSING', 'Rent', 26, 10, 0],
      ['EXPENSE', '64.90', 'BILLS', 'Phone and internet', 20, 19, 30],
      ['EXPENSE', '48.30', 'FOOD', 'Groceries', 12, 18, 20],
      ['EXPENSE', '39.00', 'TRANSPORT', 'Monthly train pass', 10, 8, 10],
      ['INCOME', '420.00', 'BUSINESS', 'Freelance logo design', 8, 14, 0],
      ['EXPENSE', '14.50', 'ENTERTAINMENT', 'Cinema', 6, 20, 30],
      ['EXPENSE', '9.80', 'FOOD', 'Lunch with Mai', 3, 12, 40],
      ['EXPENSE', '59.99', 'SHOPPING', 'Running shoes', 2, 17, 5],
      ['EXPENSE', '22.40', 'HEALTH', 'Pharmacy', 1, 11, 15],
      ['INCOME', '25.00', 'REFUND', 'Returned headphones', 1, 16, 0],
      ['EXPENSE', '4.20', 'FOOD', 'Coffee', 0, 8, 45],
    ]
    for (const [type, amount, category, note, ago, hour, minute] of entries) {
      const when = new Date()
      when.setDate(when.getDate() - ago)
      when.setHours(hour, minute, 0, 0)
      await must(
        call('POST', '/me/transactions', {
          token: u.alex.token,
          body: { type, amount, category, note, occurredAt: when.toISOString() },
        }),
        `Adding "${note}"`,
      )
    }
    console.log(`Added ${entries.length} personal entries for Alex`)
  }

  console.log(`\nDone. Sign in at http://localhost:5173 with any demo email and the password ${DEMO_PASSWORD}`)
}

main().catch((e) => {
  console.error(e.message)
  process.exit(1)
})
