# Base de alimentos embarcada

Gera `core/src/main/resources/alimentos/base.json`, a base que vem dentro do app.

- `selecao.json`: a curadoria. Para cada alimento, o item correspondente do USDA FoodData Central
  (SR Legacy, abril de 2018) e o que é decisão do projeto: nome em português, grupo, alergênicos,
  refeições, porção, limite diário, rendimento e preço de compra.
- `gera.py`: lê a curadoria, busca os nutrientes no arquivo da USDA e grava o `base.json`.

## Como regenerar

1. Baixe o SR Legacy em JSON, fora do repositório (o arquivo bruto **não** é versionado):
   <https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_json_2018-04.zip>
2. Na raiz do repositório, rode (serve o ZIP ou o JSON descompactado; só Python 3, sem instalar
   nada):

   ```sh
   python3 -I tools/base-alimentos/gera.py /caminho/FoodData_Central_sr_legacy_food_json_2018-04.zip
   ```

3. Rode `./gradlew :core:test`. Os testes conferem a base inteira e geram cardápios com ela.

A saída não leva data: a mesma curadoria com o mesmo arquivo da USDA dá o mesmo `base.json`, byte
a byte.

## Regras

- **Nenhum valor nutricional é digitado.** Todos vêm do arquivo da USDA. Nutriente que o item não
  tem na fonte vira `null`, nunca zero.
- O script para com erro, sem gravar nada, se um `fdc_id` não existir, se a `descricao_usda` ou o
  `ndb_number` não baterem com os da USDA, ou se um campo da curadoria for inválido.
- Os valores por porção são os da fonte (por 100 g) vezes `porcao_g`, arredondados para 4
  algarismos significativos.
- `preco_kg_compra` (R$ por kg do produto como se compra) e `rendimento` (gramas prontas por grama
  comprada) são **estimativas de ordem de grandeza**, não preços pesquisados. O preço da porção
  pronta é `preco_kg_compra ÷ rendimento × porcao_g ÷ 1000`, e todo item sai com
  `"preco_estimado": true`.
- Só entram alimentos prontos para comer (cozidos, assados, grelhados, ou crus quando se comem
  crus). Quando o item da USDA é só parecido com o alimento brasileiro, explique em `observacao`.
- `max_porcoes_dia` é o teto de cada alimento sozinho. O gerador de cardápio não tem teto por
  grupo: muitos alimentos parecidos e baratos (vários feijões, por exemplo) acabam somados no mesmo
  dia. Por isso a base tem poucos itens por família.
- Não use dados da TACO nem da TBCA aqui.

Fonte e licença: USDA FoodData Central, domínio público (CC0 1.0). Veja a seção "Licenças" do
[README](../../README.md).
