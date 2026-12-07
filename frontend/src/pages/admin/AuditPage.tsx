import { useState } from 'react'
import { Shield, Search, AlertTriangle, Clock, FileText, Copy, ListFilter, Check } from 'lucide-react'
import { useQuery } from '@tanstack/react-query'
import { auditApi } from '@/api/services'
import { PageHeader } from '@/components/layout/AppShell'
import {
  Card, CardHeader, CardBody, Button, Input, Select,
  Table, Th, Td, Badge, PageLoader, EmptyState, Pagination,
  Alert, Modal,
} from '@/components/ui'
import { formatDateTime, getErrorMessage, cn } from '@/utils'
import type { AuditLogEntry } from '@/types'

const NIL_UUID = '00000000-0000-0000-0000-000000000000'

function abbreviatedId(value: string): string {
  return `${value.slice(0, 8)}…${value.slice(-4)}`
}

function recordLabel(value: string | null): string {
  if (!value) return '—'
  if (value === NIL_UUID) return 'Registro legado'
  return abbreviatedId(value)
}

function auditErrorMessage(error: unknown, subject: string): string {
  const status = (error as { response?: { status?: number } })?.response?.status
  if (status === 404) return `O endpoint de ${subject} não está disponível no servidor.`
  if (status === 403) return 'Acesso restrito: somente administradores podem consultar a auditoria.'
  if (status === 503) return 'Os dados de auditoria estão temporariamente indisponíveis. Tente novamente em instantes.'
  return getErrorMessage(error)
}

const OPERATION_LABELS: Record<string, string> = {
  INSERT: 'Inserção',
  UPDATE: 'Atualização',
  DELETE: 'Exclusão',
  AUTH_LOGIN: 'Login',
  AUTH_LOGOUT: 'Logout',
  PASSWORD_CHANGE: 'Troca de Senha',
}

/** Converts technical table/endpoint names into labels suitable for the dashboard. */
function tableLabel(table: string): string {
  const value = table.toLowerCase()
  if (value === 'users' || value.includes('/users')) {
    if (value.includes('/doctors')) return 'Médicos'
    if (value.includes('/me')) return 'Meu usuário'
    return 'Usuários'
  }
  if (value === 'patients' || value.includes('/patients')) {
    if (value.includes('/me')) return 'Meu cadastro de paciente'
    if (value.includes('/allergies')) return 'Alergias de pacientes'
    if (value.includes('/vaccines')) return 'Vacinas de pacientes'
    if (value.includes('/medications')) return 'Medicações de pacientes'
    if (value.includes('/documents')) return 'Documentos de pacientes'
    return 'Pacientes'
  }
  if (value === 'appointments' || value.includes('/appointments')) return 'Consultas'
  if (value === 'records' || value.includes('/records')) return 'Prontuários'
  if (value.includes('/prescriptions')) return 'Receitas'
  if (value.includes('/exams')) return 'Exames'
  if (value.includes('/certificates')) return 'Atestados'
  if (value.includes('/schedules')) return 'Grades de horários'
  if (value === 'audit_logs' || value.includes('/audit')) return 'Auditoria'
  return table.replace(/^\/api\/v1\//, '').replace(/_/g, ' ')
}

const OPERATION_COLORS: Record<string, string> = {
  INSERT: 'bg-emerald-500/15 text-emerald-300 ring-emerald-600/30',
  UPDATE: 'bg-amber-500/15 text-amber-300 ring-amber-600/30',
  DELETE: 'bg-rose-500/15 text-rose-300 ring-rose-600/30',
  AUTH_LOGIN: 'bg-sky-500/15 text-sky-300 ring-sky-600/30',
  AUTH_LOGOUT: 'bg-slate-500/15 text-slate-300 ring-slate-600/30',
  PASSWORD_CHANGE: 'bg-purple-500/15 text-purple-300 ring-purple-600/30',
}

const SERVICE_LABELS: Record<string, string> = {
  'iam-service': 'IAM',
  'patient-service': 'Pacientes',
  'clinical-service': 'Clínico',
}

// O agregador retorna os nomes canônicos dos bancos (clinical/iam),
// enquanto os filtros legados usam os nomes dos microsserviços.
SERVICE_LABELS['clinical'] = 'Clinico'
SERVICE_LABELS['patient-clinical-service'] = 'Clinico'
SERVICE_LABELS['iam'] = 'IAM'

const SEVERITY_COLORS: Record<string, string> = {
  LOW: 'bg-slate-500/15 text-slate-300',
  MEDIUM: 'bg-amber-500/15 text-amber-300',
  HIGH: 'bg-orange-500/15 text-orange-300',
  CRITICAL: 'bg-rose-500/15 text-rose-300',
}

// ─── Summary Tab ────────────────────────────────────────────────────────────
function SummaryTab() {
  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['audit', 'summary'],
    queryFn: () => auditApi.summary(),
    staleTime: 30_000,
    refetchOnWindowFocus: false,
    refetchInterval: (query) => query.state.status === 'error' ? false : 60_000,
  })

  if (isLoading) return <PageLoader />

  if (isError) return <Alert variant="error">{auditErrorMessage(error, 'resumo da auditoria')}</Alert>

  if (!data) return <Alert variant="error">Erro ao carregar resumo.</Alert>

  if (data.total === 0) {
    return (
      <EmptyState
        icon={<Shield className="w-8 h-8 text-slate-400" />}
        title="Nenhum evento de auditoria no período"
        description="As operações auditáveis aparecerão aqui assim que forem registradas pelo sistema."
      />
    )
  }

  const maxOp = Math.max(...Object.values(data.by_operation), 1)
  const maxSvc = Math.max(...Object.values(data.by_service), 1)
  const maxTbl = Math.max(...Object.values(data.by_table), 1)

  return (
    <div className="space-y-6">
      {/* Total */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        <Card>
          <CardBody>
            <div className="text-center">
              <div className="text-3xl font-bold text-slate-100">{data.total}</div>
              <div className="text-xs text-slate-500 mt-1">Total de Eventos (30d)</div>
            </div>
          </CardBody>
        </Card>
        <Card>
          <CardBody>
            <div className="text-center">
              <div className="text-3xl font-bold text-emerald-400">
                {Object.keys(data.by_service).length}
              </div>
              <div className="text-xs text-slate-500 mt-1">Serviços Auditados</div>
            </div>
          </CardBody>
        </Card>
        <Card>
          <CardBody>
            <div className="text-center">
              <div className="text-3xl font-bold text-sky-400">
                {Object.keys(data.by_table).length}
              </div>
              <div className="text-xs text-slate-500 mt-1">Tabelas Monitoradas</div>
            </div>
          </CardBody>
        </Card>
      </div>

      {/* Por Operação */}
      <Card>
        <CardHeader><span className="text-sm font-semibold text-slate-200">Eventos por Operação</span></CardHeader>
        <CardBody>
          <div className="space-y-3">
            {Object.entries(data.by_operation)
              .sort(([, a], [, b]) => b - a)
              .map(([op, count]) => (
                <div key={op} className="flex items-center gap-4">
                  <Badge className={cn('w-24 text-center', OPERATION_COLORS[op] || 'bg-slate-700/40')}>
                    {OPERATION_LABELS[op] || op}
                  </Badge>
                  <div className="flex-1 h-3 bg-slate-800 rounded-full overflow-hidden">
                    <div
                      className="h-full bg-brand-500/60 rounded-full transition-all"
                      style={{ width: `${(count / maxOp) * 100}%` }}
                    />
                  </div>
                  <span className="text-sm text-slate-400 w-12 text-right">{count}</span>
                </div>
              ))}
          </div>
        </CardBody>
      </Card>

      {/* Por Serviço */}
      <Card>
        <CardHeader><span className="text-sm font-semibold text-slate-200">Eventos por Serviço</span></CardHeader>
        <CardBody>
          <div className="space-y-3">
            {Object.entries(data.by_service)
              .sort(([, a], [, b]) => b - a)
              .map(([svc, count]) => (
                <div key={svc} className="flex items-center gap-4">
                  <Badge className="w-24 text-center bg-slate-700/40 text-slate-300">
                    {SERVICE_LABELS[svc] || svc}
                  </Badge>
                  <div className="flex-1 h-3 bg-slate-800 rounded-full overflow-hidden">
                    <div
                      className="h-full bg-sky-500/60 rounded-full transition-all"
                      style={{ width: `${(count / maxSvc) * 100}%` }}
                    />
                  </div>
                  <span className="text-sm text-slate-400 w-12 text-right">{count}</span>
                </div>
              ))}
          </div>
        </CardBody>
      </Card>

      {/* Por Tabela */}
      <Card>
        <CardHeader><span className="text-sm font-semibold text-slate-200">Eventos por Tabela</span></CardHeader>
        <CardBody>
          <div className="space-y-3">
            {Object.entries(data.by_table)
              .sort(([, a], [, b]) => b - a)
              .map(([tbl, count]) => (
                <div key={tbl} className="flex items-center gap-4">
                  <Badge className="w-32 text-center bg-slate-700/40 text-slate-300">
                    {tableLabel(tbl)}
                  </Badge>
                  <div className="flex-1 h-3 bg-slate-800 rounded-full overflow-hidden">
                    <div
                      className="h-full bg-amber-500/60 rounded-full transition-all"
                      style={{ width: `${(count / maxTbl) * 100}%` }}
                    />
                  </div>
                  <span className="text-sm text-slate-400 w-12 text-right">{count}</span>
                </div>
              ))}
          </div>
        </CardBody>
      </Card>
    </div>
  )
}

// ─── Suspicious Tab ─────────────────────────────────────────────────────────
function SuspiciousTab() {
  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['audit', 'suspicious'],
    queryFn: () => auditApi.suspicious(),
    staleTime: 15_000,
    refetchOnWindowFocus: false,
    refetchInterval: (query) => query.state.status === 'error' ? false : 30_000,
  })

  if (isLoading) return <PageLoader />

  if (isError) return <Alert variant="error">{auditErrorMessage(error, 'atividades suspeitas')}</Alert>

  if (!data) return <Alert variant="error">Erro ao carregar atividades suspeitas.</Alert>

  const iconMap: Record<string, React.ReactNode> = {
    BRUTE_FORCE_ATTEMPT: <Shield className="w-5 h-5 text-rose-400" />,
    EXCESSIVE_DELETES: <AlertTriangle className="w-5 h-5 text-orange-400" />,
  }

  return (
    <div className="space-y-4">
      {data.alerts.length === 0 ? (
        <EmptyState
          icon={<Shield className="w-8 h-8 text-emerald-400" />}
          title="Nenhuma atividade suspeita nos últimos 7 dias"
          description="Todas as operações estão dentro dos limites de segurança."
        />
      ) : (
        <>
          <div className="flex items-center gap-3">
            <AlertTriangle className="w-5 h-5 text-rose-400" />
            <span className="text-sm text-slate-300">
              <strong className="text-rose-400">{data.total_alerts}</strong> alerta(s) nos últimos 7 dias
            </span>
          </div>
          <div className="space-y-3">
            {data.alerts.map((alert, i) => (
              <Card key={i}>
                <CardBody>
                  <div className="flex items-start gap-4">
                    <div className="mt-0.5">{iconMap[alert.type] || <AlertTriangle className="w-5 h-5 text-slate-400" />}</div>
                    <div className="flex-1 min-w-0">
                      <div className="flex items-center gap-2 mb-1 flex-wrap">
                        <Badge className={SEVERITY_COLORS[alert.severity]}>
                          {alert.severity}
                        </Badge>
                        <span className="text-sm font-medium text-slate-200">
                          {alert.type === 'BRUTE_FORCE_ATTEMPT' ? 'Tentativa de Força Bruta' : 'Exclusões em Massa'}
                        </span>
                      </div>
                      <div className="text-xs text-slate-500 space-y-0.5">
                        <p>Serviço: <span className="text-slate-400">{SERVICE_LABELS[alert.service] || alert.service}</span></p>
                        {alert.user_email && <p>Email: <span className="text-slate-400">{alert.user_email}</span></p>}
                        <p>Total: <span className="text-slate-400">{alert.count} ocorrência(s)</span></p>
                        {alert.period_hour && <p>Horário: <span className="text-slate-400">{alert.period_hour}</span></p>}
                      </div>
                    </div>
                  </div>
                </CardBody>
              </Card>
            ))}
          </div>
        </>
      )}
    </div>
  )
}

// ─── Logs Tab ───────────────────────────────────────────────────────────────
function LogsTab() {
  const [page, setPage] = useState(1)
  const [serviceFilter, setServiceFilter] = useState('')
  const [operationFilter, setOperationFilter] = useState('')
  const [tableFilter, setTableFilter] = useState('')
  const [userFilter, setUserFilter] = useState('')
  const [recordFilter, setRecordFilter] = useState('')
  const [sessionFilter, setSessionFilter] = useState('')
  const [fromDate, setFromDate] = useState('')
  const [toDate, setToDate] = useState('')
  const [selectedSession, setSelectedSession] = useState<string | null>(null)
  const [copiedSession, setCopiedSession] = useState<string | null>(null)
  const [exportError, setExportError] = useState<string | null>(null)

  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['audit', 'logs', {
      page, service: serviceFilter, operation: operationFilter, table: tableFilter,
      user: userFilter, record: recordFilter, session: sessionFilter, fromDate, toDate,
    }],
    queryFn: () => auditApi.logs({
      page,
      size: 50,
      service: serviceFilter || undefined,
      operation: operationFilter || undefined,
      table_name: tableFilter || undefined,
      user_id: userFilter || undefined,
      record_id: recordFilter || undefined,
      session_id: sessionFilter || undefined,
      from_date: fromDate || undefined,
      to_date: toDate || undefined,
    }),
    staleTime: 15_000,
    refetchOnWindowFocus: false,
  })

  const handleExport = async () => {
    try {
      setExportError(null)
      await auditApi.exportLogs({
        service: serviceFilter || undefined,
        operation: operationFilter || undefined,
        table_name: tableFilter || undefined,
        user_id: userFilter || undefined,
        record_id: recordFilter || undefined,
        session_id: sessionFilter || undefined,
        from_date: fromDate || undefined,
        to_date: toDate || undefined,
      })
    } catch (err) {
      setExportError(auditErrorMessage(err, 'exportação dos logs'))
    }
  }

  const copySession = async (sessionId: string) => {
    await navigator.clipboard.writeText(sessionId)
    setCopiedSession(sessionId)
    window.setTimeout(() => setCopiedSession((current) => current === sessionId ? null : current), 1500)
  }

  const filterSession = (sessionId: string) => {
    setSessionFilter(sessionId)
    setPage(1)
  }

  return (
    <div>
      <div className="flex flex-wrap items-end gap-3 mb-4">
        <Select
          label="Serviço"
          options={[
            { value: '', label: 'Todos' },
            { value: 'iam-service', label: 'IAM' },
            { value: 'patient-service', label: 'Pacientes' },
            { value: 'clinical-service', label: 'Clínico' },
          ]}
          value={serviceFilter}
          onChange={(e) => { setServiceFilter(e.target.value); setPage(1) }}
          className="w-40"
        />
        <Select
          label="Operação"
          options={[
            { value: '', label: 'Todas' },
            ...Object.entries(OPERATION_LABELS).map(([v, l]) => ({ value: v, label: l })),
          ]}
          value={operationFilter}
          onChange={(e) => { setOperationFilter(e.target.value); setPage(1) }}
          className="w-40"
        />
        <Input
          label="Tabela"
          placeholder="Filtrar por tabela…"
          value={tableFilter}
          onChange={(e) => { setTableFilter(e.target.value); setPage(1) }}
          className="w-48"
        />
        <Input
          label="Usuário (ID)"
          placeholder="UUID do usuário…"
          value={userFilter}
          onChange={(e) => { setUserFilter(e.target.value); setPage(1) }}
          className="w-48"
        />
        <Input
          label="Registro"
          placeholder="UUID do registro…"
          value={recordFilter}
          onChange={(e) => { setRecordFilter(e.target.value); setPage(1) }}
          className="w-48"
        />
        <Input
          label="Sessão"
          placeholder="UUID da sessão…"
          value={sessionFilter}
          onChange={(e) => { setSessionFilter(e.target.value); setPage(1) }}
          className="w-52"
        />
        <Input
          label="De"
          type="date"
          value={fromDate}
          onChange={(e) => { setFromDate(e.target.value); setPage(1) }}
          className="w-40"
        />
        <Input
          label="Até"
          type="date"
          value={toDate}
          onChange={(e) => { setToDate(e.target.value); setPage(1) }}
          className="w-40"
        />
        <div className="flex-1" />
        <Button variant="outline" icon={<FileText className="w-4 h-4" />} onClick={handleExport}>
          Exportar (CSV)
        </Button>
      </div>

      {exportError && <Alert variant="error">{exportError}</Alert>}

      {isLoading ? (
        <PageLoader />
      ) : isError ? (
        <Alert variant="error">{auditErrorMessage(error, 'logs detalhados')}</Alert>
      ) : !data?.items.length ? (
        <EmptyState
          icon={<Search className="w-8 h-8" />}
          title="Nenhum log encontrado"
          description="Tente alterar os filtros ou aguarde mais operações no sistema."
        />
      ) : (
        <>
          <div className="overflow-x-auto">
            <Table>
              <thead>
                <tr>
                  <Th>Data/Hora</Th>
                  <Th>Serviço</Th>
                  <Th>Operação</Th>
                  <Th>Tabela</Th>
                  <Th>Registro</Th>
                  <Th>Sessão</Th>
                  <Th>Usuário</Th>
                  <Th>IP / Máquina</Th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((log: AuditLogEntry) => (
                  <tr key={log.id} className="hover:bg-slate-800/20 transition-colors">
                    <Td>
                      <div className="flex items-center gap-2">
                        <Clock className="w-3.5 h-3.5 text-slate-600" />
                        <span className="text-xs text-slate-300">
                          {formatDateTime(log.timestamp)}
                        </span>
                      </div>
                    </Td>
                    <Td>
                      <Badge className="bg-slate-700/40 text-slate-300">
                        {SERVICE_LABELS[log.service_name] || log.service_name}
                      </Badge>
                    </Td>
                    <Td>
                      <Badge className={OPERATION_COLORS[log.operation] || 'bg-slate-700/40'}>
                        {OPERATION_LABELS[log.operation] || log.operation}
                      </Badge>
                    </Td>
                    <Td>
                      <Badge className="bg-slate-700/40 text-slate-300">
                        {tableLabel(log.table_name)}
                      </Badge>
                    </Td>
                    <Td>
                      <span className="text-xs text-slate-400 font-mono" title={log.record_id || undefined}>
                        {recordLabel(log.record_id)}
                      </span>
                    </Td>
                    <Td>
                      {log.session_id ? (
                        <div className="flex items-center gap-1 whitespace-nowrap">
                          <button
                            type="button"
                            title={`Visualizar sessão ${log.session_id}`}
                            onClick={() => setSelectedSession(log.session_id)}
                            className="text-xs text-brand-300 hover:text-brand-200 font-mono underline decoration-dotted underline-offset-4"
                          >
                            {abbreviatedId(log.session_id)}
                          </button>
                          <button
                            type="button"
                            aria-label="Copiar identificador da sessão"
                            title="Copiar identificador completo"
                            onClick={() => copySession(log.session_id!)}
                            className="p-1 text-slate-500 hover:text-brand-300 rounded"
                          >
                            {copiedSession === log.session_id
                              ? <Check className="w-3.5 h-3.5 text-emerald-400" />
                              : <Copy className="w-3.5 h-3.5" />}
                          </button>
                          <button
                            type="button"
                            aria-label="Filtrar por esta sessão"
                            title="Exibir todas as atividades desta sessão"
                            onClick={() => filterSession(log.session_id!)}
                            className="p-1 text-slate-500 hover:text-brand-300 rounded"
                          >
                            <ListFilter className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      ) : (
                        <span className="text-xs text-slate-500">Sessão não identificada</span>
                      )}
                    </Td>
                    <Td>
                      <span className="text-xs text-slate-400">
                        {log.user_email || log.user_id?.substring(0, 8) || '—'}
                      </span>
                    </Td>
                    <Td>
                      <span className="text-xs text-slate-400 font-mono">
                        {log.ip_address || '—'}
                      </span>
                    </Td>
                  </tr>
                ))}
              </tbody>
            </Table>
          </div>
          <Pagination page={page} total={data.total} size={50} onChange={setPage} />
        </>
      )}
      <SessionDetailsModal
        sessionId={selectedSession}
        onClose={() => setSelectedSession(null)}
        onFilter={filterSession}
        onCopy={copySession}
      />
    </div>
  )
}

function SessionDetailsModal({
  sessionId, onClose, onFilter, onCopy,
}: {
  sessionId: string | null
  onClose: () => void
  onFilter: (sessionId: string) => void
  onCopy: (sessionId: string) => void
}) {
  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['audit', 'session', sessionId],
    queryFn: () => auditApi.session(sessionId!),
    enabled: !!sessionId,
    staleTime: 30_000,
    refetchOnWindowFocus: false,
  })

  const statusLabels: Record<string, string> = {
    ACTIVE: 'Ativa', ENDED: 'Encerrada', EXPIRED: 'Expirada', REVOKED: 'Revogada',
  }

  return (
    <Modal open={!!sessionId} onClose={onClose} title="Detalhes da sessão" size="xl" footer={sessionId && (
      <>
        <Button variant="outline" size="sm" icon={<Copy className="w-4 h-4" />} onClick={() => onCopy(sessionId)}>
          Copiar ID
        </Button>
        <Button size="sm" icon={<ListFilter className="w-4 h-4" />} onClick={() => { onFilter(sessionId); onClose() }}>
          Filtrar atividades
        </Button>
      </>
    )}>
      {isLoading ? <PageLoader /> : isError ? (
        <Alert variant="error">{auditErrorMessage(error, 'detalhes da sessão')}</Alert>
      ) : data ? (
        <div className="space-y-5 max-h-[70vh] overflow-y-auto pr-1">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3 text-xs">
            <SessionField label="Sessão" value={data.id} mono />
            <SessionField label="Status" value={statusLabels[data.status] || data.status} />
            <SessionField label="Usuário" value={`${data.user_name} (${data.user_email})`} />
            <SessionField label="Início" value={formatDateTime(data.started_at)} />
            <SessionField label="Última atividade" value={formatDateTime(data.last_activity_at)} />
            <SessionField label="Encerramento" value={data.ended_at ? formatDateTime(data.ended_at) : '—'} />
            <SessionField label="Expiração" value={formatDateTime(data.expires_at)} />
            <SessionField label="IP" value={data.ip_address || '—'} mono />
            <SessionField label="Operações" value={String(data.operation_count)} />
            <SessionField label="Serviços acessados" value={data.services.map(s => SERVICE_LABELS[s] || s).join(', ') || '—'} />
            <SessionField label="Motivo do encerramento" value={data.closure_reason || '—'} />
            <SessionField label="User-Agent" value={data.user_agent || '—'} />
          </div>
          <div>
            <h3 className="text-sm font-semibold text-slate-200 mb-3">Histórico de atividades</h3>
            <div className="space-y-2">
              {[...data.activities].reverse().map((activity) => (
                <div key={activity.id} className="flex flex-col sm:flex-row sm:items-center gap-2 rounded-lg border border-slate-800 bg-slate-950/40 px-3 py-2 text-xs">
                  <span className="text-slate-500 whitespace-nowrap">{formatDateTime(activity.timestamp)}</span>
                  <Badge className={OPERATION_COLORS[activity.operation] || 'bg-slate-700/40'}>
                    {OPERATION_LABELS[activity.operation] || activity.operation}
                  </Badge>
                  <span className="text-slate-300">{tableLabel(activity.table_name)}</span>
                  <span className="font-mono text-slate-500">{recordLabel(activity.record_id)}</span>
                </div>
              ))}
            </div>
          </div>
        </div>
      ) : null}
    </Modal>
  )
}

function SessionField({ label, value, mono = false }: { label: string; value: string; mono?: boolean }) {
  return (
    <div className="rounded-lg border border-slate-800 bg-slate-950/40 p-3 min-w-0">
      <div className="text-slate-500 mb-1">{label}</div>
      <div className={cn('text-slate-300 break-words', mono && 'font-mono')}>{value}</div>
    </div>
  )
}

// ─── Page ───────────────────────────────────────────────────────────────────
const TABS = [
  { key: 'summary', label: '📊 Resumo' },
  { key: 'suspicious', label: '🚨 Atividades Suspeitas' },
  { key: 'logs', label: '📋 Logs Detalhados' },
] as const

export function AuditPage() {
  const [activeTab, setActiveTab] = useState<'summary' | 'suspicious' | 'logs'>('summary')

  return (
    <div>
      <PageHeader
        title="Auditoria"
        description="Monitoramento de operações críticas no sistema"
      />

      {/* Tab buttons */}
      <div className="flex gap-1 mb-6 p-1 bg-slate-900/80 border border-slate-800/60 rounded-xl w-fit">
        {TABS.map((tab) => (
          <button
            key={tab.key}
            onClick={() => setActiveTab(tab.key)}
            className={cn(
              'px-4 py-2 rounded-lg text-sm font-medium transition-all duration-150',
              activeTab === tab.key
                ? 'bg-brand-500/15 text-brand-300 shadow-sm'
                : 'text-slate-500 hover:text-slate-300'
            )}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {/* Tab content */}
      {activeTab === 'summary' && <SummaryTab />}
      {activeTab === 'suspicious' && <SuspiciousTab />}
      {activeTab === 'logs' && <LogsTab />}
    </div>
  )
}
