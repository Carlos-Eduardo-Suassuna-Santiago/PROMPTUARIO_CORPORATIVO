from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from pptx.oxml import parse_xml
from pptx.oxml.ns import nsdecls


INPUT = "promptuario-atualizado-analise-testes.pptx"
OUTPUT = "promptuario-atualizado-analise-testes-raci.pptx"

NAVY = RGBColor(16, 22, 51)
PANEL = RGBColor(25, 34, 76)
PANEL_ALT = RGBColor(31, 42, 91)
CYAN = RGBColor(34, 211, 238)
WHITE = RGBColor(242, 244, 255)
MUTED = RGBColor(174, 182, 218)
GRID = RGBColor(42, 50, 112)
GREEN = RGBColor(52, 211, 153)
AMBER = RGBColor(251, 191, 36)
PURPLE = RGBColor(167, 139, 250)


def set_cell(cell, text, fill, color=WHITE, bold=False, size=11, align=PP_ALIGN.CENTER):
    cell.fill.solid()
    cell.fill.fore_color.rgb = fill
    cell.margin_left = Inches(0.06)
    cell.margin_right = Inches(0.06)
    cell.margin_top = Inches(0.04)
    cell.margin_bottom = Inches(0.04)
    cell.vertical_anchor = MSO_ANCHOR.MIDDLE
    cell.text = text
    for paragraph in cell.text_frame.paragraphs:
        paragraph.alignment = align
        for run in paragraph.runs:
            run.font.name = "Calibri"
            run.font.size = Pt(size)
            run.font.bold = bold
            run.font.color.rgb = color
    tc_pr = cell._tc.get_or_add_tcPr()
    for tag in ("a:lnL", "a:lnR", "a:lnT", "a:lnB"):
        ln = parse_xml(f'<{tag} {nsdecls("a")} w="700"><a:solidFill><a:srgbClr val="2A3270"/></a:solidFill></{tag}>')
        tc_pr.append(ln)


def add_text(slide, x, y, w, h, text, size, color, bold=False, align=PP_ALIGN.LEFT):
    box = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = box.text_frame
    tf.clear()
    tf.word_wrap = True
    p = tf.paragraphs[0]
    p.alignment = align
    run = p.add_run()
    run.text = text
    run.font.name = "Calibri"
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.color.rgb = color
    return box


def main():
    prs = Presentation(INPUT)
    # Atualiza o slide original sem alterar a divisão de responsabilidades já descrita.
    original = prs.slides[9]
    footer = original.shapes[18]
    footer.text = "Git Flow obrigatório: branches de feature, PR revisado por ao menos 1 par e Conventional Commits.  |  Ver matriz RACI no slide seguinte."
    for p in footer.text_frame.paragraphs:
        for run in p.runs:
            run.font.name = "Calibri"
            run.font.size = Pt(10.5)
            run.font.color.rgb = MUTED

    # Cria o slide com o mesmo formato widescreen e linguagem visual do deck.
    # O arquivo de origem contém apenas um layout-base; ele é suficiente porque
    # todos os elementos do novo slide são posicionados explicitamente.
    blank = prs.slide_layouts[0]
    slide = prs.slides.add_slide(blank)
    bg = slide.background.fill
    bg.solid()
    bg.fore_color.rgb = NAVY

    add_text(slide, 0.5, 0.35, 6, 0.25, "GOVERNANÇA", 10, CYAN, True)
    add_text(slide, 0.5, 0.62, 9, 0.45, "Matriz RACI — divisão de responsabilidades", 26, WHITE, True)
    add_text(slide, 0.5, 1.12, 9, 0.3, "Papéis definidos para execução, decisão e consulta nas principais entregas do ecossistema.", 11, MUTED)

    rows = [
        ("Arquitetura, Gateway e contratos AMQP", "A/R", "C", "C", "C"),
        ("Backend, MongoDB e integração com IA", "C", "A/R", "C", "C"),
        ("SPA, rotas protegidas e telas clínicas", "C", "C", "A/R", "C"),
        ("Testes, CI/CD, observabilidade e LGPD", "C", "C", "C", "A/R"),
        ("Integração final e revisão de PRs", "A", "R", "R", "R"),
    ]
    table = slide.shapes.add_table(len(rows) + 1, 5, Inches(0.5), Inches(1.65), Inches(9.0), Inches(2.95)).table
    widths = [3.8, 1.3, 1.3, 1.3, 1.3]
    for col, width in zip(table.columns, widths):
        col.width = Inches(width)
    headers = ["ENTREGA / DECISÃO", "CARLOS\nTECH LEAD", "EVERTON\nBACKEND & IA", "DOUGLAS\nFRONTEND", "EDUARDO\nQA & DEVOPS"]
    for c, text in enumerate(headers):
        set_cell(table.cell(0, c), text, PANEL_ALT, CYAN if c == 0 else WHITE, True, 10, PP_ALIGN.CENTER)
    for r, row in enumerate(rows, start=1):
        set_cell(table.cell(r, 0), row[0], PANEL if r % 2 else PANEL_ALT, WHITE, True, 10.5, PP_ALIGN.LEFT)
        for c, value in enumerate(row[1:], start=1):
            if value == "A/R":
                color = GREEN
            elif value == "A":
                color = AMBER
            elif value == "R":
                color = CYAN
            else:
                color = MUTED
            set_cell(table.cell(r, c), value, PANEL if r % 2 else PANEL_ALT, color, True, 14)

    # Legenda e regra de governança.
    add_text(slide, 0.5, 4.82, 9, 0.25, "R = Responsible (executa)   |   A = Accountable (responde pela decisão)   |   C = Consulted (é consultado)", 10, MUTED)
    add_text(slide, 0.5, 5.08, 9, 0.25, "Regra: cada entrega possui um único Accountable; o Tech Lead coordena dependências e a revisão cruzada permanece obrigatória.", 10, MUTED)

    # Move o slide recém-criado para logo depois do slide 10.
    slides = prs.slides._sldIdLst
    new_id = slides[-1]
    slides.remove(new_id)
    slides.insert(10, new_id)
    prs.save(OUTPUT)
    print(OUTPUT)


if __name__ == "__main__":
    main()
