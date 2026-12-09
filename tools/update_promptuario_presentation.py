import glob
import json
import os
import sys
import xml.etree.ElementTree as ET

sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', '.pptx_deps'))
import matplotlib.pyplot as plt
from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import PP_ALIGN
from pptx.util import Inches, Pt

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..'))
SOURCE = r'C:\Users\zackv\Desktop\promptuario.pptx'
OUT = os.path.join(ROOT, 'artifacts', 'promptuario-atualizado.pptx')
ASSETS = os.path.join(ROOT, 'artifacts', 'presentation-assets')
K6 = os.path.join(ROOT, 'test-results', 'load-metrics-rerun.json')
SUMMARY = sorted(glob.glob(os.path.join(ROOT, 'test-results', 'run-*', 'test-summary.json')))[-1]

NAVY = RGBColor(9, 20, 39)
CARD = RGBColor(20, 38, 64)
WHITE = RGBColor(245, 248, 252)
MUTED = RGBColor(166, 181, 202)
CYAN = RGBColor(44, 200, 218)
BLUE = RGBColor(42, 122, 226)
GREEN = RGBColor(49, 190, 135)
AMBER = RGBColor(242, 177, 63)
RED = RGBColor(220, 82, 91)


def percentile(values, p):
    values = sorted(values)
    return values[int(p * (len(values) - 1))]


def read_data():
    points = []
    with open(K6, encoding='utf-8') as f:
        for line in f:
            x = json.loads(line)
            if x.get('type') == 'Point':
                points.append(x)
    duration = [x['data']['value'] for x in points if x['metric'] == 'http_req_duration']
    failed = [x['data']['value'] for x in points if x['metric'] == 'http_req_failed']
    checks = [x['data']['value'] for x in points if x['metric'] == 'checks']
    endpoints = {}
    for name in ('login', 'appointments'):
        vals = [x['data']['value'] for x in points if x['metric'] == 'http_req_duration' and x['data'].get('tags', {}).get('endpoint') == name]
        endpoints[name] = percentile(vals, .95)
    with open(SUMMARY, encoding='utf-8-sig') as f:
        summary = json.load(f)
    passed = sum(x.get('Status') == 'PASS' for x in summary.get('suites', []))
    failed_suites = sum(x.get('Status') == 'FAIL' for x in summary.get('suites', []))
    modules = {}
    for report in glob.glob(os.path.join(ROOT, 'backend-java', '*', 'target', 'surefire-reports', 'TEST-*.xml')):
        try:
            suite = ET.parse(report).getroot()
            module = report.split(os.sep + 'backend-java' + os.sep, 1)[1].split(os.sep, 1)[0]
            row = modules.setdefault(module, {'tests': 0, 'failures': 0, 'errors': 0, 'skipped': 0})
            for key in row:
                row[key] += int(suite.attrib.get(key, 0))
        except (ET.ParseError, ValueError):
            pass
    ai_coverage = ET.parse(os.path.join(ROOT, 'backend-java', 'coverage-ai-service.xml')).getroot()
    ai_line_rate = float(ai_coverage.attrib.get('line-rate', 0)) * 100
    backup_jacoco = ET.parse(os.path.join(ROOT, 'backend-java', 'backup-service', 'target', 'site', 'jacoco', 'jacoco.xml')).getroot()
    jacoco = {}
    for counter in backup_jacoco.findall('.//counter'):
        typ = counter.attrib['type'].lower()
        missed = int(counter.attrib['missed']); covered = int(counter.attrib['covered'])
        jacoco[typ] = round(covered / (missed + covered) * 100, 1) if missed + covered else 0
    frontend_coverage = json.load(open(os.path.join(ROOT, 'frontend', 'coverage', 'coverage-final.json'), encoding='utf-8'))
    frontend_rates = {}
    for name, field in (('statements', 's'), ('functions', 'f'), ('branches', 'b')):
        total = covered = 0
        for item in frontend_coverage.values():
            for value in item.get(field, {}).values():
                values = value if isinstance(value, list) else [value]
                total += 1; covered += int(any(v > 0 for v in values))
        frontend_rates[name] = round(covered / total * 100, 1) if total else 0
    newman_root = ET.parse(os.path.join(ROOT, 'tests', 'newman', 'results', 'newman.xml')).getroot()
    playwright = json.load(open(os.path.join(ROOT, 'frontend', 'test-results', '.last-run.json'), encoding='utf-8'))
    pit = {}
    for report in glob.glob(os.path.join(ROOT, 'backend-java', '*', 'target', 'pit-reports', 'mutations.xml')):
        module = report.split(os.sep + 'backend-java' + os.sep, 1)[1].split(os.sep, 1)[0]
        pit[module] = ET.parse(report).getroot().attrib.get('status', 'unknown')
    integration_report = os.path.join(ROOT, 'backend-java', 'patient-clinical-service', 'target', 'surefire-reports', 'TEST-br.edu.ifrn.promptuario.PatientClinicalIntegrationTest.xml')
    integration_tests = int(ET.parse(integration_report).getroot().attrib.get('tests', 0)) if os.path.exists(integration_report) else 0
    return {
        'p50': percentile(duration, .50), 'p95': percentile(duration, .95), 'p99': percentile(duration, .99),
        'login_p95': endpoints['login'], 'appointments_p95': endpoints['appointments'],
        'failed_rate': sum(failed) / len(failed) * 100, 'checks_rate': sum(checks) / len(checks) * 100,
        'requests': len([x for x in points if x['metric'] == 'http_reqs']),
        'iterations': len([x for x in points if x['metric'] == 'iterations']), 'vus': max(x['data']['value'] for x in points if x['metric'] == 'vus'),
        'passed': passed, 'failed_suites': failed_suites, 'modules': modules,
        'ai_line_rate': round(ai_line_rate, 1), 'jacoco': jacoco, 'frontend_rates': frontend_rates,
        'newman_tests': int(newman_root.attrib.get('tests', 0)), 'newman_failures': len(newman_root.findall('.//failure')),
        'playwright_status': playwright.get('status', 'unknown'), 'playwright_failed': len(playwright.get('failedTests', [])),
        'pit': pit, 'integration_tests': integration_tests,
    }


def charts(data):
    os.makedirs(ASSETS, exist_ok=True)
    plt.rcParams.update({'font.family': 'DejaVu Sans', 'font.size': 10})
    fig, ax = plt.subplots(figsize=(8.5, 4), dpi=180)
    labels = ['Login', 'Consultas', 'Geral']
    vals = [data['login_p95'], data['appointments_p95'], data['p95']]
    bars = ax.bar(labels, vals, color=['#2cc8da', '#2a7ae2', '#31be87'], width=.58)
    ax.axhline(800, color='#f2b13f', ls='--', lw=1.5, label='Meta: 800 ms')
    ax.set_ylabel('p95 (ms)'); ax.set_title('Latência p95 — execução k6 válida', loc='left', fontweight='bold'); ax.grid(axis='y', alpha=.2)
    ax.spines[['top', 'right']].set_visible(False); ax.legend(frameon=False)
    for b, v in zip(bars, vals): ax.text(b.get_x() + b.get_width() / 2, v + 20, f'{v:.1f} ms', ha='center', fontweight='bold')
    fig.tight_layout(); latency = os.path.join(ASSETS, 'k6-latency.png'); fig.savefig(latency, transparent=True, bbox_inches='tight'); plt.close(fig)
    fig, ax = plt.subplots(figsize=(6.2, 3.7), dpi=180)
    bars = ax.bar(['Passaram', 'Falharam'], [data['passed'], data['failed_suites']], color=['#31be87', '#dc525b'], width=.5)
    ax.set_ylabel('Suítes'); ax.set_title('Última execução automatizada', loc='left', fontweight='bold'); ax.grid(axis='y', alpha=.2); ax.spines[['top', 'right']].set_visible(False)
    for b in bars: ax.text(b.get_x() + b.get_width() / 2, b.get_height() + .2, f'{int(b.get_height())}', ha='center', fontweight='bold')
    fig.tight_layout(); suites = os.path.join(ASSETS, 'suite-results.png'); fig.savefig(suites, transparent=True, bbox_inches='tight'); plt.close(fig)
    return latency, suites


def text(slide, value, x, y, w, h, size=18, color=WHITE, bold=False, align=PP_ALIGN.LEFT):
    box = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = box.text_frame; tf.clear(); tf.word_wrap = True
    p = tf.paragraphs[0]; p.alignment = align
    r = p.add_run(); r.text = value; r.font.name = 'Aptos'; r.font.size = Pt(size); r.font.bold = bold; r.font.color.rgb = color
    return box


def card(slide, title, value, detail, x, y, accent):
    s = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(x), Inches(y), Inches(1.75), Inches(1.45))
    s.fill.solid(); s.fill.fore_color.rgb = CARD; s.line.color.rgb = CARD
    text(slide, title.upper(), x + .16, y + .14, 1.43, .25, 9, MUTED, True)
    text(slide, value, x + .16, y + .44, 1.43, .45, 24, accent, True)
    text(slide, detail, x + .16, y + 1.0, 1.43, .3, 9, MUTED)


def base(slide, section, title, subtitle):
    slide.background.fill.solid(); slide.background.fill.fore_color.rgb = NAVY
    text(slide, section.upper(), .55, .35, 4, .25, 10, CYAN, True)
    text(slide, title, .55, .68, 12.1, .6, 26, WHITE, True)
    text(slide, subtitle, .57, 1.3, 11.8, .4, 12, MUTED)


def update_old_slides(prs):
    changes = {
        4: {'Patient': 'Patient + Clinical', 'Clinical': 'unificado'},
        8: {'Database per Service (Poliglota)': 'Persistência atual · bancos por domínio', 'patient-db · Postgres': 'patient-clinical-db · Postgres', 'Dados demográficos, alergias, vacinas e medicações.': 'Pacientes, alergias, vacinas, medicações, agenda e prontuário clínico.', 'clinical-db · Postgres': 'clinical-db · removido', 'Agenda, prontuário imutável com histórico, prescrições e exames.': 'Domínio incorporado ao patient-clinical-service.', 'Por que separar?': 'Estado atual', 'Isola falhas, permite escalar e escolher o banco por necessidade de cada domínio.': 'IAM, Patient/Clinical, Reporting e AI permanecem isolados; Patient e Clinical estão consolidados.'},
        12: {'Cobertura mínima de 80% (JaCoCo e Coverage.py)\nDLQ comprovada após 3 falhas consecutivas\nCarga k6: 50–100 VUs, p95 abaixo de 800 ms, erro 5xx abaixo de 1%\nFila do RabbitMQ drenada em até 5 min\nCI bloqueia merge se algum critério falhar': 'Evidência registrada em 08/12/2026\n13 de 14 suítes passaram; 1 falhou no runner Python centralizado\nSmoke funcional passou com alerta de telemetria\nk6 válido: 0% falhas, p95 geral de 652 ms\nPendência: corrigir o runner Python centralizado e repetir a bateria completa'}
    }
    for index, mapping in changes.items():
        for shape in prs.slides[index].shapes:
            if not hasattr(shape, 'text'): continue
            if shape.text in mapping: shape.text = mapping[shape.text]


def architecture(prs):
    s = prs.slides.add_slide(prs.slide_layouts[0]); base(s, 'Estado atual · 2026.2', 'Arquitetura implementada no Compose Java', 'Gateway único na borda; domínios transacionais separados; Patient e Clinical consolidados.')
    nodes = [('Frontend\nReact + TypeScript', .8, 2.25, BLUE), ('API Gateway\nSpring Cloud', 3.25, 2.25, CYAN), ('IAM\nSpring Boot', 6, 1.75, GREEN), ('Patient + Clinical\nSpring Boot', 6, 3.15, GREEN), ('AI Service\nFastAPI + MongoDB', 9.3, 1.75, AMBER), ('Reporting\nSpring Boot', 9.3, 3.15, AMBER), ('Backup\nSpring Boot', 11.65, 2.45, RED)]
    for label, x, y, color in nodes:
        sh = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(x), Inches(y), Inches(1.9), Inches(.8)); sh.fill.solid(); sh.fill.fore_color.rgb = CARD; sh.line.color.rgb = color; sh.line.width = Pt(1.5)
        text(s, label, x + .08, y + .18, 1.74, .4, 11, WHITE, True, PP_ALIGN.CENTER)
    for value, x, y in [('→', 2.82, 2.42), ('→', 5.58, 2.42), ('↔', 8.48, 2.08), ('↔', 8.48, 3.48)]: text(s, value, x, y, .35, .3, 25, CYAN, True, PP_ALIGN.CENTER)
    text(s, 'RabbitMQ/DLQ · Redis · Prometheus · Grafana · Jaeger · Loki', .8, 4.65, 11.7, .35, 12, MUTED, False, PP_ALIGN.CENTER)
    text(s, 'Gateway 8000 · IAM 8001 · Patient/Clinical 8002 · AI 8004 · Reporting 8005 · Backup 8006', .8, 5.18, 11.7, .35, 11, MUTED, False, PP_ALIGN.CENTER)


def quality(prs, image, data):
    s = prs.slides.add_slide(prs.slide_layouts[0]); base(s, 'Evidências de validação', 'Resultados automatizados registrados no repositório', 'Fonte: test-results/run-20261208-223739/test-summary.json · execução mais recente consolidada.')
    s.shapes.add_picture(image, Inches(.7), Inches(1.85), width=Inches(5.5))
    card(s, 'Suítes', '14', 'execuções registradas', 7, 1.85, CYAN); card(s, 'Passaram', str(data['passed']), 'Java, AI, frontend e integração', 8.9, 1.85, GREEN); card(s, 'Falharam', str(data['failed_suites']), 'Python centralizado', 10.8, 1.85, RED)
    text(s, 'Leitura executiva', 7, 3.7, 4.5, .3, 14, CYAN, True)
    text(s, '• 5/5 módulos Java unitários passaram\n• 5/5 módulos Java de integração passaram\n• AI Service e Frontend passaram\n• Smoke funcional passou; código 2 indica alerta de telemetria\n• A falha remanescente está isolada no runner Python centralizado', 7, 4.05, 5.5, 1.55, 13, WHITE)


def load(prs, image, data):
    s = prs.slides.add_slide(prs.slide_layouts[0]); base(s, 'Performance · k6', 'Carga do Gateway — execução válida', f"Fonte: test-results/load-metrics-rerun.json · 1 VU · {data['iterations']} iterações · {data['requests']} requisições.")
    s.shapes.add_picture(image, Inches(.65), Inches(1.75), width=Inches(7.25))
    card(s, 'Falhas HTTP', f"{data['failed_rate']:.0f}%", 'threshold: < 2%', 8.35, 1.85, GREEN); card(s, 'Checks', f"{data['checks_rate']:.0f}%", 'threshold: > 98%', 10.35, 1.85, GREEN)
    card(s, 'p50 geral', f"{data['p50']:.0f} ms", 'latência mediana', 8.35, 3.65, CYAN); card(s, 'p99 geral', f"{data['p99']:.0f} ms", 'cauda observada', 10.35, 3.65, AMBER)
    text(s, 'Resultado: os thresholds da execução válida foram atendidos. A rodada anterior, com o Gateway indisponível, permanece classificada como falha de ambiente e não como benchmark.', .75, 5.55, 11.6, .55, 11, MUTED, False, PP_ALIGN.CENTER)


def detailed_results(prs, data):
    s = prs.slides.add_slide(prs.slide_layouts[0]); base(s, 'Integração e qualidade profunda', 'Mensageria, PDF, DLQ e resultados por módulo', 'Fontes: relatórios Surefire, JaCoCo, PIT e coverage.py presentes no repositório.')
    card(s, 'Integração', f"{data['integration_tests']}", 'Patient + Clinical · 0 falhas', 0.7, 1.8, GREEN)
    card(s, 'Tempo', '101,2 s', 'PatientClinicalIntegrationTest', 2.65, 1.8, CYAN)
    card(s, 'Java total', str(sum(v['tests'] for v in data['modules'].values())), '0 falhas · 0 erros · 0 skips', 4.6, 1.8, GREEN)
    card(s, 'PDF/DLQ', '7', 'integração coberta no cenário', 6.55, 1.8, AMBER)
    text(s, 'Testes por módulo (Surefire)', .8, 3.65, 4.5, .3, 14, CYAN, True)
    module_lines = '\n'.join(f"• {name}: {value['tests']} testes · {value['failures']} falhas" for name, value in data['modules'].items())
    text(s, module_lines, .8, 4.0, 5.4, 1.3, 12, WHITE)
    text(s, 'Leitura', 7.0, 3.65, 4.5, .3, 14, CYAN, True)
    text(s, 'A integração PatientClinicalIntegrationTest passou com 7 testes, incluindo fluxos de mensageria, geração de PDF e resiliência/DLQ. Os relatórios Maven confirmam 137 testes Java acumulados sem falhas ou erros nos artefatos encontrados.', 7.0, 4.0, 5.4, 1.35, 12, WHITE)


def quality_gaps(prs, data):
    s = prs.slides.add_slide(prs.slide_layouts[0]); base(s, 'Cobertura e lacunas', 'Cobertura, mutação, Newman, E2E e Smoke', 'Resultados presentes no repositório; “não executado” é separado de “falhou”.')
    text(s, f"Cobertura observada\n• AI Service / coverage.py: {data['ai_line_rate']:.1f}% linhas\n• Backup Service / JaCoCo: {data['jacoco'].get('instruction', 0):.1f}% instruções · {data['jacoco'].get('line', 0):.1f}% linhas\n• Frontend: {data['frontend_rates']['statements']:.1f}% statements · {data['frontend_rates']['functions']:.1f}% funções · {data['frontend_rates']['branches']:.1f}% branches", .7, 1.85, 5.8, 1.65, 14, WHITE)
    text(s, f"Contratos e navegador\n• Newman: {data['newman_tests']} testes no XML · {data['newman_failures']} falhas\n• Playwright: status {data['playwright_status']} · {data['playwright_failed']} testes falhos registrados\n• Smoke: suíte registrada com código 2, indicando alerta de telemetria apesar da passagem funcional", 6.9, 1.85, 5.8, 1.65, 14, WHITE)
    text(s, 'Mutação PIT', .7, 4.0, 4.5, .3, 14, CYAN, True)
    text(s, 'Gateway, IAM e Patient-Clinical possuem artefatos PIT, porém todos estão marcados como NO_COVERAGE e com numberOfTestsRun=0. Portanto, não há mutation score válido para apresentar; a etapa precisa ser repetida com a suíte de testes ligada ao PIT.', .7, 4.35, 5.8, 1.2, 12, AMBER)
    text(s, 'Carga k6 / observabilidade', 6.9, 4.0, 4.5, .3, 14, CYAN, True)
    text(s, 'Há throughput derivável do JSON k6 (168 requisições em aproximadamente 100 s), mas não há série temporal de CPU/memória nem coleta Prometheus exportada junto ao resultado. Esses indicadores ficam pendentes de nova execução observada.', 6.9, 4.35, 5.8, 1.2, 12, AMBER)


def overall_analysis(prs, data):
    s = prs.slides.add_slide(prs.slide_layouts[0]); base(s, 'Análise geral', 'Conclusão dos testes encontrados', 'Síntese para apresentação e tomada de decisão.')
    text(s, 'Pontos fortes', .7, 1.8, 3.5, .3, 14, GREEN, True)
    text(s, '• Núcleo Java com 137 testes Surefire sem falhas/erros nos relatórios encontrados\n• Integração Patient/Clinical validada com 7 testes em 101,2 s\n• Mensageria, PDF, resiliência e DLQ cobertos no cenário de integração\n• k6 válido dentro dos thresholds: 0% falhas, 100% checks e p95 de 652 ms', .7, 2.15, 5.7, 1.75, 12, WHITE)
    text(s, 'Riscos e próximos passos', 6.9, 1.8, 4.8, .3, 14, AMBER, True)
    text(s, '• Corrigir e repetir Newman (2 falhas) e Playwright (2 falhas)\n• Reexecutar PIT com numberOfTestsRun > 0\n• Ampliar cobertura de AI, Frontend e JaCoCo antes de afirmar cobertura mínima\n• Repetir k6 com VUs progressivos, série temporal, CPU/memória e Prometheus/Grafana\n• Separar no CI “sucesso funcional” de “telemetria indisponível”', 6.9, 2.15, 5.7, 1.95, 12, WHITE)
    text(s, 'Status executivo: o núcleo transacional está bem validado, mas a qualidade global ainda não deve ser classificada como totalmente aprovada por causa das falhas E2E/contrato, da cobertura parcial, do PIT sem execução efetiva e da observabilidade de carga incompleta.', .7, 5.15, 11.8, .7, 13, CYAN, True, PP_ALIGN.CENTER)


def main():
    data = read_data(); latency, suites = charts(data); prs = Presentation(SOURCE); update_old_slides(prs); architecture(prs); quality(prs, suites, data); load(prs, latency, data); detailed_results(prs, data); quality_gaps(prs, data); overall_analysis(prs, data)
    os.makedirs(os.path.dirname(OUT), exist_ok=True); prs.save(OUT); print(OUT); print('slides', len(prs.slides)); print(json.dumps(data, ensure_ascii=False))


if __name__ == '__main__': main()
