# Formatos de arquivo do Stigler

São três formatos JSON, com chaves em português para poderem ser editados à mão. Todos começam
com `formato` e `versao` (hoje, `1`). Os exemplos do projeto são **fictícios** (`"exemplo": true`).

Regras gerais:

- **`null` (ou chave ausente) = desconhecido.** Nunca é zero. Se o alimento não tem a informação,
  não escreva `0`.
- Chaves que o app não conhece são ignoradas.
- Números usam ponto decimal, sem aspas, e não podem ser negativos.
- Um erro de formato recusa o arquivo e diz o item e o campo. Problemas toleráveis viram avisos.
- Não versione arquivos com dados pessoais. No repositório, só arquivos `exemplo-*`.

## Alimentos (`stigler.alimentos`)

Exemplo completo: [exemplo-alimentos.json](exemplo-alimentos.json).

```json
{"formato": "stigler.alimentos", "versao": 1, "exemplo": true,
 "alimentos": [
   {"id": "arroz", "nome": "Arroz cozido", "nome_curto": "Arroz", "porcao_g": 100,
    "preco_porcao": 0.50, "refeicoes": ["almoco", "jantar"], "max_porcoes_dia": 4,
    "nutrientes": {"energia_kcal": 150, "proteina_g": 3, "vitamina_k_ug": null}}],
 "metas": [{"nutriente": "proteina_g", "min": 120}, {"nutriente": "sodio_mg", "max": 2300}]}
```

- Obrigatórios: `id` (sem repetição), `nome`, `porcao_g` (> 0, peso pronto para comer).
- `preco_porcao` é em reais. No lugar dele pode ir `preco_kg` (a porção é calculada). Sem nenhum
  dos dois, o preço é desconhecido e o alimento fica **fora do gerador de cardápio**.
- `refeicoes`: `almoco`, `lanche`, `jantar`. Ausente = todas.
- `max_porcoes_dia`: ausente = sem limite.
- Os valores de `nutrientes` são **por porção**. Chaves: `energia_kcal`, `proteina_g`,
  `carboidrato_g`, `gordura_g`, `fibra_g`, `calcio_mg`, `ferro_mg`, `vitamina_c_mg`, `sodio_mg`,
  `zinco_mg`, `vitamina_k_ug`.
- `metas`: por dia, com `min` e/ou `max`. O gerador nunca afrouxa uma meta: se não houver
  cardápio possível, ele avisa.

## Ficha de treino (`stigler.ficha`)

Exemplo completo: [exemplo-ficha.json](exemplo-ficha.json).

```json
{"formato": "stigler.ficha", "versao": 1, "exemplo": true, "nome": "Ficha de exemplo",
 "treinos": [{"id": "A", "nome": "Treino A", "dia_semana": 1, "exercicios": [
   {"id": "supino", "nome": "Supino com halteres", "tipo": "repeticoes", "series": 3,
    "min": 8, "max": 12, "por_lado": false, "rir_min": 1, "rir_max": 2, "descanso_s": 120,
    "alternativa": "Flexão de braço"}]}],
 "progressao": {"tipo": "dupla", "passo_carga_kg_min": 1, "passo_carga_kg_max": 2}}
```

- `dia_semana`: 1 = segunda ... 7 = domingo (opcional).
- `tipo`: `repeticoes` (padrão) ou `tempo` (`min`/`max` em segundos).
- `movimento` (opcional): `squat`, `hinge`, `push_horizontal`, `push_vertical`,
  `pull_horizontal`, `pull_vertical`, `lateral_raise`, `curl`, `triceps`, `core_hold`, `carry`,
  `other`. Ausente = deduzido pelo nome.
- Progressão dupla: mesma carga até todas as séries chegarem a `max`; aí a carga sobe
  `passo_carga_kg_max` (padrão 2) e o alvo volta a `min`.

## Backup (`stigler.backup`)

É gerado pelo app e contém **dados pessoais**: não publique.

```json
{"formato": "stigler.backup", "versao": 1,
 "exportado_em": "2000-01-01T12:00:00Z", "versao_app": "0.0-exemplo",
 "alimentos": [], "metas": [], "banidos": [], "ficha": null,
 "cardapio": [{"data": "2000-01-01", "alimento": "arroz", "refeicao": "almoco",
               "porcoes": 2, "travado": false, "comido": true}],
 "sessoes": [{"data": "2000-01-01", "treino": "A", "terminada": true, "series": [
   {"exercicio": "supino", "indice": 0, "carga_kg": null, "repeticoes": 10, "rir": 2}]}],
 "pesos": [{"data": "2000-01-01", "kg": 100}],
 "xp": [{"data": "2000-01-01", "motivo": "workout_done"}]}
```

- `alimentos`, `metas` e `ficha` seguem os formatos acima.
- `carga_kg` `null` = peso do corpo.
- Um backup de versão mais nova que a do app é recusado: atualize o app.
