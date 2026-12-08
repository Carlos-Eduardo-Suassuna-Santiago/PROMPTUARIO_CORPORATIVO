import { beforeEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { DashboardPage } from '../DashboardPage'
import type { DashboardSummary } from '@/types'

const { auth, summaryQuery, patientQuery, professionalsQuery, confirmation } = vi.hoisted(() => ({
  auth: { role: 'ADMIN', user: { full_name: 'Maria da Silva' } },
  summaryQuery: vi.fn(),
  patientQuery: vi.fn(),
  professionalsQuery: vi.fn(),
  confirmation: { mutate: vi.fn(), isPending: false, isError: false },
}))

vi.mock('@/store/auth.store', () => ({
  useAuthStore: () => auth,
  useIsPatient: () => auth.role === 'PATIENT',
}))

vi.mock('@/hooks', () => ({
  useDashboardSummary: summaryQuery,
  useDashboardPatientAppointments: patientQuery,
  useAppointmentProfessionals: professionalsQuery,
  useConfirmAppointment: () => confirmation,
}))

vi.mock('recharts', async importOriginal => {
  const charts = await importOriginal<typeof import('recharts')>()
  // jsdom doesn't measure the containers.
  return {
    ...charts,
    ResponsiveContainer: ({ children }: React.PropsWithChildren) => <>{children}</>,
    AreaChart: ({ data }: { data: unknown }) => <div data-testid="weekly">{JSON.stringify(data)}</div>,
    BarChart: ({ data }: { data: unknown }) => <div data-testid="specialties">{JSON.stringify(data)}</div>,
  }
})

const upcoming: DashboardSummary['upcoming_appointments'] = [
  {
    id: '1', status: 'CONFIRMED', scheduled_at: '2026-12-08T16:00:00Z', appointment_type: 'RETURN',
    specialty: 'Cardiologia', patient_name: 'Paciente Um', doctor_id: 'd1',
  },
  {
    id: '2', status: 'SCHEDULED', scheduled_at: '2027-01-09T15:00:00Z', appointment_type: 'CONSULTATION',
    specialty: null, patient_name: 'Paciente Dois', doctor_id: 'd1',
  },
]

const summary: DashboardSummary = {
  consultations_today: 7,
  new_patients_this_month: 28,
  cancellations_today: 2,
  medical_records_total: 91,
  consultations_growth: -12.5,
  new_patients_growth: 0,
  weekly_consultations: [0, 7, 1, 0, 2, 0, 0].map((consultations, index) => ({
    date: `2026-12-${String(index + 7).padStart(2, '0')}`, consultations,
  })),
  specialties: [{ name: 'Cardiologia', value: 3 }],
  upcoming_appointments: upcoming,
  as_of: '2026-12-08T14:00:00Z',
  time_zone: 'America/Fortaleza',
}

function renderDashboard() {
  return render(<MemoryRouter><DashboardPage /></MemoryRouter>)
}

describe('DashboardPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    auth.role = 'ADMIN'
    summaryQuery.mockReturnValue({ data: summary, isLoading: false, isError: false })
    professionalsQuery.mockReturnValue({ data: [{ id: 'd1', full_name: 'Profissional Um' }] })
  })

  it('renders the clinical summary and allows confirmation and navigation', () => {
    renderDashboard()

    expect(screen.getByText('Consultas hoje').previousElementSibling).toHaveTextContent('7')
    expect(screen.getByText('Novos pacientes este mês').previousElementSibling).toHaveTextContent('28')
    expect(screen.getByText('Cancelamentos hoje').previousElementSibling).toHaveTextContent('2')
    expect(screen.getByText('Prontuários registrados').previousElementSibling).toHaveTextContent('91')
    expect(screen.getByText('↓ -12,5%')).toBeInTheDocument()
    expect(screen.getByText('0%')).toBeInTheDocument()
    const week = JSON.parse(screen.getByTestId('weekly').textContent ?? '')
    expect(week.map((day: { day: string }) => day.day)).toEqual(['Seg', 'Ter', 'Qua', 'Qui', 'Sex', 'Sáb', 'Dom'])
    expect(week[1]).toEqual({ day: 'Ter', consultas: 7 })
    expect(screen.getByTestId('specialties')).toHaveTextContent(JSON.stringify(summary.specialties))
    expect(screen.getByText('Confirmada')).toBeInTheDocument()
    expect(screen.getByText('Agendada')).toBeInTheDocument()
    expect(screen.getByText('Paciente Um')).toBeInTheDocument()
    expect(screen.getByText('Profissional Um · Cardiologia')).toBeInTheDocument()
    expect(screen.getByText('09/01/2027 às 12:00')).toBeInTheDocument()
    expect(professionalsQuery).toHaveBeenCalledWith(['d1'])
    expect(screen.getByText('08/12/2026 às 13:00')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver todas' })).toHaveAttribute('href', '/appointments')
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar Consulta' }))
    expect(confirmation.mutate).toHaveBeenCalledWith('2')
  })

  it('distinguishes loading and API errors from a successfully empty summary', () => {
    const retry = vi.fn()
    summaryQuery.mockReturnValue({ isLoading: true, isError: false })
    const { rerender } = renderDashboard()
    expect(screen.getAllByRole('status', { name: 'Carregando dados' })).toHaveLength(3)
    expect(screen.queryByText('Nenhuma consulta futura agendada')).toBeNull()

    summaryQuery.mockReturnValue({ data: summary, isLoading: false, isError: true, refetch: retry })
    rerender(<MemoryRouter><DashboardPage /></MemoryRouter>)
    expect(screen.getByText('Consultas hoje').previousElementSibling).toHaveTextContent('—')
    expect(screen.queryByText('Nenhuma consulta futura agendada')).toBeNull()
    fireEvent.click(within(screen.getByRole('alert')).getByRole('button', { name: 'Tentar novamente' }))
    expect(retry).toHaveBeenCalledOnce()

    summaryQuery.mockReturnValue({ data: {
      ...summary, consultations_today: 0, consultations_growth: null, specialties: [], upcoming_appointments: [],
    }, isLoading: false, isError: false })
    rerender(<MemoryRouter><DashboardPage /></MemoryRouter>)
    expect(screen.getByText('Consultas hoje').previousElementSibling).toHaveTextContent('0')
    expect(screen.getByText('Nenhuma consulta no período')).toBeInTheDocument()
    expect(screen.getByText('Nenhuma consulta futura agendada')).toBeInTheDocument()
    expect(professionalsQuery).toHaveBeenCalledWith([])
  })

  it('shows the attendant the agenda and preserves the confirmation permission', () => {
    auth.role = 'ATTENDANT'
    renderDashboard()

    expect(screen.getByText('Agendada')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Confirmar Consulta' })).toBeNull()
  })

  it('uses only the patient agenda in the patient portal', () => {
    auth.role = 'PATIENT'
    patientQuery.mockReturnValue({ data: { items: [], time_zone: summary.time_zone } })
    renderDashboard()

    expect(screen.getByText('Olá, Maria!')).toBeInTheDocument()
    expect(screen.getByText('Nenhuma consulta encontrada')).toBeInTheDocument()
    expect(summaryQuery).not.toHaveBeenCalled()
    expect(professionalsQuery).not.toHaveBeenCalled()
  })
})
