# Stigler

[![Android](https://github.com/rodniski/Stigler/actions/workflows/android.yml/badge.svg)](https://github.com/rodniski/Stigler/actions/workflows/android.yml)

App Android de dieta e treino, offline e em português do Brasil, de código aberto e feito para uso
pessoal. Você responde algumas perguntas e ele monta as metas, o cardápio da semana, a lista de
compras e a ficha de treino. O nome vem do
[problema da dieta de Stigler](https://pt.wikipedia.org/wiki/Problema_da_dieta): achar a dieta mais
barata que cumpre as metas nutricionais.

Stigler é uma ferramenta pessoal, não é orientação médica nem nutricional.

## Estado atual

O fluxo completo existe, mas **nada foi visto rodando em um aparelho Android de verdade**.

**Verificado:** os testes de JVM dos módulos `core` e `app` passam, o APK é gerado no GitHub Actions
e um teste opcional percorre o fluxo inteiro em Robolectric.

**Limitações conhecidas:**

- O cardápio é o de menor custo, então gira em torno de poucos alimentos baratos (macarrão, arroz,
  feijão, miúdos) e pode parecer estranho. Um dia evita as bases do dia anterior para variar.
- Café da manhã, lanche da manhã e ceia não vêm marcados alimento por alimento: o app decide o
  que cabe neles por uma regra de grupo (`MealFit.kt`), que pode errar em casos particulares.
- O app garante comida de café e de lanche no dia, mas não monta combinações: pode sair margarina
  num dia sem pão, ou um café só de aveia.
- Os preços são estimativas, não preços de mercado. Para usar os seus, toque no alimento na tela
  da semana e informe o preço por kg que você paga (ou importe um JSON, [formato](docs/formatos.md)).
  A leitura do QR code da nota fiscal ainda não existe.

## O que o app faz

**Primeiro uso.** O Stig, personagem do app, faz uma pergunta por tela: peso, altura, nascimento,
sexo para a conta, objetivo, dias de treino, alergias, o que você não come, como prefere comer e
quais refeições faz. Dá para pular qualquer uma ou todas, e rever depois em Ajustes.

**Refeições.** São seis: café da manhã, lanche da manhã, almoço, lanche da tarde, jantar e ceia.
Você marca as que faz (pelo menos duas; vêm marcadas café, almoço, lanche da tarde e jantar) e o
cardápio do dia é dividido só entre elas. Almoço e jantar levam a maior parte; arroz, feijão, carne
e verdura cozida ficam neles, e pão, leite, fruta e castanhas vão para o café, os lanches e a ceia.
Mudar a escolha em Ajustes não mexe no cardápio pronto: é preciso gerar de novo, e os dias com
refeição registrada ficam como estão. Quem já usava o app continua com almoço, lanche e jantar até
mudar.

O cardápio do dia precisa trazer a comida de cada refeição marcada:

- almoço e jantar com prato de proteína: 100 g prontos de carne, ave, peixe, miúdos ou ovo para
  cada um (200 g no dia com os dois). Quem não come nenhum desses tem feijão, lentilha ou outra
  leguminosa no lugar. Sem isso o cardápio mais barato tira a proteína de leite em pó, aveia e
  sementes, e o almoço vira macarrão com chuchu;
- café da manhã e lanches com comida de café e de lanche: 15% da energia do dia em comida de café
  da manhã (pão, aveia, cuscuz, tapioca, raiz, ovo, leite, queijo, fruta) e mais 8% para cada
  lanche ou ceia. Manteiga e margarina não contam, e sementes e castanhas não contam para o café.

São regras de bom senso do projeto, não recomendação nutricional, e são preferência, como a
estrutura de prato: se o dia não fecha com alguma delas, o app gera sem essa regra e avisa qual
saiu. As metas nunca são afrouxadas por causa delas.

**Estilo do cardápio.** São três: equilibrado, mais carne e pouco carboidrato. O estilo muda a forma
do cardápio e não afrouxa nenhuma meta. "Mais carne" pede pelo menos 300 g de carne pronta por dia,
sem contar miúdos, e mantém verdura, fruta e fibra; não é dieta só de carne. "Pouco carboidrato" limita o carboidrato a
26% da energia (nunca abaixo de 50 g por dia) e sobe o teto de gordura para 50%; é moderado, não
cetogênico. Quem tem diabetes ou usa remédio para glicemia ou pressão deve falar com o médico antes
de reduzir carboidrato.

**Metas.** São calculadas no aparelho, e o app mostra a conta passo a passo:

- gasto em repouso por Mifflin-St Jeor, vezes um fator de atividade pelos dias de treino;
- para perder gordura, déficit de 20% limitado a 500 kcal; para ganhar massa, superávit de 10%
  limitado a 300 kcal;
- pisos de segurança de energia, faixas de proteína e gordura, mínimos de carboidrato e fibra,
  vitaminas e minerais.

São estimativas gerais para adultos, que não substituem nutricionista ou médico. Sem peso, altura,
nascimento ou sexo não há conta: entram valores de referência, e o app avisa. As referências das
DRIs no código foram escritas de memória e **não foram conferidas contra as fontes**.

**Cardápio, compras e ficha.** O app instala a base de 152 alimentos, gera 7 dias de cardápio pelo
menor custo que cumpre as metas, a lista de compras e uma ficha de treino conforme os dias
informados (A/B, A/B/C e assim por diante; com 0 dias, não há treinos). Se não houver solução, ele
diz qual limite travou, sem afrouxar meta.

O cardápio respeita as alergias e os grupos evitados e tem um teto de gramas por grupo de alimento
(há também mínimo de verduras e de frutas). Há ainda uma estrutura de prato (porção mínima quando o
alimento entra e pouca variedade por tipo), que é só preferência: se o dia não fechar com ela, é
abandonada.

**No dia a dia:**

- início com o Stig e um raio para cada nutriente;
- registro de refeição, travar um alimento ou banir (com desfazer);
- semana e lista de compras;
- treino com carga, repetições e RIR (repetições sobrando), progressão dupla e demonstração
  animada do exercício;
- XP: treino feito +50, proteína batida +30, dia registrado +20, semana fechada +100. Nunca por
  perder peso ou comer menos;
- em Ajustes, respostas, conta das metas e registro de peso. Em **Ajustes → Avançado**, importar
  JSON, backup, folga de custo (tolerância de otimalidade), diagnóstico e folha de poses.

<img src="docs/img/diagnostico.png" width="270" alt="Tela de diagnóstico do solver: aviso de dados fictícios, botões para resolver a dieta de exemplo e o resultado com custo total e porções">

*Tela de diagnóstico do solver, hoje em Ajustes → Avançado, com dados de exemplo, renderizada fora
de um aparelho.*

Os dados de exemplo (usados no diagnóstico e em "Carregar dados de exemplo") são **fictícios**:
não servem para montar uma dieta de verdade.

## Instalar

Requer Android 8.0 (API 26) ou mais novo. O APK sai do GitHub Actions, e dá para fazer tudo pelo
celular:

1. No navegador, logado no GitHub, abra a aba **Actions** do repositório.
2. Abra a execução verde mais recente do workflow **Android**.
3. No fim da página, em **Artifacts**, toque em `stigler-debug-bN.apk` (`N` é o número da build).
   O download é o próprio APK, sem zip.
4. Abra o arquivo. Na primeira vez, o Android pede para permitir "instalar apps desconhecidos" para
   o navegador ou o gerenciador de arquivos: permita e volte.

Para atualizar, repita os passos e instale **por cima**, sem desinstalar. Os dados devem continuar
lá (não conferido em aparelho). Desinstalar apaga os dados: antes, salve um backup em **Ajustes →
Avançado → Salvar backup**. O backup leva as respostas das perguntas, alimentos, metas, ficha,
cardápio, treinos, peso e XP. Para restaurar, use **Importar arquivo** no mesmo lugar.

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
  da mais barata. Na API o padrão é 0 (ótimo exato); o app usa 3%, ajustável em Ajustes →
  Avançado. Como o ojAlgo só aceita folgas em potências de dez, 3% roda internamente como 1%: pode
  ser mais rigoroso que o pedido, nunca mais frouxo.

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
  model/      alimentos e nutrientes
  profile/    perfil, filtro de alergias e grupos, conta das metas
  foods/      leitura da base de alimentos embarcada
  solver/     DietProblem, DietSolution, DietSolver, OjAlgoDietSolver
  menu/       gerador de cardápio, estrutura de prato, diagnóstico de "sem solução"
  workout/    gerador de ficha e progressão dupla
  demo/       demonstrações animadas dos exercícios
  xp/         regras de XP
  io/         formatos JSON (alimentos, ficha, backup)
  sample/     dados de exemplo fictícios
app/        app Android (app.stigler)
  data/       banco Room e repositório
  ui/         telas (ui/app), Stig, demonstração, diagnóstico e tema
tools/      gerador da base de alimentos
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
| kotlinx.serialization (JSON) | 1.13.0 |
| ojAlgo | 57.7.0 |

As versões das bibliotecas ficam em [`gradle/libs.versions.toml`](gradle/libs.versions.toml). O
ojAlgo está **fixado em 57.7.0** de propósito: a linha 58.x é compilada para Java 22 e não roda no
Android.

## Compilar e testar

O CI usa JDK 21 (Temurin). Só o módulo `:app` precisa do Android SDK.

```sh
./gradlew :core:test                 # testes do módulo core (JVM pura)
./gradlew :app:testDebugUnitTest     # testes do app
./gradlew :app:assembleDebug         # APK em app/build/outputs/apk/debug/

# opcional: percorre o fluxo em Robolectric e grava as telas em app/build/capturas/
./gradlew :app:testDebugUnitTest -Pcapturas --tests '*Capturas*' --tests '*Fluxo*'
```

## Privacidade e dados

- Funciona offline, sem backend, sem login e sem telemetria. O
  [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) não pede internet; a única permissão
  declarada é a de vibrar, para o ritmo na demonstração do exercício.
- Os dados ficam no aparelho e não saem dele, a não ser no arquivo de backup que você salvar. O
  backup automático do Android está desligado.
- O repositório é público e **não recebe dados pessoais**: o [`.gitignore`](.gitignore) bloqueia os
  nomes usuais de fichas, cardápios, preços, bancos, backups e exportações. Isso não substitui
  conferir o que vai no commit.
- Exemplos versionados são sempre fictícios, com o prefixo `exemplo-` ou a marca "(exemplo)".

## Roteiro

Nada desta seção está pronto.

- Atualizar preços lendo o QR code da NFC-e.
- Café da manhã e cardápios menos repetitivos.
- Thompson sampling para gosto, filtro de Kalman para gasto calórico e Health Connect.

Uma regra de projeto para a gamificação: XP só por **treino feito**, **proteína batida**, **dia
registrado** e **semana fechada**, nunca por perder peso ou comer menos.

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
  de duas fontes, indicadas em cada item. A primeira é o
  [USDA FoodData Central](https://fdc.nal.usda.gov/), conjunto SR Legacy (abril de 2018,
  [arquivo original](https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_json_2018-04.zip)).
  A USDA declara na [página inicial do FoodData Central](https://fdc.nal.usda.gov/), em
  "Licensing", que os dados são de domínio público, sem direito autoral, publicados sob
  [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/), e pede que a fonte seja citada.
  A citação sugerida por ela, com a data em que o arquivo foi baixado:

  > U.S. Department of Agriculture, Agricultural Research Service, Beltsville Human Nutrition
  > Research Center. FoodData Central. [Internet]. [cited 2026 Dec 30]. Available from
  > https://fdc.nal.usda.gov/.

  A segunda é a **TACO**, Tabela Brasileira de Composição de Alimentos, 4ª edição revisada e
  ampliada (NEPA/Unicamp, 2011;
  [PDF](https://nepa.unicamp.br/wp-content/uploads/sites/27/2023/10/taco_4_edicao_ampliada_e_revisada.pdf),
  [planilha](https://nepa.unicamp.br/wp-content/uploads/sites/27/2023/10/Taco-4a-Edicao.xlsx)).
  A publicação diz: "É permitida a reprodução total ou parcial do material, desde que seja citada a
  fonte." A licença MIT do Stigler não se aplica a esses dados. Citação:

  > NEPA - Núcleo de Estudos e Pesquisas em Alimentação. Tabela Brasileira de Composição de
  > Alimentos - TACO. 4. ed. revisada e ampliada. Campinas: NEPA/Unicamp, 2011.

  Cada alimento da base guarda o código do item na fonte, a licença e o link. O que **não** é das
  fontes:
  - Os nomes em português, os grupos, os alergênicos, as porções e os limites diários são do
    projeto. A correspondência com os alimentos brasileiros **pode ser aproximada** (por exemplo,
    "collards" para couve-manteiga e "pinto beans" para feijão-carioca); quando é, o item leva uma
    `observacao`. Os alimentos da USDA são preparados sem sal: o sódio não conta o sal de cozinha.
    Nos da TACO, o nome diz quando há sal ou manteiga (cuscuz, tapioca); embutidos, queijos e
    conservas já trazem o próprio sal.
  - Os **preços são estimativas** de ordem de grandeza feitas pelo projeto, não preços pesquisados,
    e saem marcados (`"preco_estimado": true`). O rendimento (peso pronto por peso comprado)
    também é estimado.
  - Os alergênicos são uma marcação de cautela, não substituem o rótulo do produto.

  A curadoria e o script que gera o arquivo estão em [`tools/base-alimentos`](tools/base-alimentos).
- **Outras fontes:** nenhum valor delas está na base embarcada hoje.
  - **TBCA** não permite reprodução e não é usada.
  - **Menor Preço** (Nota Paraná): os termos de uso proíbem acesso automatizado e não há API
    pública para terceiros; não foi integrado.

  Quem tiver direito de usar outra fonte importa os próprios dados pelo formato de
  [docs/formatos.md](docs/formatos.md).
