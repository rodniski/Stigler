# Stigler

App Android de dieta + treino, offline, em português do Brasil. Código aberto (licença MIT),
feito para uso pessoal: sem backend, sem login, sem telemetria. O nome vem do
[problema da dieta de Stigler](https://pt.wikipedia.org/wiki/Problema_da_dieta): achar a dieta
mais barata que cumpre as metas nutricionais.

**Estado: Fase 1** — projeto, CI, assinatura estável e solver validado por testes. O app hoje tem
uma única tela de diagnóstico, que resolve uma dieta de exemplo no aparelho.

> Os 10 alimentos da tela são **dados de exemplo fictícios** (`SampleDiet`): não vêm de tabela
> nutricional nenhuma e não servem para montar dieta de verdade.

## Baixar e instalar (pelo celular)

1. No navegador do celular, logado no GitHub, abra a aba **Actions** do repositório.
2. Abra a execução mais recente com ✅ do workflow **Android**.
3. No fim da página, em **Artifacts**, toque em `stigler-debug-bN.apk` (baixa o APK direto).
4. Abra o arquivo baixado. Na primeira vez o Android pede para permitir "instalar apps
   desconhecidos" para o navegador / Meus Arquivos: permita e volte.
5. Builds seguintes: repita os passos e instale **por cima** (não desinstale). O histórico da
   tela deve continuar lá — é a prova de que a assinatura é estável.

Artifacts expiram em 30 dias; é só rodar o workflow de novo (Actions → Android → *Run workflow*).

## Estrutura

| Módulo | O que é |
| --- | --- |
| `core/` | Kotlin puro, **sem Android**: modelo, interface `DietSolver`, implementação `OjAlgoDietSolver` (programação linear inteira mista) e dados de exemplo. |
| `app/` | Android: Jetpack Compose + Material 3, Room, Coroutines/Flow. |
| `keystore/` | Assinatura do APK de debug — leia [`keystore/README.md`](keystore/README.md). |

### Regras do solver

- Minimiza o custo cumprindo mínimos e máximos de nutrientes, limites por alimento e porções inteiras.
- Sem solução → responde "inviável". **Nunca afrouxa restrição.**
- Nutriente desconhecido é `null`, nunca zero: não conta para cumprir mínimos e o total daquele
  nutriente aparece como **parcial**.
- A resposta do ojAlgo é conferida de novo (limites, inteiros, nutrientes) antes de ser aceita.
- Tolerância de otimalidade configurável (`optimalityTolerance`, ex.: 0.03 = até 3% acima do
  menor custo). O padrão é 0: ótimo exato. A tolerância vale só para o custo, nunca para restrições.

## Desenvolvimento

```
./gradlew :core:test                 # testes do domínio/solver (JVM pura)
./gradlew :app:testDebugUnitTest     # testes do ViewModel
./gradlew :app:assembleDebug         # APK em app/build/outputs/apk/debug/
```

Versões em `gradle/libs.versions.toml`. Atenção: o ojAlgo está em 57.7.0 de propósito — a linha
58.x é compilada para Java 22 e não roda no Android.

## Dados pessoais

O repositório é público. **Nenhum dado pessoal entra nele**: ficha, cardápio, preços, peso,
backups e exportações ficam só no aparelho (e o `.gitignore` bloqueia os nomes usuais desses
arquivos). Exemplos versionados são sempre fictícios e levam o prefixo `exemplo-` ou a marca
"(exemplo)".

## Licenças

- **Stigler**: [MIT](LICENSE).
- **Dependências do app**: AndroidX/Jetpack (Compose, Room, SQLite), Kotlin e kotlinx são
  [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0.txt); ojAlgo é
  [MIT](https://github.com/optimatika/ojAlgo/blob/master/LICENSE); o SQLite embutido é
  [domínio público](https://www.sqlite.org/copyright.html). JUnit 4 (EPL-1.0) é usado só nos testes.
- **Tabelas nutricionais (TACO, TBCA, rótulos)**: o projeto **não distribui** dados de nenhuma
  tabela. Cada pessoa importa os próprios dados, da fonte que tiver direito de usar.

## Roteiro

- **Fase 2**: importar alimentos/preços/ficha por JSON; backup e restauração; gerar cardápio,
  travar/banir alimento, custo e nutrientes do dia; registro de peso, refeições e treino (carga,
  repetições, RIR) com progressão dupla; XP por treino feito, proteína batida e dia registrado
  (nunca por perder peso ou comer menos).
- **Fase 3** (planejamento): Thompson sampling para gosto, filtro de Kalman para gasto calórico,
  Health Connect.
