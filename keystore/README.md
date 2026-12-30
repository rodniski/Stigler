# Assinatura do APK

Android só deixa instalar uma versão nova **por cima** da antiga (mantendo os dados) se as duas
tiverem a mesma assinatura. Por isso a chave de assinatura precisa ser sempre a mesma.

Há duas chaves possíveis. O workflow **Android** escolhe sozinho:

| Situação | Chave usada |
| --- | --- |
| Sem os secrets do keystore (padrão, forks, PRs de fora) | chave de debug pública deste diretório |
| Com `STIGLER_KEYSTORE_BASE64` e `STIGLER_KEYSTORE_PASSWORD` | chave privada dos secrets |

Trocar de uma para a outra muda a assinatura: o app instalado precisa ser **desinstalado uma vez**
(os dados locais se perdem; exporte o backup antes, em Ajustes → Avançado → Salvar backup).

## Chave de debug pública (`stigler-debug.p12`)

- Criada só para este projeto. Senha `android`, alias `stigler`. SHA-256 em `debug-sha256.txt`.
- **É pública**, como o repositório: qualquer pessoa consegue assinar um APK com ela. Serve para
  desenvolvimento e para quem compila um fork. Quem usa o app com dados de verdade deve usar uma
  chave privada.

## Criar a chave privada pelo celular

A chave é gerada dentro do GitHub Actions e gravada direto nos secrets. Ela não aparece em log,
não vira arquivo para baixar e não passa por nenhum outro lugar. Leva uns 5 minutos, uma vez só.

**Antes:** o workflow **Criar chave privada** só aparece na aba Actions depois que este código
estiver na branch `main`.

1. **Criar um token temporário.** Abra
   <https://github.com/settings/personal-access-tokens/new> (se a página ficar apertada, use
   "Versão para computador" no menu do navegador).
   - *Token name*: `stigler-criar-chave`
   - *Expiration*: 7 dias
   - *Repository access*: **Only select repositories** → `Stigler`
   - *Permissions* → *Repository permissions*: **Secrets: Read and write** e
     **Variables: Read and write** (o resto fica como está)
   - Toque em **Generate token** e copie o valor (`github_pat_...`).
2. **Guardar o token como secret.** No repositório: *Settings* → *Secrets and variables* →
   *Actions* → **New repository secret**. Nome: `STIGLER_ADMIN_TOKEN`. Valor: o token copiado.
3. **Rodar o workflow.** Aba *Actions* → **Criar chave privada** → **Run workflow** → **Run**.
   Espere ficar verde (menos de 1 minuto). O resumo da execução mostra o SHA-256 do certificado.
4. **Apagar o token.** Em *Settings* → *Secrets and variables* → *Actions*, apague
   `STIGLER_ADMIN_TOKEN`. Depois, em <https://github.com/settings/personal-access-tokens>, apague
   o token `stigler-criar-chave`. Ele não é mais necessário.
5. **Reinstalar o app uma vez.** Desinstale o Stigler do celular, rode o workflow **Android**
   (*Actions* → *Android* → *Run workflow*) e instale o APK novo. Daí em diante as atualizações
   entram por cima.

O que fica gravado no repositório:

| Nome | Tipo | Conteúdo |
| --- | --- | --- |
| `STIGLER_KEYSTORE_BASE64` | secret | keystore PKCS12 (alias `stigler`) em base64 |
| `STIGLER_KEYSTORE_PASSWORD` | secret | senha aleatória do keystore |
| `STIGLER_CERT_SHA256` | variável | SHA-256 do certificado (público; o build confere por ele) |

### O que acontece se...

- **...os secrets forem apagados:** o workflow Android falha de propósito, em vez de gerar um APK
  com a chave de debug que não atualizaria o app instalado.
- **...a chave se perder de vez:** secrets não podem ser lidos de volta, então não existe cópia
  fora do GitHub. Rode **Criar chave privada** de novo marcando *substituir*, desinstale o app e
  restaure os dados pelo backup do próprio app. Guarde o backup fora do celular.
- **...alguém fizer um fork:** o fork não recebe os secrets; os APKs dele saem com a chave de
  debug e não substituem o seu app.

Nunca versione um keystore privado: o `.gitignore` bloqueia `*.jks`, `*.keystore` e `*.p12`
(exceto o de debug acima).
