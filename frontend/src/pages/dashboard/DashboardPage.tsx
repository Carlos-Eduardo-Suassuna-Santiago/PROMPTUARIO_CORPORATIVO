import { useLayoutEffect, useRef, useState } from 'react'
import {
  Calendar, FileText, TrendingUp,
  Activity, Clock, ArrowRight,
  CheckCircle, AlertCircle, UserRound,
} from 'lucide-react'
import {
  AreaChart, Area, XAxis, YAxis, Tooltip,
  ResponsiveContainer, BarChart, Bar, CartesianGrid,
} from 'recharts'
import type { TooltipContentProps } from 'recharts'
import type { DashboardSummary } from '@/types'
import { useAuthStore, useIsPatient } from '@/store/auth.store'
import { useDashboardSummary, useDashboardPatientAppointments, useConfirmAppointment, useAppointmentProfessionals } from '@/hooks'
import { PageHeader } from '@/components/layout/AppShell'
import {
  StatCard, Card, CardHeader, CardBody,
  Alert, Badge, Button, Spinner, EmptyState,
} from '@/components/ui'
import { STATUS_LABELS, STATUS_COLORS, cn } from '@/utils'
import { Link } from 'react-router-dom'

const WEEKDAYS = ['Seg', 'Ter', 'Qua', 'Qui', 'Sex', 'Sáb', 'Dom']
const percentFormatter = new Intl.NumberFormat('pt-BR', {
  style: 'percent', maximumFractionDigits: 1, signDisplay: 'exceptZero',
})

const CHART_COLORS = {
  brand: '#1ab0a4',
}

function CustomTooltip({ active, payload, label }: Partial<TooltipContentProps<number, string>>) {
  if (!active || !payload?.length) return null
  return (
    <div className="bg-slate-900 border border-slate-700 rounded-xl px-3 py-2 text-xs shadow-modal">
      <p className="text-slate-400 mb-1">{label}</p>
      {payload.map((p) => (
        <p key={p.name} className="font-semibold text-slate-200">
          {p.value} {p.name}
        </p>
      ))}
    </div>
  )
}

function formatTrend(growth?: number | null) {
  if (growth == null) return undefined
  const rounded = Math.round(growth * 10) / 10
  return {
    value: percentFormatter.format(rounded / 100),
    up: rounded === 0 ? null : rounded > 0,
  }
}

function appointmentDateFormatter(timeZone?: string) {
  const formatter = new Intl.DateTimeFormat('pt-BR', {
    timeZone, dateStyle: 'short', timeStyle: 'short',
  })
  return (date: string) => formatter.format(new Date(date)).replace(', ', ' às ')
}

function DashboardLoading({ className }: { className: string }) {
  return (
    <div className={cn('flex items-center justify-center', className)} role="status" aria-label="Carregando dados">
      <Spinner />
    </div>
  )
}

function DashboardError({ message, retry }: { message: string; retry: () => void }) {
  return (
    <Alert>
      <div role="alert" className="flex items-center justify-between gap-3">
        <span>{message}</span>
        <Button variant="ghost" size="sm" onClick={retry}>Tentar novamente</Button>
      </div>
    </Alert>
  )
}

function SpecialtyChart({ specialties }: { specialties: DashboardSummary['specialties'] }) {
  const labelsRef = useRef<HTMLDivElement>(null)
  const [labelSize, setLabelSize] = useState({ width: 0, height: 0 })
  const labelGap = 8

  useLayoutEffect(() => {
    const labels = labelsRef.current
    if (!labels) return

    const measureLabels = () => {
      const bounds = labels.getBoundingClientRect()
      const width = Math.ceil(bounds.width)
      const height = Math.ceil(bounds.height)
      setLabelSize(previous => previous.width === width && previous.height === height
        ? previous
        : { width, height })
    }

    measureLabels()
    if (typeof ResizeObserver === 'undefined') return
    const observer = new ResizeObserver(measureLabels)
    observer.observe(labels)
    return () => observer.disconnect()
  }, [])

  const rowHeight = Math.max(28, labelSize.height + 8)

  return (
    <div className="relative text-left text-xs leading-4 text-slate-400 [overflow-wrap:anywhere]">
      {/* Measure the widest label and the tallest wrapped label in one grid cell. */}
      <div
        ref={labelsRef}
        aria-hidden="true"
        className="invisible absolute left-0 top-0 grid w-max max-w-[min(38%,8rem)] xl:max-w-[min(32%,8rem)]"
      >
        {specialties.map(({ name }) => (
          <span key={name} className="col-start-1 row-start-1">{name}</span>
        ))}
      </div>
      <ResponsiveContainer width="100%" height={Math.max(180, specialties.length * rowHeight + 40)}>
        <BarChart data={specialties} layout="vertical" margin={{ top: 5, right: 8, bottom: 5, left: 0 }}>
          <XAxis type="number" allowDecimals={false} tick={{ fill: '#64748b', fontSize: 10 }} axisLine={false} tickLine={false} />
          <YAxis
            type="category"
            dataKey="name"
            axisLine={false}
            tickLine={false}
            tickSize={0}
            tickMargin={labelGap}
            interval={0}
            width={labelSize.width + labelGap}
            tick={({ x, y, payload, className }) => (
              <foreignObject
                x={Number(x) - labelSize.width}
                y={Number(y) - labelSize.height / 2}
                width={labelSize.width}
                height={labelSize.height}
                className={className}
              >
                <div className="flex h-full items-center"><span>{payload.value}</span></div>
              </foreignObject>
            )}
          />
          <Tooltip content={<CustomTooltip />} cursor={false} />
          <Bar
            dataKey="value"
            name="consultas"
            fill={CHART_COLORS.brand}
            radius={[0, 4, 4, 0]}
            barSize={22}
            activeBar={{ fillOpacity: 0.85 }}
          />
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}

// Admin / Doctor dashboard
function AdminDoctorDashboard() {
  const { role } = useAuthStore()
  const { data, isLoading, isError, refetch } = useDashboardSummary()
  const confirmMutation = useConfirmAppointment()
  const summary = isError ? undefined : data
  const professionalIds = [...new Set(summary?.upcoming_appointments.map(appointment => appointment.doctor_id))].sort()
  const { data: professionals, isLoading: professionalsLoading } = useAppointmentProfessionals(professionalIds)
  const professionalNames = new Map(professionals?.map(professional => [professional.id, professional.full_name]))
  const consultationTrend = summary?.weekly_consultations.map((day, index) => ({
    day: WEEKDAYS[index],
    consultas: day.consultations,
  }))
  const formatAppointmentDate = appointmentDateFormatter(summary?.time_zone)
  const canConfirm = role === 'ADMIN' || role === 'DOCTOR'

  return (
    <div className="space-y-8">
      {isError && <DashboardError message="Não foi possível carregar os dados do Dashboard." retry={() => void refetch()} />}
      {/* Stats row */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4">
        <StatCard
          label="Consultas hoje"
          value={summary?.consultations_today ?? '—'}
          icon={<Calendar className="w-5 h-5" />}
          color="brand"
          trend={formatTrend(summary?.consultations_growth)}
        />
        <StatCard
          label="Novos pacientes este mês"
          value={summary?.new_patients_this_month ?? '—'}
          icon={<UserRound className="w-5 h-5" />}
          color="violet"
          trend={formatTrend(summary?.new_patients_growth)}
        />
        <StatCard
          label="Cancelamentos hoje"
          value={summary?.cancellations_today ?? '—'}
          icon={<AlertCircle className="w-5 h-5" />}
          color="amber"
        />
        <StatCard
          label="Prontuários registrados"
          value={summary?.medical_records_total ?? '—'}
          icon={<FileText className="w-5 h-5" />}
          color="brand"
        />
      </div>

      {/* Charts row */}
      <div className="grid grid-cols-1 xl:grid-cols-3 gap-6">
        {/* Consultation trend */}
        <Card className="xl:col-span-2">
          <CardHeader>
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-sm font-semibold text-slate-200">Consultas esta semana</h3>
                <p className="text-xs text-slate-500 mt-0.5">Distribuição diária</p>
              </div>
              <TrendingUp className="w-4 h-4 text-brand-400" />
            </div>
          </CardHeader>
          <CardBody className="pt-2">
            {isLoading ? <DashboardLoading className="h-[180px]" /> : consultationTrend ? (
              <ResponsiveContainer width="100%" height={180}>
                <AreaChart data={consultationTrend}>
                  <defs>
                    <linearGradient id="grad" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="5%" stopColor={CHART_COLORS.brand} stopOpacity={0.25} />
                      <stop offset="95%" stopColor={CHART_COLORS.brand} stopOpacity={0} />
                    </linearGradient>
                  </defs>
                  <CartesianGrid stroke="#1e293b" strokeDasharray="3 3" vertical={false} />
                  <XAxis dataKey="day" tick={{ fill: '#64748b', fontSize: 11 }} axisLine={false} tickLine={false} />
                  <YAxis allowDecimals={false} tick={{ fill: '#64748b', fontSize: 11 }} axisLine={false} tickLine={false} />
                  <Tooltip content={<CustomTooltip />} />
                  <Area
                    type="monotone"
                    dataKey="consultas"
                    name="consultas"
                    stroke={CHART_COLORS.brand}
                    strokeWidth={2}
                    fill="url(#grad)"
                    dot={{ fill: CHART_COLORS.brand, r: 3, strokeWidth: 0 }}
                  />
                </AreaChart>
              </ResponsiveContainer>
            ) : <div className="h-[180px]" />}
          </CardBody>
        </Card>

        {/* Specialty breakdown */}
        <Card className="min-w-0">
          <CardHeader>
            <div>
              <h3 className="text-sm font-semibold text-slate-200">Por especialidade</h3>
              <p className="text-xs text-slate-500 mt-0.5">Últimos 30 dias</p>
            </div>
          </CardHeader>
          <CardBody className="px-4 pt-2">
            {isLoading ? <DashboardLoading className="h-[180px]" /> : summary?.specialties.length ? (
              <SpecialtyChart specialties={summary.specialties} />
            ) : (
              <div className="h-[180px] flex items-center justify-center text-sm text-slate-500">
                {summary && 'Nenhuma consulta no período'}
              </div>
            )}
          </CardBody>
        </Card>
      </div>

      {/* Recent appointments */}
      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <div>
              <h3 className="text-sm font-semibold text-slate-200">Próximas consultas</h3>
              <p className="text-xs text-slate-500 mt-0.5">Agendadas e confirmadas</p>
            </div>
            <Link
              to="/appointments"
              className="flex items-center gap-1 text-xs text-brand-400 hover:text-brand-300 transition-colors"
            >
              Ver todas <ArrowRight className="w-3 h-3" />
            </Link>
          </div>
        </CardHeader>
        <CardBody className="p-0">
          {confirmMutation.isError && (
            <div className="px-6 py-3" role="alert"><Alert>Não foi possível confirmar a consulta.</Alert></div>
          )}
          {isLoading ? (
            <DashboardLoading className="min-h-32" />
          ) : !summary ? null : !summary.upcoming_appointments.length ? (
            <EmptyState
              icon={<Calendar className="w-7 h-7" />}
              title="Nenhuma consulta futura agendada"
            />
          ) : (
            <div className="divide-y divide-slate-800/60">
              {summary.upcoming_appointments.map((appt) => (
                <div
                  key={appt.id}
                  className="flex items-center justify-between px-6 py-3 hover:bg-slate-800/30 transition-colors"
                >
                  <div className="flex min-w-0 items-center gap-3">
                    <div className="w-8 h-8 shrink-0 rounded-lg bg-brand-500/10 flex items-center justify-center">
                      <Calendar className="w-4 h-4 text-brand-400" />
                    </div>
                    <div>
                      <p className="text-sm font-medium text-slate-200">
                        {appt.patient_name}
                      </p>
                      <p className="text-xs text-slate-400">
                        {professionalNames.get(appt.doctor_id)
                          ?? (professionalsLoading ? 'Carregando profissional…' : 'Profissional indisponível')}
                        {' · '}
                        {appt.specialty ?? 'Sem especialidade'}
                      </p>
                      <p className="text-xs text-slate-500">
                        {formatAppointmentDate(appt.scheduled_at)}
                      </p>
                    </div>
                  </div>
                  <div className="flex items-center gap-4">
                    <Badge className={STATUS_COLORS[appt.status]}>
                      {STATUS_LABELS[appt.status]}
                    </Badge>
                    {canConfirm && appt.status === 'SCHEDULED' && (
                      <button
                        onClick={() => confirmMutation.mutate(appt.id)}
                        disabled={confirmMutation.isPending}
                        className="text-emerald-500 hover:text-emerald-400 disabled:opacity-50 transition-colors p-1"
                        title="Confirmar Consulta"
                      >
                        <CheckCircle className="w-4 h-4" />
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </CardBody>
      </Card>
    </div>
  )
}

// Patient dashboard — simplified view
function PatientDashboard() {
  const { user } = useAuthStore()
  const { data: appointments, isLoading, isError, refetch } = useDashboardPatientAppointments()
  const formatAppointmentDate = appointmentDateFormatter(appointments?.time_zone)

  return (
    <div className="space-y-6">
      {/* Welcome card */}
      <Card className="bg-gradient-to-br from-brand-500/10 to-violet-500/5 border-brand-500/20">
        <CardBody className="flex items-center gap-4">
          <div className="w-14 h-14 rounded-2xl bg-brand-500/20 border border-brand-500/30 flex items-center justify-center flex-shrink-0">
            <Activity className="w-7 h-7 text-brand-400" />
          </div>
          <div>
            <h2 className="text-lg font-bold font-display text-slate-100">
              Olá, {user?.full_name.split(' ')[0]}!
            </h2>
            <p className="text-sm text-slate-400 mt-0.5">
              Acompanhe suas consultas e prontuários aqui.
            </p>
          </div>
        </CardBody>
      </Card>

      {/* Quick actions */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        {[
          { label: 'Minhas consultas', href: '/appointments', icon: <Calendar className="w-5 h-5" />, color: 'brand' },
          { label: 'Prontuários e Receitas', href: '/records', icon: <FileText className="w-5 h-5" />, color: 'violet' },
          { label: 'Histórico', href: '/records', icon: <Clock className="w-5 h-5" />, color: 'amber' },
        ].map((item) => (
          <Link key={item.label} to={item.href}>
            <Card hover className="p-5">
              <div className={cn(
                'w-10 h-10 rounded-xl flex items-center justify-center mb-3',
                item.color === 'brand' ? 'bg-brand-500/15 text-brand-400' :
                item.color === 'violet' ? 'bg-violet-500/15 text-violet-400' :
                'bg-amber-500/15 text-amber-400'
              )}>
                {item.icon}
              </div>
              <p className="text-sm font-semibold text-slate-200">{item.label}</p>
              <ArrowRight className="w-3 h-3 text-slate-600 mt-1" />
            </Card>
          </Link>
        ))}
      </div>

      {/* Recent appointments */}
      <Card>
        <CardHeader>
          <h3 className="text-sm font-semibold text-slate-200">Minhas consultas recentes</h3>
        </CardHeader>
        <CardBody className="p-0">
          {isLoading ? (
            <DashboardLoading className="min-h-32" />
          ) : isError ? (
            <div className="px-6 py-3">
              <DashboardError message="Não foi possível carregar suas consultas." retry={() => void refetch()} />
            </div>
          ) : !appointments?.items.length ? (
            <EmptyState
              icon={<Calendar className="w-7 h-7" />}
              title="Nenhuma consulta encontrada"
            />
          ) : (
            <div className="divide-y divide-slate-800/60">
              {appointments.items.map((appt) => (
                <div key={appt.id} className="flex items-center justify-between px-6 py-3">
                  <div>
                    <p className="text-sm font-medium text-slate-200">
                      {appt.specialty?.trim() || appt.appointment_type}
                    </p>
                    <p className="text-xs text-slate-500">{formatAppointmentDate(appt.scheduled_at)}</p>
                  </div>
                  <Badge className={STATUS_COLORS[appt.status]}>
                    {STATUS_LABELS[appt.status]}
                  </Badge>
                </div>
              ))}
            </div>
          )}
        </CardBody>
      </Card>
    </div>
  )
}

export function DashboardPage() {
  const isPatient = useIsPatient()

  return (
    <div>
      <PageHeader
        title={isPatient ? 'Meu Portal' : 'Dashboard'}
        description={
          isPatient
            ? `Bem-vindo ao seu portal de saúde`
            : `Visão geral operacional do sistema`
        }
      />
      {isPatient ? <PatientDashboard /> : <AdminDoctorDashboard />}
    </div>
  )
}
