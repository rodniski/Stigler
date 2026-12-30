# Stigler

[![Android](https://github.com/rodniski/Stigler/actions/workflows/android.yml/badge.svg)](https://github.com/rodniski/Stigler/actions/workflows/android.yml)

App Android de dieta e treino, offline e em português do Brasil, de código aberto e feito para uso
pessoal. O nome vem do
[problema da dieta de Stigler](https://pt.wikipedia.org/wiki/Problema_da_dieta): achar a dieta mais
barata que cumpre as metas nutricionais. Hoje o que existe é a base do projeto e o solver que
resolve esse problema.

Stigler é uma ferramenta pessoal, não é orientação médica nem nutricional.

## Estado atual

> **Fase 1.** O app ainda não serve para acompanhar dieta ou treino.
>
> **Funciona:** uma única tela de diagnóstico, que resolve uma dieta de exemplo no aparelho, mede o
> tempo, guarda um histórico das execuções e copia um relatório. O solver passa nos testes em JVM e
> o APK é gerado pelo CI.
>
> **Ainda não foi confirmado:** o comportamento do solver em um aparelho Android de verdade.
>
> **Não existe:** cadastro ou importação de alimentos, cardápio, registro de treino, peso ou
> refeições, backup e XP. Isso está no [roteiro](#roteiro).

Os 10 alimentos do app são **dados de exemplo fictícios** (`SampleDiet`): nomes, preços, valores
nutricionais e metas foram inventados e não servem para montar uma dieta de verdade.

<img src="docs/img/diagnostico.png" width="270" alt="Tela de diagnóstico do Stigler: aviso de dados fictícios, botões para resolver a dieta de exemplo e o resultado com custo total e porções">

*Tela de diagnóstico com os dados de exemplo, renderizada fora de um aparelho.*

## Instalar

Requer Android 8.0 (API 26) ou mais novo. O APK sai do GitHub Actions, e dá para fazer tudo pelo
celular:

1. No navegador, logado no GitHub, abra a aba **Actions** do repositório.
2. Abra a execução verde mais recente do workflow **Android**.
3. No fim da página, em **Artifacts**, toque em `stigler-debug-bN.apk` (`N` é o número da build).
   O download é o próprio APK, sem zip.
4. Abra o arquivo. Na primeira vez, o Android pede para permitir "instalar apps desconhecidos" para
   o navegador ou o gerenciador de arquivos: permita e volte.

Para atualizar, repita os passos e instale **por cima**, sem desinstalar. O histórico da tela deve
continuar lá. Desinstalar apaga os dados, e não há backup.

Os artifacts expiram em 30 dias. Para gerar um novo, use **Actions → Android → Run workflow** (exige
permissão de escrita; fora disso, faça um fork).

**Assinatura:** sem configuração, o APK é assinado com uma chave de debug **pública**, versionada no
repositório, com a qual qualquer pessoa consegue assinar um APK. Antes de guardar dados de verdade,
crie uma chave privada com o workflow **Criar chave privada**. O passo a passo, e o que muda ao
trocar de chave, estão em [`keystore/README.md`](keystore/README.md).

## Como o solver funciona

Dada uma lista de alimentos, cada um com preço e nutrientes por porção, o solver escolhe quantas
porções de cada um dão o **menor custo** respeitando os mínimos e máximos diários de nutrientes e os
limites de porção por alimento. É um problema de programação linear inteira mista, resolvido com
[ojAlgo](https://github.com/optimatika/ojAlgo). As porções são inteiras por padrão.

As regras:

- **Restrição não se afrouxa.** Se nenhuma combinação atende a tudo, a resposta é "inviável". Se o
  tempo (10 s por padrão) acaba sem solução, a resposta é uma falha, não um "inviável".
- **Desconhecido não é zero.** Nutriente sem dado é `null`: não ajuda a cumprir mínimos, e o total
  aparece como **parcial**. O máximo é conferido só sobre os valores conhecidos, então o total real
  pode passar dele.
- **A resposta é conferida de novo.** Limites, porções inteiras e nutrientes são recalculados antes
  de a solução ser aceita.
- **A tolerância vale só para o custo.** `optimalityTolerance = 0.03` aceita uma dieta até 3% acima
  da mais barata. O padrão é 0 (ótimo exato). Como o ojAlgo só aceita folgas em potências de dez,
  3% roda internamente como 1%: pode ser mais rigoroso que o pedido, nunca mais frouxo.

Exemplo de uso da API do módulo `core`, com números fictícios:

```kotlin
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.*

val proteina = Nutrients.PROTEIN.id
val energia = Nutrients.ENERGY.id

val problema = DietProblem(
    foods = listOf(
        FoodOption(
            id = "a",
            name = "Alimento A (exemplo)",
            costPerPortion = 2.0,
            nutrientsPerPortion = mapOf(proteina to 10.0, energia to 100.0),
            maxPortions = 5.0,
        ),
        FoodOption(
            id = "b",
            name = "Alimento B (exemplo)",
            costPerPortion = 3.0,
            nutrientsPerPortion = mapOf(proteina to 20.0, energia to 100.0),
            maxPortions = 5.0,
        ),
    ),
    constraints = listOf(
        NutrientConstraint(proteina, min = 50.0),
        NutrientConstraint(energia, max = 600.0),
    ),
)

when (val solucao = OjAlgoDietSolver().solve(problema)) {
    is DietSolution.Solved -> {
        // 1 porção de A e 2 de B, custo 8.0
        solucao.portions.forEach { println("${it.foodName}: ${it.portions}") }
        println(solucao.totalCost)
    }
    is DietSolution.Infeasible -> println("Sem solução")
    is DietSolution.Failed -> println("${solucao.reason}: ${solucao.message}")
}
```

`solve` é bloqueante: chame fora da thread principal.

## Arquitetura

```
core/       Kotlin puro, sem Android
  model/      nutrientes
  solver/     DietProblem, DietSolution, DietSolver, OjAlgoDietSolver
  sample/     dieta de exemplo fictícia
app/        app Android (app.stigler)
  data/       banco Room com o histórico de execuções
  ui/         tela de diagnóstico, ViewModel e tema
keystore/   chave de debug pública e instruções de assinatura
```

| Peça | Versão |
| --- | --- |
| Kotlin | 2.5.0 |
| Android Gradle Plugin / Gradle | 9.5.3 / 9.9.4 |
| SDK mínimo / alvo / compilação | 26 / 37 / 37.2 |
| Jetpack Compose (BOM) + Material 3 | 2026.12.00 |
| Room / SQLite embutido | 3.0.3 / 2.7.1 |
| Coroutines | 1.11.0 |
| ojAlgo | 57.7.0 |

As versões das bibliotecas ficam em [`gradle/libs.versions.toml`](gradle/libs.versions.toml). O
ojAlgo está **fixado em 57.7.0** de propósito: a linha 58.x é compilada para Java 22 e não roda no
Android.

## Compilar e testar

O CI usa JDK 21 (Temurin). Só o módulo `:app` precisa do Android SDK.

```sh
./gradlew :core:test                 # testes do modelo e do solver (JVM pura)
./gradlew :app:testDebugUnitTest     # testes do ViewModel
./gradlew :app:assembleDebug         # APK em app/build/outputs/apk/debug/
```

## Privacidade e dados

- Sem backend, sem login e sem telemetria. O
  [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) não declara nenhuma permissão, nem a de
  internet.
- Os dados ficam no aparelho, e o backup automático do Android está desligado.
- O repositório é público e **não recebe dados pessoais**: o [`.gitignore`](.gitignore) bloqueia os
  nomes usuais de fichas, cardápios, preços, bancos, backups e exportações. Isso não substitui
  conferir o que vai no commit.
- Exemplos versionados são sempre fictícios, com o prefixo `exemplo-` ou a marca "(exemplo)".

## Roteiro

Nada desta seção está pronto.

- **Fase 2:** importar alimentos, preços e ficha por JSON; backup e restauração; gerar cardápio,
  travar ou banir alimentos, ver custo e nutrientes do dia; registrar peso, refeições e treino
  (carga, repetições, RIR) com progressão dupla; XP.
- **Fase 3** (em planejamento): Thompson sampling para gosto, filtro de Kalman para gasto calórico e
  Health Connect.

Uma regra de projeto para a gamificação: XP só por **treino feito**, **proteína batida** e **dia
registrado**, nunca por perder peso ou comer menos.

## Contribuir

Issues e pull requests são bem-vindos. Antes de enviar, rode os testes. Nunca versione dados
pessoais nem dados de tabelas nutricionais licenciadas.

## Licenças

- **Stigler:** [MIT](LICENSE).
- **Dependências do app:** AndroidX/Jetpack (Compose, Room, SQLite), Kotlin e kotlinx são
  [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0.txt); ojAlgo é
  [MIT](https://github.com/optimatika/ojAlgo/blob/master/LICENSE); o SQLite embutido é
  [domínio público](https://www.sqlite.org/copyright.html). JUnit 4 (EPL-1.0) é usado só nos testes.
- **Base de alimentos embarcada:** a composição nutricional de
  [`core/src/main/resources/alimentos/base.json`](core/src/main/resources/alimentos/base.json) vem
  do [USDA FoodData Central](https://fdc.nal.usda.gov/), conjunto SR Legacy (abril de 2018,
  [arquivo original](https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_json_2018-04.zip)).
  A USDA declara na [página inicial do FoodData Central](https://fdc.nal.usda.gov/), em
  "Licensing", que os dados são de domínio público, sem direito autoral, publicados sob
  [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/), e pede que a fonte seja citada.
  A citação sugerida por ela, com a data em que o arquivo foi baixado:

  > U.S. Department of Agriculture, Agricultural Research Service, Beltsville Human Nutrition
  > Research Center. FoodData Central. [Internet]. [cited 2026 Dec 30]. Available from
  > https://fdc.nal.usda.gov/.

  Cada alimento da base guarda o código do item na USDA, a licença e o link. O que **não** é da
  USDA:
  - Os nomes em português, os grupos, os alergênicos, as porções e os limites diários são do
    projeto. A correspondência com os alimentos brasileiros **pode ser aproximada** (por exemplo,
    "collards" para couve-manteiga e "pinto beans" para feijão-carioca); quando é, o item leva uma
    `observacao`. Os alimentos da USDA são preparados sem sal: o sódio não conta o sal de cozinha.
  - Os **preços são estimativas** de ordem de grandeza feitas pelo projeto, não preços pesquisados,
    e saem marcados (`"preco_estimado": true`). O rendimento (peso pronto por peso comprado)
    também é estimado.
  - Os alergênicos são uma marcação de cautela, não substituem o rótulo do produto.

  A curadoria e o script que gera o arquivo estão em [`tools/base-alimentos`](tools/base-alimentos).
- **TACO e TBCA:** o projeto **não distribui** dados dessas tabelas, e nenhum valor delas foi usado
  na base embarcada. Quem tiver direito de usar outra fonte importa os próprios dados pelo formato
  de [docs/formatos.md](docs/formatos.md).
