import { test, expect } from '@playwright/test'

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
  await expect(page.getByText('Not Found')).toHaveCount(0)
})
