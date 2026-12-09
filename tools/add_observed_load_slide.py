import json
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', '.pptx_deps'))
import matplotlib.pyplot as plt
from pptx import Presentation
from pptx.enum.shapes import MSO_SHAPE
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN
from pptx.util import Inches, Pt

from update_promptuario_presentation import NAVY, CARD, WHITE, MUTED, CYAN, BLUE, GREEN, AMBER, text, card, base

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..'))
INPUT = os.path.join(ROOT, 'artifacts', 'promptuario-atualizado.pptx')
OUTPUT = INPUT
RUN = os.path.join(ROOT, 'test-results', 'load-observed-20261209-003551')


def read_samples():
    rows = [json.loads(line) for line in open(os.path.join(RUN, 'prometheus-samples.jsonl'), encoding='utf-8-sig') if line.strip()]
    start = rows[0]['metrics']['node_cpu'][0]['value'][0]
    times = [(r['metrics']['node_cpu'][0]['value'][0] - start) / 60 for r in rows]
    def values(name):
        return [float(r['metrics'][name][0]['value'][1]) if r['metrics'][name] else None for r in rows]
    return times, values('gateway_requests'), values('node_cpu'), values('node_memory_used'), [v / 1024 / 1024 if v is not None else None for v in values('gateway_heap')]


def make_chart():
    t, throughput, cpu, memory, heap = read_samples()
    plt.rcParams.update({'font.family': 'DejaVu Sans', 'font.size': 9})
    fig, axes = plt.subplots(2, 2, figsize=(8.2, 4.2), dpi=180)
    charts = [(throughput, 'Gateway throughput', 'req/s', '#2cc8da'), (cpu, 'CPU do host', '%', '#2a7ae2'), (memory, 'Memória do host', '%', '#31be87'), (heap, 'Heap do Gateway', 'MB', '#f2b13f')]
    for ax, (vals, title, unit, color) in zip(axes.flat, charts):
        ax.plot(t, vals, color=color, marker='o', markersize=3, linewidth=2)
        ax.set_title(title, loc='left', fontweight='bold'); ax.set_xlabel('minutos'); ax.set_ylabel(unit); ax.grid(alpha=.2); ax.spines[['top', 'right']].set_visible(False)
    fig.suptitle('Série temporal Prometheus durante carga progressiva', x=.02, ha='left', fontweight='bold')
    fig.tight_layout(); path=os.path.join(ROOT, 'artifacts', 'presentation-assets', 'observed-load-timeseries.png'); fig.savefig(path, transparent=True, bbox_inches='tight'); plt.close(fig)
    return path


def main():
    path = make_chart(); prs = Presentation(INPUT); s = prs.slides.add_slide(prs.slide_layouts[0])
    base(s, 'Performance · observabilidade', 'k6 progressivo + Prometheus/Grafana', 'Execução: 09/12/2026 · estágios 1 → 5 → 10 → 20 VUs · amostragem Prometheus a cada 5 s.')
    s.shapes.add_picture(path, Inches(.55), Inches(1.72), width=Inches(7.35))
    card(s, 'Requisições', '1.065', '14,14 req/s no k6', 8.25, 1.85, CYAN)
    card(s, 'p95', '668 ms', 'threshold < 1.000 ms', 10.25, 1.85, GREEN)
    card(s, 'CPU host', '39,8%', 'máximo observado', 8.25, 3.62, BLUE)
    card(s, 'Heap Gateway', '91,9 MB', 'máximo observado', 10.25, 3.62, AMBER)
    text(s, 'Grafana disponível em http://localhost:3001 · Prometheus em http://localhost:9090. A coleta confirmou a série temporal de throughput, CPU, memória e heap; não há uma medição de CPU por container, pois o cAdvisor não está exposto no Compose atual.', .72, 5.55, 11.6, .55, 11, MUTED, False, PP_ALIGN.CENTER)
    prs.save(OUTPUT); print(OUTPUT, len(prs.slides))


if __name__ == '__main__': main()
