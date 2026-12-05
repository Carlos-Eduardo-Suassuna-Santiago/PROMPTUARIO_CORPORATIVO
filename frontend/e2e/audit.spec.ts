import { test, expect } from '@playwright/test'

function sessionIdFromToken(token: string): string {
  const payload = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString('utf8')) as { sid: string }
  return payload.sid
}

test.afterEach(async ({ page }) => {
  const tokens = await page.evaluate(() => ({
    access: localStorage.getItem('access_token'),
    refresh: localStorage.getItem('refresh_token'),
  })).catch(() => ({ access: null, refresh: null }))

  if (tokens.access && tokens.refresh) {
    await page.request.post(
      `${process.env.E2E_API_URL ?? 'http://127.0.0.1:8000/api/v1'}/auth/logout`,
      {
        headers: { Authorization: `Bearer ${tokens.access}` },
        data: { refresh_token: tokens.refresh },
      },
    ).catch(() => undefined)
  }
})

test('carrega as três abas de auditoria sem 404 ou requisições duplicadas', async ({ page }) => {
  let summaryRequests = 0
  page.on('request', (request) => {
    if (request.url().endsWith('/api/v1/audit/summary')) summaryRequests += 1
  })

  await page.goto('/login')
  await page.getByLabel('Email').fill('admin@promptuario.health')
  await page.getByLabel('Senha').fill('Admin@12345')
  await page.getByRole('button', { name: 'Entrar', exact: true }).click()
  await page.waitForURL('**/dashboard')

  const accessTokenBeforeReload = await page.evaluate(() => localStorage.getItem('access_token'))
  expect(accessTokenBeforeReload).toBeTruthy()
  const sessionBeforeReload = sessionIdFromToken(accessTokenBeforeReload!)
  await page.reload()
  await expect(page).toHaveURL(/\/dashboard$/)
  const accessTokenAfterReload = await page.evaluate(() => localStorage.getItem('access_token'))
  expect(sessionIdFromToken(accessTokenAfterReload!)).toBe(sessionBeforeReload)

  const summaryResponse = page.waitForResponse(
    (response) => response.url().endsWith('/api/v1/audit/summary'),
  )
  await page.goto('/admin/audit')
  await expect(page.getByRole('heading', { name: 'Auditoria' })).toBeVisible()
  expect((await summaryResponse).status()).toBe(200)
  await expect(page.getByText('Total de Eventos (30d)')).toBeVisible()
  expect(summaryRequests).toBe(1)

  const suspiciousResponse = page.waitForResponse(
    (response) => response.url().endsWith('/api/v1/audit/suspicious'),
  )
  await page.getByRole('button', { name: /Atividades Suspeitas/ }).click()
  expect((await suspiciousResponse).status()).toBe(200)
  await expect(page.getByText(/Nenhuma atividade suspeita|alerta\(s\)/)).toBeVisible()

  const logsResponse = page.waitForResponse(
    (response) => response.url().includes('/api/v1/audit/logs'),
  )
  await page.getByRole('button', { name: /Logs Detalhados/ }).click()
  expect((await logsResponse).status()).toBe(200)
  await expect(page.getByRole('columnheader', { name: 'Data/Hora' })).toBeVisible()
  await expect(page.getByRole('columnheader', { name: 'Sessão' })).toBeVisible()

  const sessionLink = page.getByTitle(/^Visualizar sessão /).first()
  await expect(sessionLink).toBeVisible()
  const sessionId = (await sessionLink.getAttribute('title'))!.replace('Visualizar sessão ', '')
  await sessionLink.click()
  await expect(page.getByText('Detalhes da sessão')).toBeVisible()
  await expect(page.getByText(sessionId, { exact: true })).toBeVisible()

  const filteredLogsResponse = page.waitForResponse((response) => {
    const url = new URL(response.url())
    return url.pathname.endsWith('/api/v1/audit/logs')
      && url.searchParams.get('session_id') === sessionId
  })
  await page.getByRole('button', { name: 'Filtrar atividades' }).click()
  expect((await filteredLogsResponse).status()).toBe(200)
  await expect(page.getByRole('textbox', { name: 'Sessão' })).toHaveValue(sessionId)
  await expect(page.getByText('Not Found')).toHaveCount(0)

  await page.getByRole('button', { name: 'Sair' }).click()
  await page.waitForURL('**/login')
})
