# Base de alimentos embarcada

Gera `core/src/main/resources/alimentos/base.json`, a base que vem dentro do app.

- `selecao.json`: a curadoria. Para cada alimento, o item correspondente na fonte e o que é decisão
  do projeto: nome em português, grupo, alergênicos, refeições, porção, limite diário, rendimento e
  preço de compra.
- `gera.py`: lê a curadoria, busca os nutrientes nos arquivos das fontes e grava o `base.json`.

São duas fontes:

- USDA FoodData Central, SR Legacy (abril de 2018). É o padrão: o item leva `fdc_id`, `ndb_number`
  e `descricao_usda`.
- TACO, Tabela Brasileira de Composição de Alimentos, 4ª edição revisada e ampliada (NEPA/Unicamp,
  2011). O item leva `"fonte": "taco"`, `taco_numero` e `descricao_taco`.

## Como regenerar

1. Baixe os dois arquivos, fora do repositório (os arquivos brutos **não** são versionados):
   - SR Legacy em JSON:
     <https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_json_2018-04.zip>
   - Planilha da TACO, do site do NEPA:
     <https://nepa.unicamp.br/wp-content/uploads/sites/27/2023/10/Taco-4a-Edicao.xlsx>
     (SHA-256 do arquivo usado:
     `a66b8ec528daeabc63bc2b015fc9bd8c6d76b941c2fc0ed93a4311d449302d14`).
2. Na raiz do repositório, rode (o SR Legacy serve em ZIP ou JSON; só Python 3, sem instalar nada):

   ```sh
   python3 -I tools/base-alimentos/gera.py /caminho/FoodData_Central_sr_legacy_food_json_2018-04.zip \
       --taco /caminho/Taco-4a-Edicao.xlsx
   ```

3. Rode `./gradlew :core:test`. Os testes conferem a base inteira e geram cardápios com ela.

A saída não leva data: a mesma curadoria com os mesmos arquivos dá o mesmo `base.json`, byte a
byte.

## Regras

- **Nenhum valor nutricional é digitado.** Todos vêm do arquivo da fonte. Nutriente que o item não
  tem na fonte vira `null`, nunca zero.
- Na TACO, `NA` (não analisado), `*` e célula vazia viram `null`. A TACO não tem folato, vitamina
  B12, vitamina D, vitamina E, vitamina K nem selênio, então eles são `null` em todo item dessa
  fonte.
- Os nutrientes e de onde vem cada um estão em duas listas no `gera.py`: `NUTRIENTES` (número, nome
  e unidade do nutriente na USDA) e `TACO_COLUNAS` (coluna e cabeçalho na planilha). O script
  confere o nome e a unidade na USDA e o cabeçalho na TACO, e para se algum não bater.
- O que cada número mede: vitamina A em equivalentes de retinol (RAE; USDA 320, coluna "RAE" da
  TACO); retinol é a vitamina A já pronta (USDA 319); niacina é só a pronta (USDA 406), sem a que o
  corpo faz do triptofano; folato em equivalentes de folato (DFE; USDA 435); vitamina E é o
  alfa-tocoferol (USDA 323); vitamina D é D2 + D3 em µg (USDA 328); vitamina K é a filoquinona.
- Iodo não entra: nem o SR Legacy nem a TACO trazem o dado.
- Na TACO, `Tr` (traço) é um valor medido, abaixo do limite de quantificação: o script grava `0`.
- O script para com erro, sem gravar nada, se o código do item não existir na fonte, se a descrição
  da curadoria (ou o `ndb_number`, na USDA) não bater com a da fonte, se o cabeçalho de uma coluna
  da planilha da TACO não for o esperado, ou se um campo da curadoria for inválido.
- Os valores por porção são os da fonte (por 100 g) vezes `porcao_g`, arredondados para 4
  algarismos significativos.
- `preco_kg_compra` (R$ por kg do produto como se compra) e `rendimento` (gramas prontas por grama
  comprada) são **estimativas de ordem de grandeza**, não preços pesquisados. O preço da porção
  pronta é `preco_kg_compra ÷ rendimento × porcao_g ÷ 1000`, e todo item sai com
  `"preco_estimado": true`.
- Só entram alimentos prontos para comer (cozidos, assados, grelhados, ou crus quando se comem
  crus). Quando o item da fonte é só parecido com o alimento brasileiro, explique em `observacao`.
- `refeicoes` só nomeia `almoco`, `lanche` e `jantar`. O que cabe no café da manhã, no lanche da
  manhã e na ceia sai de uma regra do app, em `MealFit.kt`, a partir de `lanche` e do `grupo`. Um
  item que nomeia `cafe`, `lanche_manha` ou `ceia` fica fora da regra e vale como está escrito.
- `max_porcoes_dia` é o teto de cada alimento sozinho. O teto por grupo e a variedade por tipo
  ficam no app, em `MenuShape.kt`, e dependem do campo `grupo` de cada item: preencha sempre.
- Não use dados da TBCA aqui: ela não permite reprodução.

## Fontes e licenças

- USDA FoodData Central: domínio público (CC0 1.0).
- TACO: o PDF oficial diz "É permitida a reprodução total ou parcial do material, desde que seja
  citada a fonte."
  (<https://nepa.unicamp.br/wp-content/uploads/sites/27/2023/10/taco_4_edicao_ampliada_e_revisada.pdf>)

Veja a seção "Licenças" do [README](../../README.md).
