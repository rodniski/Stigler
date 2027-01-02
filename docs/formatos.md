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
    "nutrientes": {"energia_kcal": 150, "proteina_g": 3, "vitamina_k_ug": null},
    "grupo": "cereais", "alergenicos": [], "preco_estimado": true, "rendimento": 2.5,
    "fonte": {"nome": "Tabela de exemplo", "id": "123", "licenca": "Licença de exemplo",
              "url": "https://example.org/123"}}],
 "metas": [{"nutriente": "proteina_g", "min": 120}, {"nutriente": "sodio_mg", "max": 2300}]}
```

- Obrigatórios: `id` (sem repetição), `nome`, `porcao_g` (> 0, peso pronto para comer).
- `preco_porcao` é em reais. No lugar dele pode ir `preco_kg` (a porção é calculada). Sem nenhum
  dos dois, o preço é desconhecido e o alimento fica **fora do gerador de cardápio**.
- `refeicoes`: `cafe`, `lanche_manha`, `almoco`, `lanche` (o da tarde), `jantar`, `ceia`.
  Ausente = todas. Um alimento que só nomeia `almoco`, `lanche` e `jantar` (os arquivos antigos)
  continua valendo: se serve no `lanche`, o app o aceita também no lanche da manhã e, conforme o
  `grupo`, no café da manhã e na ceia. Quem nomeia uma das refeições novas é levado ao pé da letra.
- `max_porcoes_dia`: ausente = sem limite.
- Os valores de `nutrientes` são **por porção**. Chaves:
  - energia e macronutrientes: `energia_kcal`, `proteina_g`, `carboidrato_g`, `gordura_g`,
    `fibra_g`;
  - vitaminas: `vitamina_a_ug` (em equivalentes de retinol, RAE), `retinol_ug` (a vitamina A já
    pronta), `tiamina_mg`, `riboflavina_mg`, `niacina_mg` (só a niacina pronta), `vitamina_b6_mg`,
    `folato_ug` (em equivalentes de folato, DFE), `vitamina_b12_ug`, `vitamina_c_mg`,
    `vitamina_d_ug` (D2 + D3), `vitamina_e_mg` (alfa-tocoferol), `vitamina_k_ug` (filoquinona);
  - minerais: `calcio_mg`, `ferro_mg`, `magnesio_mg`, `fosforo_mg`, `potassio_mg`, `zinco_mg`,
    `cobre_mg`, `manganes_mg`, `selenio_ug`, `sodio_mg`.

  Nenhuma chave é obrigatória. Arquivo feito antes de o app ter todas elas (só com as onze
  primeiras: energia, macronutrientes, fibra, cálcio, ferro, vitamina C, sódio, zinco e vitamina K)
  continua sendo lido: o que falta fica desconhecido, e os alimentos da base embarcada são
  completados pelo app. Iodo não tem chave: nenhuma das fontes da base traz o dado.
- `metas`: por dia, com `min` e/ou `max`. O gerador nunca afrouxa uma meta: se não houver
  cardápio possível, ele avisa. Duas metas são só acompanhadas, `vitamina_d_ug` e `niacina_mg`: o
  app mostra o progresso, mas o gerador não exige o `min` delas (o `max`, se houver, vale). Arquivo
  sem as metas das vitaminas e dos minerais mais novos recebe as que faltam, calculadas pelas
  respostas das perguntas iniciais; as metas que estão no arquivo não são alteradas.

Campos opcionais de cada alimento (ausentes = não informados):

- `grupo`: `cereais`, `tuberculos`, `leguminosas`, `verduras`, `frutas`, `carne_bovina`,
  `carne_suina`, `aves`, `miudos`, `peixes`, `ovos`, `laticinios`, `oleaginosas`, `oleos` ou
  `outros`.
- `alergenicos`: lista com `leite`, `lactose`, `ovo`, `amendoim`, `castanhas`, `soja`, `gluten`,
  `peixe`, `crustaceos`, `gergelim`. Leite comum leva `leite` e `lactose`; leite sem lactose, só
  `leite`.
- Um `grupo` ou alergênico que o app não conhece vira **aviso** e é ignorado, não recusa o arquivo.
  Confira a grafia: um alergênico ignorado deixa de filtrar o alimento.
- `preco_estimado`: `true` = o preço é uma estimativa, ainda não confirmada por uma compra.
  Ausente = `false`.
- `rendimento`: gramas prontas para comer por grama comprada, maior que zero (arroz seco rende
  perto de 2,7; peito de frango cru, perto de 0,7). Serve para a lista de compras e para converter
  o preço de compra: `preco_porcao = preço por kg comprado ÷ rendimento × porcao_g ÷ 1000`.
- `fonte`: de onde veio a composição nutricional. `nome` e `licenca` são obrigatórios dentro dela;
  `id` (código do item na fonte, como texto) e `url` são opcionais. Sem `fonte`, o dado é de quem
  preencheu o arquivo.

### Base embarcada

O app traz uma base própria nesse mesmo formato, em
[`core/src/main/resources/alimentos/base.json`](../core/src/main/resources/alimentos/base.json),
com `"exemplo": false`. Ela é gerada por [`tools/base-alimentos`](../tools/base-alimentos) a partir
do USDA FoodData Central (SR Legacy) e da TACO, 4ª edição (cada alimento diz a sua em `fonte`), e
não é editada à mão. Além dos campos acima, o arquivo leva
chaves que o app hoje ignora e que servem para auditoria: `fontes` e `notas` no topo, e, em cada
alimento, `observacao` (quando a correspondência com o alimento brasileiro é aproximada) e, dentro
de `fonte`, `descricao_original` e, nos itens da USDA, `ndb`. Nela, todos os preços são estimativas
(`"preco_estimado": true`).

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
 "xp": [{"data": "2000-01-01", "motivo": "workout_done"}],
 "perfil": {"peso_kg": 100, "altura_cm": null, "nascimento": "2000-01-01", "sexo": "female",
            "objetivo": "maintain", "dias_treino": 3, "alergias": ["leite"], "nao_come": [],
            "concluido": true, "estilo": "balanced",
            "refeicoes": ["cafe", "almoco", "lanche", "jantar"]}}
```

- `alimentos`, `metas` e `ficha` seguem os formatos acima.
- `carga_kg` `null` = peso do corpo.
- `perfil` (opcional): respostas das perguntas iniciais; `null` = não respondida. `sexo`: `male`
  ou `female`. `objetivo`: `lose_fat`, `maintain` ou `gain_muscle`. `alergias` e `nao_come` usam
  os valores de `alergenicos` e `grupo`. `concluido`: se as perguntas foram terminadas (ausente =
  `true`). `estilo` (opcional): `balanced`, `more_meat` ou `low_carb`; ausente = equilibrado. `refeicoes`
  (opcional): as refeições que a pessoa faz, com os valores de `refeicoes` dos alimentos; ausente
  (backup antigo) = `almoco`, `lanche` e `jantar`. Backup sem `perfil` mantém as respostas que
  estão no aparelho.
- Um backup de versão mais nova que a do app é recusado: atualize o app.
