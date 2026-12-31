#!/usr/bin/env python3
"""Gera a base de alimentos embarcada no Stigler a partir do USDA SR Legacy e da TACO.

Uso:
    python3 -I tools/base-alimentos/gera.py <JSON ou ZIP do SR Legacy> --taco <planilha .xlsx>
        [--saida ARQUIVO]

Lê a curadoria em selecao.json (ao lado deste script), busca na fonte de cada item os nutrientes
por 100 g e grava core/src/main/resources/alimentos/base.json no formato "stigler.alimentos"
(docs/formatos.md).

Regras:
- Todo valor nutricional vem do arquivo da fonte. Nada é estimado nem completado aqui.
- Nutriente que o item não tem na fonte vira null. Zero só quando a fonte traz zero ou, na TACO,
  "Tr" (traço).
- Preço e rendimento vêm da curadoria e são ESTIMATIVAS: todo item sai com preco_estimado = true.
- A saída não leva data nem nada que mude entre execuções: mesma entrada, mesmo arquivo.

Só usa a biblioteca padrão do Python 3.
"""

import argparse
import json
import re
import sys
import zipfile
import xml.etree.ElementTree as ET
from decimal import ROUND_HALF_EVEN, Decimal, InvalidOperation
from pathlib import Path

PASTA = Path(__file__).resolve().parent
SELECAO = PASTA / "selecao.json"
SAIDA_PADRAO = PASTA.parents[1] / "core/src/main/resources/alimentos/base.json"

FONTE_NOME = "USDA FoodData Central, SR Legacy"
FONTE_LICENCA = "Domínio público (CC0 1.0)"
FONTE_URL = "https://fdc.nal.usda.gov/"
FONTE_ARQUIVO = "https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_json_2018-04.zip"
# Citação sugerida pela USDA na página inicial do FoodData Central (seção "Licensing").
FONTE_CITACAO = (
    "U.S. Department of Agriculture, Agricultural Research Service, Beltsville Human Nutrition "
    "Research Center. FoodData Central. [Internet]. [cited (enter date)]. Available from "
    "https://fdc.nal.usda.gov/."
)
URL_DO_ITEM = "https://fdc.nal.usda.gov/food-details/{fdc_id}/nutrients"

TACO_NOME = "TACO, 4ª edição (NEPA/Unicamp, 2011)"
TACO_LICENCA = "Reprodução permitida com citação da fonte"
TACO_URL = (
    "https://nepa.unicamp.br/wp-content/uploads/sites/27/2023/10/"
    "taco_4_edicao_ampliada_e_revisada.pdf"
)
TACO_ARQUIVO = "https://nepa.unicamp.br/wp-content/uploads/sites/27/2023/10/Taco-4a-Edicao.xlsx"
TACO_CITACAO = (
    "NEPA - Núcleo de Estudos e Pesquisas em Alimentação. Tabela Brasileira de Composição de "
    "Alimentos - TACO. 4. ed. revisada e ampliada. Campinas: NEPA/Unicamp, 2011."
)

# Aba da planilha da TACO e, para cada coluna lida, o cabeçalho (linhas 1 a 3 juntas) esperado.
TACO_ABA = "CMVCol taco3"
TACO_COLUNAS = {
    "energia_kcal": ("D", "Energia (kcal)"),
    "proteina_g": ("F", "Proteína (g)"),
    "gordura_g": ("G", "Lipídeos (g)"),
    "carboidrato_g": ("I", "Carbo- idrato (g)"),
    "fibra_g": ("J", "Fibra Alimentar (g)"),
    "calcio_mg": ("L", "Cálcio (mg)"),
    "magnesio_mg": ("M", "Magnésio (mg)"),
    "manganes_mg": ("O", "Manganês (mg)"),
    "fosforo_mg": ("P", "Fósforo (mg)"),
    "ferro_mg": ("Q", "Ferro (mg)"),
    "sodio_mg": ("R", "Sódio (mg)"),
    "potassio_mg": ("S", "Potássio (mg)"),
    "cobre_mg": ("T", "Cobre (mg)"),
    "zinco_mg": ("U", "Zinco (mg)"),
    # "mcg" na planilha é micrograma (µg).
    "retinol_ug": ("V", "Retinol (mcg)"),
    "vitamina_a_ug": ("X", "RAE (mcg)"),
    "tiamina_mg": ("Y", "Tiamina (mg)"),
    "riboflavina_mg": ("Z", "Riboflavina (mg)"),
    "vitamina_b6_mg": ("AA", "Piridoxina (mg)"),
    "niacina_mg": ("AB", "Niacina (mg)"),
    "vitamina_c_mg": ("AC", "Vitamina C (mg)"),
}
# O que a TACO não mede e fica null em todo item dela: folato, vitaminas B12, D, E e K e selênio.
XLSX = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
XLSX_REL = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"

# Número do nutriente no SR Legacy -> (chave no app, unidade esperada na fonte, nome esperado na
# fonte). A ordem é a de Nutrients.all, em core/model/Nutrient.kt. O nome é conferido para um
# número trocado não passar: 320 é a vitamina A em equivalentes de atividade de retinol (RAE), 319 é
# só o retinol (vitamina A pré-formada), 323 é o alfa-tocoferol, 328 é a vitamina D em µg (324 é a
# mesma em UI), 435 é o folato em equivalentes de folato dietético (DFE) e 430 é a filoquinona.
# Iodo não existe em nenhuma das duas fontes, por isso não está aqui.
NUTRIENTES = [
    ("208", "energia_kcal", "kcal", "Energy"),
    ("203", "proteina_g", "g", "Protein"),
    ("205", "carboidrato_g", "g", "Carbohydrate, by difference"),
    ("204", "gordura_g", "g", "Total lipid (fat)"),
    ("291", "fibra_g", "g", "Fiber, total dietary"),
    ("320", "vitamina_a_ug", "µg", "Vitamin A, RAE"),
    ("319", "retinol_ug", "µg", "Retinol"),
    ("404", "tiamina_mg", "mg", "Thiamin"),
    ("405", "riboflavina_mg", "mg", "Riboflavin"),
    ("406", "niacina_mg", "mg", "Niacin"),
    ("415", "vitamina_b6_mg", "mg", "Vitamin B-6"),
    ("435", "folato_ug", "µg", "Folate, DFE"),
    ("418", "vitamina_b12_ug", "µg", "Vitamin B-12"),
    ("401", "vitamina_c_mg", "mg", "Vitamin C, total ascorbic acid"),
    ("328", "vitamina_d_ug", "µg", "Vitamin D (D2 + D3)"),
    ("323", "vitamina_e_mg", "mg", "Vitamin E (alpha-tocopherol)"),
    ("430", "vitamina_k_ug", "µg", "Vitamin K (phylloquinone)"),
    ("301", "calcio_mg", "mg", "Calcium, Ca"),
    ("303", "ferro_mg", "mg", "Iron, Fe"),
    ("304", "magnesio_mg", "mg", "Magnesium, Mg"),
    ("305", "fosforo_mg", "mg", "Phosphorus, P"),
    ("306", "potassio_mg", "mg", "Potassium, K"),
    ("309", "zinco_mg", "mg", "Zinc, Zn"),
    ("312", "cobre_mg", "mg", "Copper, Cu"),
    ("315", "manganes_mg", "mg", "Manganese, Mn"),
    ("317", "selenio_ug", "µg", "Selenium, Se"),
    ("307", "sodio_mg", "mg", "Sodium, Na"),
]

# Nomes dos enums de core/model/FoodTags.kt e Food.kt, em minúsculas.
GRUPOS = {
    "cereais", "tuberculos", "leguminosas", "verduras", "frutas", "carne_bovina", "carne_suina",
    "aves", "miudos", "peixes", "ovos", "laticinios", "oleaginosas", "oleos", "outros",
}
ALERGENICOS = {
    "leite", "lactose", "ovo", "amendoim", "castanhas", "soja", "gluten", "peixe", "crustaceos",
    "gergelim",
}
# Na ordem do dia. A curadoria só nomeia almoco, lanche e jantar: café da manhã, lanche da manhã e
# ceia saem da regra de grupo do app (core/menu/MealFit.kt). Nomear uma das novas num item desliga
# a regra para ele.
REFEICOES = ["cafe", "lanche_manha", "almoco", "lanche", "jantar", "ceia"]

ID_VALIDO = re.compile(r"[a-z][a-z0-9]*(_[a-z0-9]+)*")
ALGARISMOS = 4  # algarismos significativos dos valores por porção


def carrega_json(caminho):
    """Lê um JSON com os números decimais exatos, sem passar por ponto flutuante."""
    with open(caminho, encoding="utf-8") as arquivo:
        return json.load(arquivo, parse_float=Decimal)


def carrega_sr_legacy(caminho):
    """Devolve {fdc_id: item} do arquivo da USDA (JSON solto ou dentro do ZIP original)."""
    caminho = Path(caminho)
    if not caminho.is_file():
        sys.exit(f"Arquivo do SR Legacy não encontrado: {caminho}")
    if caminho.suffix.lower() == ".zip":
        with zipfile.ZipFile(caminho) as pacote:
            nomes = [n for n in pacote.namelist() if n.lower().endswith(".json")]
            if len(nomes) != 1:
                sys.exit(f"O ZIP deveria ter um único JSON; tem {len(nomes)}.")
            with pacote.open(nomes[0]) as arquivo:
                dados = json.load(arquivo, parse_float=Decimal)
    else:
        dados = carrega_json(caminho)
    itens = dados.get("SRLegacyFoods") if isinstance(dados, dict) else None
    if not isinstance(itens, list):
        sys.exit("O arquivo não parece o SR Legacy: falta a lista \"SRLegacyFoods\".")
    return {item["fdcId"]: item for item in itens}


def linhas_da_aba(caminho, aba):
    """{número da linha: {coluna: texto}} de uma aba do .xlsx (um ZIP de XML)."""
    with zipfile.ZipFile(caminho) as pacote:
        textos = [
            "".join(t.text or "" for t in si.iter(XLSX + "t"))
            for si in ET.fromstring(pacote.read("xl/sharedStrings.xml")).findall(XLSX + "si")
        ]
        alvos = {
            r.get("Id"): r.get("Target")
            for r in ET.fromstring(pacote.read("xl/_rels/workbook.xml.rels"))
        }
        livro = ET.fromstring(pacote.read("xl/workbook.xml"))
        ids = [s.get(XLSX_REL) for s in livro.iter(XLSX + "sheet") if s.get("name") == aba]
        if len(ids) != 1:
            sys.exit(f"A planilha da TACO não tem a aba \"{aba}\".")
        folha = ET.fromstring(pacote.read("xl/" + alvos[ids[0]].removeprefix("/xl/")))
    linhas = {}
    for linha in folha.iter(XLSX + "row"):
        celulas = {}
        for celula in linha.findall(XLSX + "c"):
            valor = celula.find(XLSX + "v")
            if valor is None or valor.text is None:
                continue
            lido = textos[int(valor.text)] if celula.get("t") == "s" else valor.text
            celulas[celula.get("r").rstrip("0123456789")] = lido.strip()
        linhas[int(linha.get("r"))] = celulas
    return linhas


def carrega_taco(caminho):
    """Devolve {número do alimento: células da linha} da planilha original da TACO."""
    caminho = Path(caminho)
    if not caminho.is_file():
        sys.exit(f"Planilha da TACO não encontrada: {caminho}")
    linhas = linhas_da_aba(caminho, TACO_ABA)
    for chave, (coluna, esperado) in TACO_COLUNAS.items():
        partes = (linhas.get(n, {}).get(coluna, "") for n in (1, 2, 3))
        cabecalho = " ".join(p for p in partes if p)
        if cabecalho != esperado:
            sys.exit(f"TACO: a coluna {coluna} ({chave}) tem cabeçalho \"{cabecalho}\", esperado \"{esperado}\".")
    alimentos = {}
    for celulas in linhas.values():
        numero_taco = celulas.get("A", "")
        if numero_taco.isdigit() and celulas.get("B"):
            if int(numero_taco) in alimentos:
                sys.exit(f"TACO: número de alimento repetido na planilha: {numero_taco}.")
            alimentos[int(numero_taco)] = celulas
    return alimentos


def nutrientes_da_taco(celulas, onde, erros):
    """Como nutrientes_por_100g. "NA", "*" e vazio viram None; "Tr" (traço) vira 0."""
    valores = {}
    for _, chave, _, _ in NUTRIENTES:
        coluna = TACO_COLUNAS.get(chave, (None, None))[0]
        lido = celulas.get(coluna, "")
        if lido in ("", "NA", "*"):
            valores[chave] = None  # inclui o que a TACO não tem (vitamina K, folato, selênio...)
        elif lido == "Tr":
            valores[chave] = Decimal(0)
        else:
            try:
                valores[chave] = Decimal(lido)
            except InvalidOperation:
                erros.append(f"{onde}: valor de {chave} não entendido na TACO: \"{lido}\".")
                continue
            if valores[chave] < 0:
                erros.append(f"{onde}: {chave} negativo na fonte ({lido}).")
    return valores


def arredonda(valor):
    """Arredonda para ALGARISMOS algarismos significativos (meio para o par)."""
    if valor == 0:
        return Decimal(0)
    passo = Decimal(1).scaleb(valor.adjusted() - ALGARISMOS + 1)
    return valor.quantize(passo, rounding=ROUND_HALF_EVEN)


def numero(valor):
    """Decimal -> número JSON sem zeros à direita e sem notação científica."""
    texto = format(valor, "f")
    if "." in texto:
        texto = texto.rstrip("0").rstrip(".")
    return "0" if texto in ("", "-0") else texto


def texto(valor):
    return json.dumps(valor, ensure_ascii=False)


def nutrientes_por_100g(item, onde, erros):
    """{chave do app: Decimal ou None} com o que o item traz na fonte."""
    encontrados = {}
    for registro in item.get("foodNutrients", []):
        nutriente = registro.get("nutrient", {})
        encontrados[nutriente.get("number")] = (
            registro.get("amount"), nutriente.get("unitName"), nutriente.get("name"),
        )
    valores = {}
    for codigo, chave, unidade, nome in NUTRIENTES:
        quantidade, unidade_fonte, nome_fonte = encontrados.get(codigo, (None, None, None))
        if quantidade is None:
            valores[chave] = None  # ausente na fonte = desconhecido, nunca zero
            continue
        if unidade_fonte != unidade:
            erros.append(f"{onde}: nutriente {codigo} veio em \"{unidade_fonte}\", esperado \"{unidade}\".")
        if nome_fonte != nome:
            erros.append(f"{onde}: o nutriente {codigo} se chama \"{nome_fonte}\" na fonte, esperado \"{nome}\".")
        quantidade = Decimal(quantidade)
        if quantidade < 0:
            erros.append(f"{onde}: nutriente {codigo} negativo na fonte ({quantidade}).")
        valores[chave] = quantidade
    return valores


def confere_curadoria(escolha, onde, erros):
    """Confere os campos que são do projeto. Devolve False se o item não puder ser gerado."""
    antes = len(erros)

    def positivo(campo):
        valor = escolha.get(campo)
        if isinstance(valor, bool) or not isinstance(valor, (int, Decimal)) or valor <= 0:
            erros.append(f"{onde}: \"{campo}\" deve ser um número maior que zero.")

    if escolha.get("fonte", "usda") == "taco":
        textos, inteiros = ("nome", "nome_curto", "descricao_taco"), ("taco_numero",)
    else:
        textos, inteiros = ("nome", "nome_curto", "descricao_usda"), ("fdc_id", "ndb_number")
    for campo in textos:
        if not isinstance(escolha.get(campo), str) or not escolha[campo].strip():
            erros.append(f"{onde}: falta \"{campo}\".")
    for campo in inteiros:
        if isinstance(escolha.get(campo), bool) or not isinstance(escolha.get(campo), int):
            erros.append(f"{onde}: \"{campo}\" deve ser um número inteiro.")
    for campo in ("porcao_g", "max_porcoes_dia", "rendimento", "preco_kg_compra"):
        positivo(campo)
    if escolha.get("grupo") not in GRUPOS:
        erros.append(f"{onde}: grupo desconhecido \"{escolha.get('grupo')}\".")
    for alergenico in escolha.get("alergenicos", []):
        if alergenico not in ALERGENICOS:
            erros.append(f"{onde}: alergênico desconhecido \"{alergenico}\".")
    refeicoes = escolha.get("refeicoes")
    if not isinstance(refeicoes, list) or not refeicoes or any(r not in REFEICOES for r in refeicoes):
        erros.append(f"{onde}: \"refeicoes\" deve ter ao menos uma de {REFEICOES}.")
    return len(erros) == antes


def origem_usda(escolha, fonte, onde, erros):
    """(nutrientes por 100 g, campos de "fonte") de um item do SR Legacy, ou None se houver erro."""
    fdc_id = escolha["fdc_id"]
    item = fonte.get(fdc_id)
    if item is None:
        erros.append(f"{onde}: fdc_id {fdc_id} não existe no SR Legacy.")
        return None
    if item.get("description") != escolha["descricao_usda"]:
        erros.append(
            f"{onde}: a descrição do fdc_id {fdc_id} não bate com a curadoria.\n"
            f"    curadoria: {escolha['descricao_usda']}\n"
            f"    USDA:      {item.get('description')}"
        )
        return None
    if item.get("ndbNumber") != escolha["ndb_number"]:
        erros.append(
            f"{onde}: ndb_number {escolha['ndb_number']} não bate com o da USDA ({item.get('ndbNumber')})."
        )
        return None

    return nutrientes_por_100g(item, onde, erros), [
        f"\"nome\": {texto(FONTE_NOME)}",
        f"\"id\": {texto(str(fdc_id))}",
        f"\"licenca\": {texto(FONTE_LICENCA)}",
        f"\"url\": {texto(URL_DO_ITEM.format(fdc_id=fdc_id))}",
        f"\"ndb\": {escolha['ndb_number']}",
        f"\"descricao_original\": {texto(escolha['descricao_usda'])}",
    ]


def origem_taco(escolha, taco, onde, erros):
    """(nutrientes por 100 g, campos de "fonte") de um item da TACO, ou None se houver erro."""
    numero_taco = escolha["taco_numero"]
    celulas = taco.get(numero_taco)
    if celulas is None:
        erros.append(f"{onde}: o alimento nº {numero_taco} não existe na TACO.")
        return None
    if celulas["B"] != escolha["descricao_taco"]:
        erros.append(
            f"{onde}: a descrição do alimento nº {numero_taco} da TACO não bate com a curadoria.\n"
            f"    curadoria: {escolha['descricao_taco']}\n"
            f"    TACO:      {celulas['B']}"
        )
        return None
    return nutrientes_da_taco(celulas, onde, erros), [
        f"\"nome\": {texto(TACO_NOME)}",
        f"\"id\": {texto(str(numero_taco))}",
        f"\"licenca\": {texto(TACO_LICENCA)}",
        f"\"url\": {texto(TACO_URL)}",
        f"\"descricao_original\": {texto(escolha['descricao_taco'])}",
    ]


def gera_alimento(escolha, fontes, erros):
    """Linhas JSON de um alimento, ou None se houver erro."""
    onde = f"alimento \"{escolha.get('id')}\""
    if not confere_curadoria(escolha, onde, erros):
        return None

    le_origem = origem_taco if escolha.get("fonte") == "taco" else origem_usda
    lido = le_origem(escolha, fontes[escolha.get("fonte", "usda")], onde, erros)
    if lido is None:
        return None
    por_100g, campos_origem = lido

    porcao = Decimal(escolha["porcao_g"])
    por_porcao = {
        chave: None if valor is None else arredonda(valor * porcao / 100)
        for chave, valor in por_100g.items()
    }
    # Preço da porção pronta: preço de compra corrigido pelo rendimento.
    preco = Decimal(escolha["preco_kg_compra"]) / Decimal(escolha["rendimento"]) * porcao / 1000
    preco = preco.quantize(Decimal("0.0001"), rounding=ROUND_HALF_EVEN)

    refeicoes = [r for r in REFEICOES if r in escolha["refeicoes"]]
    nutrientes = ", ".join(
        f"{texto(chave)}: {'null' if valor is None else numero(valor)}"
        for chave, valor in por_porcao.items()
    )
    origem = ", ".join(campos_origem)
    linhas = [
        f"\"id\": {texto(escolha['id'])}, \"nome\": {texto(escolha['nome'])}, "
        f"\"nome_curto\": {texto(escolha['nome_curto'])}",
        f"\"grupo\": {texto(escolha['grupo'])}, \"alergenicos\": {texto(escolha.get('alergenicos', []))}, "
        f"\"refeicoes\": {texto(refeicoes)}",
        f"\"porcao_g\": {numero(porcao)}, \"max_porcoes_dia\": {numero(Decimal(escolha['max_porcoes_dia']))}, "
        f"\"preco_porcao\": {numero(preco)}, \"preco_estimado\": true, "
        f"\"rendimento\": {numero(Decimal(escolha['rendimento']))}",
        f"\"nutrientes\": {{{nutrientes}}}",
        f"\"fonte\": {{{origem}}}",
    ]
    if escolha.get("observacao"):
        linhas.append(f"\"observacao\": {texto(escolha['observacao'])}")
    return "    {" + ",\n     ".join(linhas) + "}"


def gera(fontes_lidas):
    escolhas = carrega_json(SELECAO).get("alimentos")
    if not isinstance(escolhas, list) or not escolhas:
        sys.exit(f"{SELECAO.name}: falta a lista \"alimentos\".")

    erros = []
    ids = set()
    itens_da_fonte = set()
    alimentos = []
    for posicao, escolha in enumerate(escolhas, start=1):
        identificador = escolha.get("id")
        if not isinstance(identificador, str) or not ID_VALIDO.fullmatch(identificador):
            erros.append(f"alimento nº {posicao}: id inválido \"{identificador}\" (use snake_case sem acento).")
            continue
        if identificador in ids:
            erros.append(f"alimento \"{identificador}\": id repetido.")
            continue
        ids.add(identificador)
        fonte = escolha.get("fonte", "usda")
        if fonte not in ("usda", "taco"):
            erros.append(f"alimento \"{identificador}\": fonte desconhecida \"{fonte}\" (usda ou taco).")
            continue
        campo = "taco_numero" if fonte == "taco" else "fdc_id"
        if (fonte, escolha.get(campo)) in itens_da_fonte:
            erros.append(f"alimento \"{identificador}\": {campo} {escolha.get(campo)} repetido.")
            continue
        itens_da_fonte.add((fonte, escolha.get(campo)))
        if fontes_lidas[fonte] is None:
            sys.exit("A curadoria tem itens da TACO: passe a planilha em --taco.")
        alimento = gera_alimento(escolha, fontes_lidas, erros)
        if alimento is not None:
            alimentos.append(alimento)

    if erros:
        print(f"{len(erros)} erro(s). Nada foi gravado.", file=sys.stderr)
        for erro in erros:
            print(f"- {erro}", file=sys.stderr)
        sys.exit(1)

    fontes = ",\n     ".join([
        f"\"nome\": {texto(FONTE_NOME)}",
        "\"versao\": \"abril de 2018\"",
        f"\"licenca\": {texto(FONTE_LICENCA)}",
        f"\"url\": {texto(FONTE_URL)}",
        f"\"arquivo\": {texto(FONTE_ARQUIVO)}",
        f"\"citacao\": {texto(FONTE_CITACAO)}",
    ])
    fontes_taco = ",\n     ".join([
        f"\"nome\": {texto(TACO_NOME)}",
        "\"versao\": \"4ª edição revisada e ampliada, 2011\"",
        f"\"licenca\": {texto(TACO_LICENCA)}",
        f"\"url\": {texto(TACO_URL)}",
        f"\"arquivo\": {texto(TACO_ARQUIVO)}",
        f"\"citacao\": {texto(TACO_CITACAO)}",
    ])
    notas = [
        "Arquivo gerado por tools/base-alimentos/gera.py. Não edite à mão: mude a curadoria e gere de novo.",
        "Os valores nutricionais vêm da fonte de cada item, por porção pronta para comer; null = a fonte "
        "não informa.",
        "Nomes em português, grupos, alergênicos, porções e limites são do projeto. A correspondência "
        "com o alimento brasileiro pode ser aproximada (veja \"observacao\").",
        "Os preços são ESTIMATIVAS do projeto, não preços pesquisados, e o rendimento também.",
    ]
    return "\n".join([
        "{",
        "  \"formato\": \"stigler.alimentos\",",
        "  \"versao\": 1,",
        "  \"exemplo\": false,",
        "  \"fontes\": [",
        "    {" + fontes + "},",
        "    {" + fontes_taco + "}",
        "  ],",
        "  \"notas\": [",
        ",\n".join(f"    {texto(nota)}" for nota in notas),
        "  ],",
        "  \"alimentos\": [",
        ",\n".join(alimentos),
        "  ],",
        "  \"metas\": []",
        "}",
        "",
    ]), len(alimentos)


def main():
    parser = argparse.ArgumentParser(description="Gera a base de alimentos do Stigler a partir do SR Legacy e da TACO.")
    parser.add_argument("sr_legacy", help="JSON do SR Legacy (ou o ZIP original da USDA)")
    parser.add_argument("--taco", help="planilha original da TACO, 4ª edição (.xlsx)")
    parser.add_argument("--saida", type=Path, default=SAIDA_PADRAO, help=f"padrão: {SAIDA_PADRAO}")
    args = parser.parse_args()

    conteudo, quantidade = gera({
        "usda": carrega_sr_legacy(args.sr_legacy),
        "taco": carrega_taco(args.taco) if args.taco else None,
    })
    json.loads(conteudo)  # a saída montada à mão precisa ser JSON válido
    args.saida.parent.mkdir(parents=True, exist_ok=True)
    args.saida.write_text(conteudo, encoding="utf-8", newline="\n")
    print(f"{quantidade} alimentos gravados em {args.saida} ({len(conteudo.encode('utf-8'))} bytes).")


if __name__ == "__main__":
    main()
